/**
 * Battery Monitor 2.0
 * Version: 2.8.9
 *
 * Tracks battery levels, drain, health, and replacements for selected devices.
 * Scans on a recurring schedule plus each device's own battery events. Health uses
 * the average drain since the last replacement or step down; trend is EWMA-smoothed
 * and reacts faster to recent readings. Replacements are auto-detected from a confirmed upward jump.
 * Optional OAuth web portal serves a live dashboard.
 *
 * v2.8.9 -- Devices disabled in Hubitat are labeled as that, not Stale. "Monitor disabled devices" (General, on by
 *    default) turned off leaves them out of issues and messages. Their frozen level is not read as a sample; one
 *    enabled again keeps its drain and measures from there. Banner counts are colored. Scan interval & dates is now General.
 * v2.8.8 -- Tips redesigned: the app's own colored labels beside short explanations, one highlighted takeaway
 *    per topic, and the fine print folded under More detail. No changes to monitoring.
 * v2.8.7 -- A detected battery change shows in the history right away (on top, tagged) instead of after it is
 *    logged. A device's first change counts the last battery from when the app started watching it.
 * v2.8.5 -- Plain wording, display only (health() and trend values are unchanged): drain reads Normal, High or
 *    Learning, levels are a colored %. Tag for a new battery that is detected but not logged yet. Past
 *    batteries open in the history list. Auto-detection moved to Settings. Replacement history shows one row per device: current level, the battery in use and how long the last one
 *    lasted. Display only, every entry is still stored. Reset drain history added to the same page.
 * v2.8.2 -- Log a replacement from the Replacement history page. A manual entry clears any staged
 *    auto-detection for that device, so one battery change can't be logged twice.
 * v2.8.0 -- Cliff slide detection: alert when a cliff-enabled device falls a set % below its highest reading
 *    in a recent window (default 50% in 12h), so a crash in smaller steps, or one interrupted by a voltage
 *    bounce, is caught. One alert per cliff (re-arms after 12h at 90%+ or after 7 days) instead of hourly repeats.
 * v2.7.6 -- Date and clock format options (Scan interval & dates page). Display only: history keeps storing
 *    MM/dd/yyyy text plus epoch time, so older entries and sorting are unchanged.
 * v2.7.5 -- Replacements keep the outgoing battery's data: the new cycle starts from its long-term
 *    pace (no Pending if it had 7+ days), every entry is kept with how long each battery lasted, and
 *    deleting a device's newest entry restores the previous cycle. A staged jump confirms only on a
 *    newer battery report or after holding 12h, not a forced scan of the same reading.
 * v2.7.4 -- Main page banner spacing and size match Hubitat's built-in apps, stacks on phones (gopher.ny, Reolink 1.6.17).
 * v2.7.3 -- Info logging toggle (on by default) beside Debug logging. Off silences scan lines;
 *    warnings and errors always log.
 * v2.7.2 -- Web portal light mode: Portal theme setting (Dark default, Light, Follow device) plus a
 *    ◐ button on the portal that each browser remembers. Dark rules stay under .bm-dark.
 * v2.7.1 -- Dark mode: in-hub pages use the hub's theme colors (var() tokens with fallbacks, tinted
 *    pills and messages); legacyLightThemeCss() covers pre-2.5.3 firmware (pattern from Reolink 1.6.13).
 *    The web portal keeps its own dark theme.
 * v2.7.0 -- Drain is the average pace since the last replacement or step down (was a 10-sample
 *    average): step reporters (1% jitter, Iris 10-13% chunks) no longer read as fast drain. A faster
 *    recent pace (3+ new lows over 2+ days) takes over, so failing batteries show within days. A 3%+
 *    rise must hold 24h before re-anchoring (cold recovery). No drop shows <0.01%/day. Force scan is a
 *    Settings row; Device Health Monitor card added.
 * v2.6.0 -- Li-ion cliff-drop alerts (default 40% between two readings; auto on for LIR, opt-in for
 *    18650/RCR123A/RCR2; bypasses snooze; respects the notifications switch). Summary, portal and all
 *    management pages redesigned (built-in sort/search, phone layouts). Fixed: dead-battery
 *    replacements never auto-detected; history sorted by month across a year boundary.
 * v2.5.34 -- UI refresh (Reolink pattern): banner, Help & Support cards, Tips page.
 * v2.5.32 -- enablePush is the master switch for all notifications.
 * v2.5.30 -- Replacement detection is a confirmed minimum jump.
 * Full history in GitHub commit history.
 */
import groovy.transform.Field

definition(
    name: "Battery Monitor 2.0",
    namespace: "jdthomas24",
    author: "Jdthomas24",
    description: "Advanced Hubitat battery monitoring with analytics, trends and replacement tracking. Recurring scan schedule, plain drain ratings, EWMA smoothing.",
    category: "Convenience",
    importUrl: "https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/refs/heads/main/Battery%20Monitor%202.0/BatteryMonitor2.0.groovy",
    iconUrl: "",
    iconX2Url: "",
    version: "2.8.9",
    doNotFocus: true,
    oauth: true
)

@Field static final String APP_VERSION = "2.8.9"
@Field static final String COMMUNITY_URL = "https://community.hubitat.com/t/release-battery-monitor-2-0/162329"
@Field static final String COFFEE_URL = "https://paypal.me/jdthomas24?locale.x=en_US&country.x=US"
@Field static final String DEFAULT_TIP_TOPIC = "best"
@Field static final String DHM_URL = "https://community.hubitat.com/t/release-device-health-monitor/163229"
@Field static final int DRAIN_MIN_SPAN_DAYS = 7
@Field static final int ANCHOR_RISE = 3
@Field static final int UNALIGNED_TRUST_DAYS = 30
@Field static final long DAY_MS = 86400000L
@Field static final long RISE_HOLD_MS = 86400000L
@Field static final int RECENT_DAYS = 30
@Field static final int RECENT_MIN_LOWS = 3
@Field static final long CONFIRM_WINDOW_MS = 172800000L
@Field static final long CONFIRM_HOLD_MS = 43200000L
@Field static final int RECENT_MIN_SPREAD_DAYS = 2

// ============================================================
// ===================== OAUTH MAPPINGS ======================
// ============================================================
mappings {
    path("/dashboard") { action: [GET: "serveDashboardPage"]  }
    path("/refresh")   { action: [GET: "forceRefreshEndpoint"] }
}

// ============================================================
// ===================== LIFECYCLE ===========================
// ============================================================
def installed() {
    if (debugMode) log.debug "Installed - initializing app"
    applyCustomLabel()
    initialize()
}

def updated() {
    if (debugMode) log.debug "Updated - re-initializing app"
    applyCustomLabel()
    unschedule()
    unsubscribe()

    initialize()

    runIn(1800, disableDebugLogging)

    // Retired confirm-toggle settings from pre-2.6.0 action pages
    ["ddReplaceConfirm", "ddResetConfirm", "ddIgnoreConfirm", "ddLastDeviceId",
     "bulkReplaceConfirm", "bulkResetConfirm", "bulkIgnoreConfirm", "bulkUnignoreConfirm",
     "snoozeConfirm", "snoozeConfirmClear"].each {
        if (settings.containsKey(it)) app.removeSetting(it)
    }

    def devList    = autoDevices ?: []
    def currentIds = devList.collect { it.id as String }
    state.history?.keySet()?.findAll { !currentIds.contains(it) }?.each { removedId ->
        state.history.remove(removedId)
        state.trend?.remove(removedId)
        state.cliffLastAlert?.remove(removedId)
        state.cliffRecent?.remove(removedId)
        state.cliffEpisode?.remove(removedId)
        state.cliffTypeSeen?.remove(removedId)
        state.disabledAt?.remove(removedId)
        state.enabledAt?.remove(removedId)
        if (debugMode) log.debug "Cleaned up removed device: ${removedId}"
    }

    if (state.replacements) {
        def before = state.replacements.size()
        state.replacements = state.replacements.findAll { r ->
            r.deviceId ? currentIds.contains(r.deviceId) : true
        }
        def pruned = before - state.replacements.size()
        if (pruned > 0 && debugMode) log.debug "Purged ${pruned} orphaned replacement history entr${pruned == 1 ? 'y' : 'ies'}"
    }

    if (state.cycleArchive) state.cycleArchive = state.cycleArchive.findAll { id, _ -> currentIds.contains(id as String) }

    if (state.pendingReplacement) {
        def pendingBefore = state.pendingReplacement.size()
        state.pendingReplacement = state.pendingReplacement.findAll { id, _ ->
            currentIds.contains(id)
        }
        def pendingPruned = pendingBefore - state.pendingReplacement.size()
        if (pendingPruned > 0 && debugMode) log.debug "Pruned ${pendingPruned} orphaned pending-replacement entr${pendingPruned == 1 ? 'y' : 'ies'}"
    }

    def migrationDirty  = false
    def migratedHistory = [:]
    state.history?.each { id, data ->
        if (data && !data.firstSeenDate) {
            def newData = new HashMap(data)
            newData.firstSeenDate = newData.replacedTime ?: newData.lastDate ?: now()
            migratedHistory[id]   = newData
            migrationDirty        = true
            if (debugMode) log.debug "Migrated firstSeenDate for device ${id}: ${new Date(newData.firstSeenDate as long)}"
        } else {
            migratedHistory[id] = data
        }
    }
    if (migrationDirty) state.history = migratedHistory

    def didMigrate = false
    state.replacements?.each { r ->
        if (!r.deviceId) {
            def match = autoDevices?.find { it.displayName == r.device }
            if (match) {
                r.deviceId = match.id
                didMigrate = true
                if (debugMode) log.debug "Migrated replacement entry deviceId for ${r.device}: ${r.deviceId}"
            }
        }
    }
    if (didMigrate) state.replacements = state.replacements

    def devList2 = autoDevices ?: []
    devList2.each { device ->
        def legacyInfo = settings["battInfo_${device.id}"]
        if (legacyInfo && legacyInfo != "" && !legacyInfo.startsWith("_sep") && !settings["battType_${device.id}"]) {
            def parts = legacyInfo.tokenize(" x")
            if (parts.size() >= 2) {
                def migratedType  = parts[0..-2].join(" ")
                def migratedCount = parts[-1]
                app.updateSetting("battType_${device.id}",  [value: migratedType,  type: "enum"])
                app.updateSetting("battCount_${device.id}", [value: migratedCount.toInteger(), type: "number"])
            } else {
                app.updateSetting("battType_${device.id}", [value: legacyInfo, type: "enum"])
                app.updateSetting("battCount_${device.id}", [value: 1, type: "number"])
            }
            app.removeSetting("battInfo_${device.id}")
            if (debugMode) log.debug "Migrated battery catalog entry for ${device.displayName}: ${legacyInfo}"
        }

    }
    syncCliffDefaults()
}

// Unset on upgrade counts as on
def infoEnabled() { return settings?.infoMode != false }
def logInfo(msg)  { if (infoEnabled()) log.info msg }

def disableDebugLogging() {
    logInfo "Battery Monitor: auto-disabling debug logging after 30 minutes"
    app.updateSetting("debugMode", [value: false, type: "bool"])
}

def initialize() {
    if (debugMode) log.debug "Initialization complete"
    if (state.replacements         == null) state.replacements         = []
    if (state.history              == null) state.history              = [:]
    if (state.trend                == null) state.trend                = [:]
    if (state.notifSnoozedUntil    == null) state.notifSnoozedUntil    = 0
    if (state.ignoredDeviceIds     == null) state.ignoredDeviceIds     = []
    if (state.pendingReplacement   == null) state.pendingReplacement   = [:]

    if (!state.accessToken) {
        try {
            createAccessToken()
        } catch (e) {
            log.error "Battery Monitor: OAuth is not enabled. Please enable OAuth in the App Code screen."
        }
    }

    scheduleReportFrequency()
    scheduleScanInterval()

    def devList = autoDevices ?: []
    if (devList) {
        subscribe(devList, "battery", batteryHandler)
    }
}

def applyCustomLabel() {
    if (settings?.customAppName) {
        if (app.label != settings?.customAppName) {
            app.updateLabel(settings.customAppName)
            if (debugMode) log.debug "App label updated to: ${settings.customAppName}"
        }
    }
}

// ============================================================
// ===================== IGNORED DEVICE HELPER ===============
// ============================================================
def isIgnored(device) {
    if (!device) return false
    def ignoredIds = (settings?.ignoredDevices?.collect { it as String }) ?: []
    return ignoredIds.contains(device.id as String)
}

// ============================================================
// ===================== DISABLED IN HUBITAT =================
// ============================================================
/** Disabled with Hubitat's own Disable control. */
private boolean isHubDisabled(device) {
    try { return device.isDisabled() == true } catch (e) { return false }
}

private boolean monitorDisabled() { settings?.monitorDisabled != false }

/** Disabled in Hubitat, and set to be left alone. */
private boolean isNotMonitored(device) { !monitorDisabled() && isHubDisabled(device) }

/** Disabled long enough that it would have been stale. */
private boolean isDisabledIssue(device) { monitorDisabled() && isHubDisabled(device) && isQuietTooLong(device) }

private void markDisabled(device) {
    def dm = state.disabledAt ?: [:]
    if (dm.containsKey(device.id as String)) return
    dm[device.id as String] = now()
    state.disabledAt = dm
}

/** Enabled again: the learned drain stays, but the time off isn't measured. */
private void resumeIfEnabled(device, Map data, level) {
    def key = device.id as String
    if (!state.disabledAt?.containsKey(key)) return
    long off = now() - (state.disabledAt[key] as Long)
    def dm = state.disabledAt
    dm.remove(key)
    state.disabledAt = dm
    def em = state.enabledAt ?: [:]
    em[key] = now()
    state.enabledAt = em
    if (off < DAY_MS) return
    data.lastDate = now()
    data.resumed  = true
    setAnchor(data, (data.lastLevel != null ? data.lastLevel : level) as Integer, false)
    logInfo "Battery Monitor: ${device.displayName} was enabled in Hubitat, drain is measured from here"
}

// ============================================================
// ===================== CLIFF-DROP DETECTION ================
// ============================================================
// LIR types are always Li-ion, so cliff detection auto-enables. 18650/RCR123A/RCR2 are
// form-factor labels (LiFePO4 variants exist), so they default off until confirmed.
def autoCliffTypes()   { return ["LIR2016", "LIR2032", "LIR2430", "LIR2450"] }
def manualCliffTypes() { return ["18650", "RCR123A", "RCR2"] }

def isAutoCliffType(battType) {
    return battType && autoCliffTypes().contains(battType)
}

def isCliffCandidateType(battType) {
    return battType && (autoCliffTypes().contains(battType) || manualCliffTypes().contains(battType))
}

def isCliffEnabled(device) {
    def val = settings["cliffEnabled_${device.id}"]
    if (val != null) return (val == true || val == "true")
    return isAutoCliffType(settings["battType_${device.id}"])
}

/**
 * Re-defaults the cliff switch when a device's battery type changes (LIR on, anything else off).
 * A manual choice made without changing the type is kept.
 */
def syncCliffDefaults(List devices = null) {
    // First run (upgrade): record current types and only fill in unset switches, so existing choices survive
    if (state.cliffTypeSeen == null) {
        def initial = [:]
        (autoDevices ?: []).each { d ->
            def t = settings["battType_${d.id}"]
            if (!t || t.startsWith("_sep")) return
            initial[d.id as String] = t
            if (settings["cliffEnabled_${d.id}"] == null) {
                app.updateSetting("cliffEnabled_${d.id}", [value: isAutoCliffType(t), type: "bool"])
            }
        }
        state.cliffTypeSeen = initial
        return
    }
    def seen = state.cliffTypeSeen ?: [:]
    boolean changed = false
    (devices ?: autoDevices ?: []).each { device ->
        def key = device.id as String
        def bt  = settings["battType_${device.id}"]
        if (!bt || bt.startsWith("_sep")) return
        if (seen[key] != bt) {
            app.updateSetting("cliffEnabled_${device.id}", [value: isAutoCliffType(bt), type: "bool"])
            seen[key] = bt
            changed = true
        }
    }
    if (changed) state.cliffTypeSeen = seen
}

// Two checks on cliff-enabled devices, ahead of EWMA and replacement logic:
//  Step:  one reading to the next drops by cliffDropThreshold (default 40), however far apart.
//  Slide: the level is cliffSlideThreshold (default 50) below the highest reading in the last
//         cliffSlideHours (default 12). The peak is the baseline, so a voltage bounce can't reset it.
// One alert per cliff: re-arms once the level holds 90%+ for 12h (new or recharged cell) or after 7 days.
def checkCliffDrop(device, oldLevel, newLevel) {
    if (device == null || newLevel == null) return
    if (isIgnored(device)) return
    if (!isCliffEnabled(device)) return

    String id = device.id as String
    int nl = newLevel as Integer
    long t = now()

    Map rec = (state.cliffRecent ?: [:]) as Map
    long win = cliffSlideHours() * 3600000L
    List pts = ((rec[id] ?: []) as List).findAll { t - (it[0] as Long) <= win }
    List peakPt = pts ? pts.max { it[1] as Integer } : null
    pts << [t, nl]
    rec[id] = pts.size() > 60 ? pts.drop(pts.size() - 60) : pts
    state.cliffRecent = rec

    Map eps = (state.cliffEpisode ?: [:]) as Map
    Map ep = eps[id] as Map
    if (ep) {
        if (nl >= 90) {
            if (!ep.highSince) { ep.highSince = t; eps[id] = ep; state.cliffEpisode = eps }
            else if (t - (ep.highSince as Long) >= 12 * 3600000L) { eps.remove(id); state.cliffEpisode = eps; ep = null; logInfo "${device.displayName}: cliff alert re-armed (held 90%+ for 12h)" }
        } else if (ep.highSince) { ep.remove("highSince"); eps[id] = ep; state.cliffEpisode = eps }
        if (ep && t - (ep.at as Long) >= 7 * 86400000L) { eps.remove(id); state.cliffEpisode = eps; ep = null }
    }

    int stepThr  = (settings?.cliffDropThreshold ?: 40).toInteger()
    int slideThr = (settings?.cliffSlideThreshold ?: 50).toInteger()
    int step  = oldLevel != null ? (oldLevel as Integer) - nl : 0
    int slide = peakPt ? (peakPt[1] as Integer) - nl : 0

    String kind = step >= stepThr ? "step" : (slide >= slideThr ? "slide" : null)
    if (!kind) return
    if (ep) {
        if (debugMode) log.debug "${device.displayName}: still falling (${nl}%), cliff alert already sent ${fmtStamp(new Date(ep.at as Long))}"
        return
    }
    eps[id] = [at: t]
    state.cliffEpisode = eps

    if (kind == "step") {
        log.warn "Battery Monitor: CLIFF DROP detected. ${device.displayName} ${oldLevel}% -> ${nl}% between two readings (threshold ${stepThr}%)"
        sendCliffAlert(device, oldLevel as Integer, nl)
    } else {
        int from = peakPt[1] as Integer
        String span = cliffSpan(t - (peakPt[0] as Long))
        log.warn "Battery Monitor: CLIFF SLIDE detected. ${device.displayName} ${from}% -> ${nl}% in ${span} (threshold ${slideThr}% within ${cliffSlideHours()}h)"
        sendCliffAlert(device, from, nl, span)
    }
}

int cliffSlideHours() { (settings?.cliffSlideHours ?: "12").toString().toInteger() }

private String cliffSpan(long ms) {
    long m = Math.max(1L, (ms / 60000L) as long)
    if (m < 60) return "${m} min"
    long h = (m / 60L) as long, r = m % 60L
    return r ? "${h}h ${r}m" : "${h}h"
}

def sendCliffAlert(device, oldLevel, newLevel, String span = null) {
    // Notifications master switch is authoritative (same rule as scheduledSummary)
    if (settings?.enablePush == false) {
        if (debugMode) log.debug "${device.displayName}: cliff alert suppressed, notifications are off"
        return
    }

    def ts  = fmtStamp(new Date())
    def what = span ? "has fallen from ${oldLevel}% to ${newLevel}% in ${span}" : "dropped ${oldLevel}% → ${newLevel}%"
    def msg = "⚡ URGENT: ${device.displayName} battery ${what} (${ts}). This is typical of a Li-ion cell nearing end of life. Replace it as soon as possible."

    def bypassSnooze = settings?.cliffBypassSnooze != false
    def snoozed      = state.notifSnoozedUntil && state.notifSnoozedUntil >= now()
    if (snoozed && !bypassSnooze) {
        if (debugMode) log.debug "${device.displayName}: cliff alert suppressed, notifications snoozed and cliffBypassSnooze is off"
        return
    }

    if (settings?.enablePush)      sendPush(msg)
    if (settings?.pushoverDevices) settings.pushoverDevices.each { it.deviceNotification(msg) }
    if (settings?.notifyDevices)   notifyDevices.each { it.deviceNotification(msg) }
}

// ============================================================
// ===================== PREFERENCES =========================
// ============================================================
preferences {
    page(name: "mainPage")
    page(name: "devicesPage")
    page(name: "notificationsPage")
    page(name: "portalPage")
    page(name: "generalPage")
    page(name: "appNamePage")
    page(name: "summaryPage")
    page(name: "historyPage")
    page(name: "deleteHistoryPage")
    page(name: "deleteHistoryConfirmPage")
    page(name: "tipsPage")
    page(name: "deviceManagePage")
    page(name: "deviceActionsPage")
    page(name: "bulkActionsPage")
    page(name: "detectionSettingsPage")
    page(name: "batteryTypesPage")
}

// ============================================================
// ===================== MAIN PAGE ===========================
// ============================================================
private String stOn(String t = "On")   { "<span style='color:var(--hubitat-success-color, #1e7b34);font-weight:600;'>${t}</span>" }
private String stOff(String t = "Off") { "<span style='color:var(--hubitat-validation-color, #b42318);font-weight:600;'>${t}</span>" }
private String stWarn(String t)        { "<span style='color:var(--hubitat-warning-color, #9a5b00);'>${t}</span>" }

def mainPage() {
    applyCustomLabel()

    def devCount = autoDevices?.size() ?: 0
    if (devCount) {
        if (!state.history) state.history = [:]
        if (!state.trend)   state.trend   = [:]
        (autoDevices ?: []).each { device ->
            app.updateSetting("deviceName_${device.id}", [value: device.displayName, type: "string"])
            if (!state.history[device.id]) {
                def lvl = device.currentValue("battery")
                state.history[device.id] = [
                    lastLevel:     lvl != null ? lvl.toInteger() : 100,
                    lastDate:      now(),
                    lastScanDate:  now(),
                    firstSeenDate: now(),
                    drain:         0.3,
                    samples:       [],
                    justReplaced:  false
                ]
                state.trend[device.id] = "Stable"
            }
        }
    }

    def snoozed   = state.notifSnoozedUntil && state.notifSnoozedUntil >= now()
    def hoursLeft = snoozed ? Math.ceil((state.notifSnoozedUntil - now()) / 3600000).toInteger() : 0
    def notifOn   = settings?.enablePush != false
    def freq      = [daily: "daily", every2: "every 2 days", every3: "every 3 days", weekly: "weekly"][settings?.reportFrequency ?: "daily"]
    def scanLabel = ["1": "hourly", "3": "every 3 hours", "6": "every 6 hours"][settings?.scanInterval ?: "3"]
    def portalOn  = state.accessToken != null

    dynamicPage(name: "mainPage", title: "", install: true, uninstall: true) {
        section(sectionClass: "app-main-overview") {
            paragraph rawHtml: true, bmStatusBannerHtml()
        }

        section(title: "<b>Reports</b>", sectionClass: "app-ui-links bm-cards bm-cards-primary") {
            href(name: "toSummary", page: "summaryPage",
                 title: "<i class='fa-solid fa-chart-simple' aria-hidden='true'></i>Summary and trends",
                 description: "Levels, drain, and what needs attention", width: 4, style: "margin:8px;")
            href(name: "toHistory", page: "historyPage",
                 title: "<i class='fa-solid fa-clock-rotate-left' aria-hidden='true'></i>Replacement history",
                 description: "Log a new battery, see how long each lasted", width: 4, style: "margin:8px;")
            href(name: "toDevManage", page: "deviceManagePage",
                 title: "<i class='fa-solid fa-screwdriver-wrench' aria-hidden='true'></i>Device management",
                 description: "Battery types, ignore, and bulk actions", width: 4, style: "margin:8px;")
        }

        section(title: "<b>Settings</b>", sectionClass: "app-ui-links bm-settings") {
            if (devCount) {
                def last = state.lastScanAt ? "Last scan ${formatTimeAgo(state.lastScanAt as Long)}" : "Not scanned yet"
                input "mainForceScan", "button", width: 12, styleClass: "bm-scan-row",
                      title: "<i class='fa-solid fa-rotate-right' aria-hidden='true'></i>Force scan now<span class='bm-scan-when'>${last}</span>"
            }
            href(name: "toDevices", page: "devicesPage",
                 title: "<i class='fa-solid fa-list-check' aria-hidden='true'></i>Monitored devices",
                 description: devCount ? "${devCount} selected" : stOff("None selected"),
                 width: 12, style: "margin:0;")
            href(name: "toDetection", page: "detectionSettingsPage",
                 title: "<i class='fa-solid fa-magnifying-glass' aria-hidden='true'></i>Auto-detection",
                 description: "New battery at +${settings?.detectionMinJump ?: 30}%, Li-ion cliff alerts",
                 width: 12, style: "margin:0;")
            href(name: "toNotifications", page: "notificationsPage",
                 title: "<i class='fa-solid fa-bell' aria-hidden='true'></i>Notifications",
                 description: notifOn ?
                     "${stOn()}, ${freq}${settings?.summaryTime ? '' : ', ' + stWarn('no time set')}${snoozed ? ' · ' + stWarn("snoozed ${hoursLeft}h") : ''}" :
                     stOff(),
                 width: 12, style: "margin:0;")
            href(name: "toPortal", page: "portalPage",
                 title: "<i class='fa-solid fa-globe' aria-hidden='true'></i>Web portal",
                 description: portalOn ? stOn() : "${stOff()} · needs OAuth",
                 width: 12, style: "margin:0;")
            href(name: "toGeneral", page: "generalPage",
                 title: "<i class='fa-solid fa-gear' aria-hidden='true'></i>General",
                 description: "${scanLabel.capitalize()} · stale after ${settings?.staleThresholdHours ?: 24}h · ${fmtDate(new Date())}",
                 width: 12, style: "margin:0;")
            href(name: "toAppName", page: "appNamePage",
                 title: "<i class='fa-solid fa-pen' aria-hidden='true'></i>App name",
                 description: bmEsc(app.label ?: "Battery Monitor 2.0"),
                 width: 12, style: "margin:0;")
        }

        helpAndSupportSection()
        section {
            input "infoMode", "bool", title: "Info logging <span style='font-size:13px;color:var(--text-color-secondary, #6b7280);'>· scan lines, warnings always log</span>",
                  defaultValue: true, submitOnChange: true
            input "debugMode", "bool", title: "Debug logging <span style='font-size:13px;color:var(--text-color-secondary, #6b7280);'>· turns off after 30 minutes</span>",
                  defaultValue: false, submitOnChange: true
        }
        versionFooterSection()
    }
}

// ============================================================
// ===================== SETTINGS SUBPAGES ===================
// ============================================================
def devicesPage() {
    dynamicPage(name: "devicesPage", title: "Monitored Devices", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() +
                "<div class='bm-hint'>Choose the battery devices to track for levels, drain, and notifications.</div>"
            input "autoDevices", "capability.battery",
                  title: "Battery devices to monitor",
                  multiple: true,
                  required: false
            paragraph rawHtml: true, "<div class='bm-msg bm-msg-warn'>After changing devices, tap <b>Done</b> on the main page to save before opening reports.</div>"
        }
    }
}

def notificationsPage() {
    def snoozed   = state.notifSnoozedUntil && state.notifSnoozedUntil >= now()
    def hoursLeft = snoozed ? Math.ceil((state.notifSnoozedUntil - now()) / 3600000).toInteger() : 0
    def notifOn   = settings?.enablePush != false

    dynamicPage(name: "notificationsPage", title: "Notifications", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() + """
<style>
  .bm-btn-align { padding-top: 22px; box-sizing: border-box; }
</style>
"""
            input "enablePush", "bool", title: "Enable notifications", defaultValue: true, submitOnChange: true, width: 4
            if (notifOn) {
                input "sendNow", "button", title: "<i class='fa-solid fa-paper-plane' style='margin-right:6px;'></i>Send now",
                      width: 3, styleClass: "bm-btn"
                def sendMsg = state.remove("sendMsg")
                if (sendMsg) paragraph rawHtml: true, bmMsgHtml(sendMsg)
            }
        }
        if (notifOn) {
            section("<b>Schedule and delivery</b>") {
                input "reportFrequency", "enum", title: "Frequency",
                      options: ["daily": "Daily", "every2": "Every 2 Days", "every3": "Every 3 Days", "weekly": "Weekly"],
                      defaultValue: "daily", width: 4
                input "summaryTime", "time", title: "Time", required: false, width: 4
                input "enablePushover", "bool", title: "Pushover markup", defaultValue: false, submitOnChange: true, width: 4
                input "notifyDevices", "capability.notification", title: "Notification devices", multiple: true, required: false, width: 6
                // Always visible: these devices receive notifications even with markup off
                input "pushoverDevices", "capability.notification",
                      title: "Pushover devices", multiple: true, required: false, width: 6
                if (settings?.enablePushover) {
                    input "pushoverPrefix", "text", title: "Pushover tags",
                          description: "e.g. [H][TITLE=Battery Report][HTML][SELFDESTRUCT=43200]",
                          required: false
                }
            }
            section("<b>What to include</b>") {
                input "notifyPoor",      "bool", title: "🔴 Low (25% or less)", defaultValue: true,  width: 4
                input "notifyFair",      "bool", title: "🟠 26 to 70%",         defaultValue: true,  width: 4
                input "notifyGood",      "bool", title: "🟢 71 to 99%",         defaultValue: false, width: 4
                input "notifyExcellent", "bool", title: "🟢 Full (100%)",       defaultValue: false, width: 4
                input "notifyHighDrain", "bool", title: "⚠️ High drain",        defaultValue: true,  width: 4
                input "notifyStale",     "bool", title: "⚠️ Stale devices",     defaultValue: true,  width: 4
                input "suppressEmptyReport",  "bool", title: "🔕 Skip when nothing to report", defaultValue: false, width: 4
                input "notifyIncludeAppLink", "bool", title: "🔗 Include app link (local only)", defaultValue: false, width: 4
            }
            section("<b>Snooze</b> ${snoozed ? bmPill("Snoozed, ${hoursLeft}h left", "amber") : bmPill("Off", "gray")}") {
                def smsg = state.remove("snoozeMsg")
                if (snoozed) {
                    def until = fmtMonthDay(new Date(state.notifSnoozedUntil as Long)) + ", " + fmtTime(new Date(state.notifSnoozedUntil as Long))
                    paragraph rawHtml: true, "<div class='bm-msg bm-msg-warn'>😴 Snoozed until <b>${until}</b>. Cliff alerts still come through by default.</div>"
                    input "snoozeClear", "button", title: "Resume now", width: 3, styleClass: "bm-btn"
                } else {
                    paragraph rawHtml: true, (smsg ? bmMsgHtml(smsg) + "<div style='height:6px;'></div>" : "") +
                        "<div class='bm-hint'>Pause notifications while you're away. Scanning continues, and cliff alerts still come through by default.</div>"
                    input "snoozeDurationDays", "number", title: "Days", defaultValue: 7, range: "1..60", required: false, width: 2
                    input "snoozeStart", "button", title: "😴 Snooze", width: 3, styleClass: "bm-btn bm-btn-align"
                }
            }
        }
    }
}

def portalPage() {
    def portalOn = state.accessToken != null
    dynamicPage(name: "portalPage", title: "Web Portal", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() +
                "<div class='bm-hint'>A live dashboard of every device, sorted by battery level. Add either link to a dashboard Link tile for one-tap access.</div>"
            if (portalOn) {
                def cloudUrl = "${getFullApiServerUrl()}/dashboard?access_token=${state.accessToken}"
                def localUrl = "${getFullLocalApiServerUrl()}/dashboard?access_token=${state.accessToken}"
                paragraph rawHtml: true, "<div class='bm-msg bm-msg-info' style='word-break:break-all;'>" +
                    "<b>Cloud (anywhere):</b><br><a href='${cloudUrl}' target='_blank'>${cloudUrl}</a><br><br>" +
                    "<b>Local (at home):</b><br><a href='${localUrl}' target='_blank'>${localUrl}</a></div>"
                input "portalTheme", "enum", title: "Portal theme", options: ["dark": "Dark", "light": "Light", "auto": "Follow device"],
                    defaultValue: "dark", required: false, width: 4
                paragraph rawHtml: true, "<div class='bm-hint'>The starting look for everyone. The ◐ button on the portal switches it, and each browser remembers its choice.</div>"
            } else {
                def hubIp = location?.hub?.localIP ?: ""
                paragraph rawHtml: true, "<div class='bm-msg bm-msg-err'><b>OAuth isn't enabled yet.</b> To turn on the portal:<br><br>" +
                    "1. Open <b>Apps Code</b> (" + hubLink("/app/list", "open it here") + ")<br>" +
                    "2. Open <b>Battery Monitor 2.0</b><br>" +
                    "3. Click <b>OAuth</b> at the top right, then <b>Enable OAuth in App</b>, then <b>Update</b><br>" +
                    "4. Come back and tap <b>Done</b>. The links appear here.</div>" + hubLinkScript()
            }
        }
    }
}

def appNamePage() {
    dynamicPage(name: "appNamePage", title: "App Name", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() +
                "<div class='bm-hint'>Rename how this app appears in your Hubitat Apps list. It updates when you return to the main page.</div>"
            input "customAppName", "text", title: "App name", required: false
        }
    }
}

def generalPage() {
    dynamicPage(name: "generalPage", title: "General", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss()
            input "scanInterval", "enum",
                  title: "Battery scan interval",
                  description: "How often levels are read. Devices also update on their own battery events.",
                  options: ["1": "Hourly", "3": "Every 3 Hours", "6": "Every 6 Hours"],
                  defaultValue: "3", submitOnChange: true
            input "staleThresholdHours", "number",
                  title: "Mark devices stale after (hours without activity)",
                  description: "Default 24. Used by the summary, banner, and notifications.",
                  defaultValue: 24, required: false
        }
        int disN = (autoDevices ?: []).count { !isIgnored(it) && isHubDisabled(it) }
        section("<b>Disabled devices</b> ${bmPill(disN ? "${disN} disabled in Hubitat" : 'None right now', disN ? 'violet' : 'gray')}") {
            input "monitorDisabled", "bool", title: "Monitor disabled devices", defaultValue: true, submitOnChange: true
            paragraph rawHtml: true, "<div class='bm-hint'>For devices you've disabled in Hubitat. Turned off, they stay in the list, but aren't counted as issues or put in messages. " +
                "They're monitored again when you enable them.</div>"
        }
        section("<b>Dates and times</b>") {
            input "dateFormat", "enum", title: "Date format",
                  description: "Used in the app, notifications and the web portal.",
                  options: ["mdy": "MM/DD/YYYY (US)", "dmy": "DD/MM/YYYY (UK, EU)", "ymd": "YYYY-MM-DD"],
                  defaultValue: "mdy", submitOnChange: true, width: 6
            input "clockFormat", "enum", title: "Clock",
                  options: ["12": "12-hour (3:45 PM)", "24": "24-hour (15:45)"],
                  defaultValue: "12", submitOnChange: true, width: 6
            paragraph "<span class='bm-hint'>Example: ${fmtDate(new Date())} ${fmtTime(new Date())}</span>"
        }
    }
}

// ============================================================
// ===================== REPORT SCHEDULING ==================
// ============================================================
def scheduleReportFrequency() {
    unschedule("reportScheduler")
    if (!summaryTime) return
    if (settings?.enablePush == false) return
    schedule(summaryTime, reportScheduler)
}

def scheduleScanInterval() {
    unschedule("scanAllDevices")
    def interval = (settings?.scanInterval ?: "3").toInteger()
    def cronExpr = ""
    switch (interval) {
        case 1:  cronExpr = "0 0 * * * ?";   break
        case 3:  cronExpr = "0 0 */3 * * ?"; break
        case 6:  cronExpr = "0 0 */6 * * ?"; break
        default: cronExpr = "0 0 */3 * * ?"; break
    }
    schedule(cronExpr, scanAllDevices)
    if (debugMode) log.debug "Battery scan scheduled every ${interval}h (cron: ${cronExpr})"
}

def scanAllDevices() {
    def devList = (autoDevices ?: []).findAll { !isIgnored(it) }
    if (!devList) return
    if (debugMode) log.debug "Running scheduled battery scan for ${devList.size()} device(s)"
    logInfo "Battery Monitor: scan started — ${devList.size()} device(s)"

    confirmPendingReplacements()

    def poor  = []
    def stale = []

    devList.each { device ->
        try {
            app.updateSetting("deviceName_${device.id}", [value: device.displayName, type: "string"])
            if (isHubDisabled(device)) { markDisabled(device); return }
            def level = device.currentValue("battery")?.toInteger()
            if (level != null) {
                updateBattery(device, level)
                if (debugMode) log.debug "Scanned ${device.displayName}: ${level}%"
                if (level <= 25 && !isBatteryDead(device)) poor  << "${device.displayName} (${level}%)"
                if (isStale(device))                        stale << device.displayName
            }
        } catch (e) {
            log.warn "Scan failed for ${device.displayName}: ${e.message}"
        }
    }

    def ts = fmtStamp(new Date())
    def msg = "SCAN: ${devList.size()} device(s) scanned at ${ts}."
    if (poor.size()  > 0) msg += " Low battery: ${poor.join(', ')}."
    if (stale.size() > 0) msg += " Stale: ${stale.join(', ')}."
    state.lastScanAt = now()
    logInfo "Battery Monitor: scan complete — ${devList.size()} device(s) processed"
}

def reportScheduler() {
    switch (reportFrequency) {
        case "daily":  scheduledSummary(); break
        case "every2": if (shouldRunEveryXDays(2)) scheduledSummary(); break
        case "every3": if (shouldRunEveryXDays(3)) scheduledSummary(); break
        case "weekly": if (shouldRunWeekly())       scheduledSummary(); break
    }
}

def shouldRunEveryXDays(daysInterval) {
    def today   = new Date().clearTime()
    def lastRun = state.lastReportRun ? new Date(state.lastReportRun).clearTime() : null
    if (!lastRun) { state.lastReportRun = now(); return true }
    def diff = (today.time - lastRun.time) / (1000 * 60 * 60 * 24)
    if (diff >= daysInterval) { state.lastReportRun = now(); return true }
    return false
}

def shouldRunWeekly() {
    def today   = new Date()
    def lastRun = state.lastReportRun ? new Date(state.lastReportRun) : null
    if (!lastRun) { state.lastReportRun = now(); return true }
    if (today.format("u") == "1") {
        def diff = (today.time - lastRun.time) / (1000 * 60 * 60 * 24)
        if (diff >= 7) { state.lastReportRun = now(); return true }
    }
    return false
}

def scheduledSummary() {
    // v2.5.31→v2.5.32: Fix — enablePush previously only gated sendPush(); notifyDevices and
    // pushoverDevices kept firing even with the toggle off (and stayed hidden/uneditable in the
    // UI once off, with no way to clear them). This makes the master switch authoritative.
    if (settings?.enablePush == false) {
        if (debugMode) log.debug "Notifications disabled (enablePush off) — skipping summary"
        return false
    }

    if (state.notifSnoozedUntil && state.notifSnoozedUntil >= now()) {
        if (debugMode) log.debug "Notifications snoozed until ${new Date(state.notifSnoozedUntil)} — skipping summary"
        return false
    }

    def devList = (autoDevices ?: []).findAll { it?.currentValue("battery") != null && !isIgnored(it) && !isNotMonitored(it) }
    if (!devList) return false

    def categories = [
        "🔴 Low (25% or less)": [list: [], enabled: notifyPoor      != null ? notifyPoor      : true],
        "🟠 26 to 70%": [list: [], enabled: notifyFair      != null ? notifyFair      : true],
        "🟢 71 to 99%": [list: [], enabled: notifyGood      != null ? notifyGood      : false],
        "🟢 Full (100%)": [list: [], enabled: notifyExcellent != null ? notifyExcellent : false]
    ]

    devList.each { device ->
        if (isBatteryDead(device)) return
        def lvl = device.currentValue("battery") != null ? device.currentValue("battery").toInteger() : 100
        def cat = lvl >= 100 ? "🟢 Full (100%)" : lvl > 70 ? "🟢 71 to 99%" : lvl > 25 ? "🟠 26 to 70%" : "🔴 Low (25% or less)"
        categories[cat].list << [device: device, name: device.displayName.trim(), level: lvl]
    }

    categories.each { cat, data ->
        categories[cat].list = data.list.sort { a, b ->
            a.level != b.level ? a.level <=> b.level : a.name <=> b.name
        }
    }

    def highDrainList = devList.findAll { device ->
        if (isBatteryDead(device)) return false
        isHighDrain(device)
    }.collect { device ->
        def lvl = device.currentValue("battery") != null ? device.currentValue("battery").toInteger() : 100
        [name: device.displayName.trim(), level: lvl, drain: displayDrain(device)]
    }.sort { a, b -> a.level != b.level ? a.level <=> b.level : a.name <=> b.name }

    def deadBatteryList = devList.findAll { isBatteryDead(it) }.collect { device ->
        [name: device.displayName.trim()]
    }.sort { a, b -> a.name <=> b.name }

    def usePushover = (settings?.enablePushover == true && settings?.pushoverPrefix?.trim())
    def prefix  = ""
    def postfix = ""

    if (usePushover) {
        def tags          = settings.pushoverPrefix.trim()
        def priorityMatch = tags =~ /^(\[[EHLNS]\])(.*)/
        if (priorityMatch) {
            prefix  = priorityMatch[0][1]
            postfix = priorityMatch[0][2].trim()
        } else {
            postfix = tags
        }
    }

    def timestamp = fmtStamp(new Date())
    def body      = "${prefix}🔋 Battery Summary — ${timestamp}\n"

    def staleDevices = devList.findAll { isStale(it) }.collect {
        def last        = getLastActivityTime(it)
        def inactiveStr = last ? formatInactive(last) : "unknown"
        [device: it, name: it.displayName, inactiveStr: inactiveStr]
    }

    def disabledList = (notifyStale != null ? notifyStale : true) ? devList.findAll { isDisabledIssue(it) } : []

    categories.each { cat, data ->
        if (data.enabled) {
            if (data.list) {
                body += "\n${cat}:\n"
                data.list.each { dev ->
                    if (cat == "🔴 Low (25% or less)") {
                        def info    = getCatalogBatteryInfo(dev.device)
                        def infoStr = info ? " (${info})" : ""
                        body += "• ${dev.level}% ${dev.name}${infoStr}\n"
                    } else {
                        body += "• ${dev.level}% ${dev.name}\n"
                    }
                }
            } else {
                body += "\n${cat}: None\n"
            }
        }
    }

    if (notifyHighDrain != null ? notifyHighDrain : true) {
        if (highDrainList) {
            body += "\n⚠️ High Drain:\n"
            highDrainList.each { dev -> body += "• ${dev.drain}%/day ${dev.name} (${dev.level}%)\n" }
        } else {
            body += "\n⚠️ High Drain: None\n"
        }
    }

    if (notifyStale != null ? notifyStale : true) {
        if (staleDevices) {
            body += "\n⚠️ Stale Devices:\n"
            staleDevices.each { d ->
                def info    = getCatalogBatteryInfo(d.device)
                def infoStr = info ? " (${info})" : ""
                body += "• ${d.name}${infoStr} — inactive ${d.inactiveStr}\n"
            }
        } else {
            body += "\n⚠️ Stale Devices: None\n"
        }
    }

    if (disabledList) {
        body += "\n🟣 Disabled in Hubitat:\n"
        disabledList.each { body += "• ${it.displayName.trim()}\n" }
    }

    if (deadBatteryList) {
        body += "\n🪫 Dead Batteries:\n"
        deadBatteryList.each { dev ->
            def foundDev = dev.deviceId
                ? devList.find { it.id == dev.deviceId }
                : devList.find { it.displayName.trim() == dev.name }
            def info    = getCatalogBatteryInfo(foundDev)
            def infoStr = info ? " (${info})" : ""
            body += "• ${dev.name}${infoStr}\n"
        }
    }

    if (suppressEmptyReport != null ? suppressEmptyReport : false) {
        def hasContent = categories.any { cat, data -> data.enabled && data.list } ||
            ((notifyHighDrain != null ? notifyHighDrain : true) && highDrainList) ||
            ((notifyStale != null ? notifyStale : true) && staleDevices) ||
            disabledList || deadBatteryList
        if (!hasContent) return false
    }

    def pushoverBody = body
    def plainBody    = body

    if (notifyIncludeAppLink != null ? notifyIncludeAppLink : false) {
        def hubIp     = location.hub.localIP
        def htmlLink  = "\n🔗 <a href='http://${hubIp}/installedapp/configure/${app.id}/mainPage'>Battery Monitor</a>"
        def plainLink = "\n🔗 Battery Monitor: http://${hubIp}/installedapp/configure/${app.id}/mainPage"
        pushoverBody += htmlLink
        plainBody    += plainLink
    }

    if (postfix) pushoverBody += "${postfix}\n"

    if (settings?.enablePush)      sendPush(pushoverBody)
    if (settings?.pushoverDevices) settings.pushoverDevices.each { it.deviceNotification(pushoverBody) }
    if (settings?.notifyDevices)   notifyDevices.each { it.deviceNotification(plainBody) }

    def poorCount  = categories["🔴 Low (25% or less)"]?.list?.size() ?: 0
    def staleCount = staleDevices?.size() ?: 0
    def deadCount  = deadBatteryList?.size() ?: 0
    return true
}

// ============================================================
// ===================== BATTERY HANDLER =====================
// ============================================================
def batteryHandler(evt) {
    def device = evt.device
    if (isIgnored(device)) return
    def level  = null
    try {
        level = evt.value ? (int) Double.parseDouble(evt.value) : null
    } catch (e) {
        log.warn "batteryHandler: Could not parse battery level '${evt.value}' for ${device?.displayName}: ${e.message}"
    }
    if (device && level != null) {
        updateBattery(device, level)
    }
}

def updateBattery(device, level) {
    def data = state.history[device.id]

    if (!data) {
        state.history[device.id] = [
            lastLevel:     level != null ? level : 100,
            lastDate:      now(),
            lastScanDate:  now(),
            firstSeenDate: now(),
            drain:         0.3,
            samples:       [],
            justReplaced:  false,
            zeroCount:     0
        ]
        state.trend[device.id] = "Stable"
        state.history = state.history
        data = state.history[device.id]
    }

    resumeIfEnabled(device, data, level)
    boolean firstBack = data.resumed && level != data.lastLevel   // first new level after being disabled

    // Cliff check runs first on the raw previous->new delta, ahead of dead-battery,
    // EWMA, and replacement logic
    checkCliffDrop(device, firstBack ? null : data.lastLevel, level)

    if (level <= 1) {
        data.zeroCount = (data.zeroCount ?: 0) + 1
    } else {
        data.zeroCount = 0
    }

    if (isBatteryDead(device)) {
        data.lastLevel    = level
        data.lastScanDate = now()
        state.history[device.id] = data
        state.history = state.history
        if (debugMode) log.debug "${device.displayName}: battery confirmed dead (${data.zeroCount} consecutive 0% readings)"
        return
    }

    if (level <= 1 && (data.zeroCount ?: 0) < 3) {
        data.justReplaced      = false
        data.replacedTime      = null
        data.drain             = 1.0
        data.samples           = []
        state.trend[device.id] = "Heavy Drain"
    }

    detectReplacement(device, level, data.lastLevel)
    if (firstBack) { data.lastDate = now(); data.remove("resumed") }

    def replacedAt = data.replacedTime ?: now()
    if (data.justReplaced && (now() - safeTime(replacedAt)) > 1000 * 60 * 60 * 24) {
        data.justReplaced = false
    }

    def days  = (now() - safeTime(data.lastDate)) / (1000 * 60 * 60 * 24)
    def hours = days * 24

    if (days > 0 && hours >= 1.0 && !data.justReplaced) {
        def lastLevel    = data.lastLevel != null ? data.lastLevel : 100
        def rawDrain     = (lastLevel - level) / days
        def clampedDrain = Math.max(0.0, Math.min(rawDrain, 5.0))
        def validSample  = (rawDrain > 0) || (rawDrain == 0 && hours >= 24)

        if (validSample) {
            def isOutlier = false
            if (data.samples && data.samples.size() >= 3) {
                def rollingAvg = data.samples.sum() / data.samples.size()
                if (rollingAvg > 0 && clampedDrain > rollingAvg * 4) {
                    isOutlier = true
                    if (debugMode) log.debug "${device.displayName}: outlier sample rejected — clampedDrain=${clampedDrain}, rollingAvg=${rollingAvg}"
                }
            }

            if (!isOutlier) {
                def alpha      = 0.3
                def prevSmooth = (data.samples && data.samples.size() > 0) ? data.samples[-1] : clampedDrain
                def smoothed   = alpha * clampedDrain + (1 - alpha) * prevSmooth
                data.samples << smoothed
                if (data.samples.size() > 10) data.samples.remove(0)
                data.lastDate = now()
            }

            if (data.samples && data.samples.size() > 0) {
                def avg = Math.min(data.samples.sum() / data.samples.size(), 3.0)
                data.ewmaDrain = avg
                updateTrend(device, avg)
            }
        }
    }

    updateSpanDrain(device.id as String, data, level)

    data.lastLevel    = level
    data.lastScanDate = now()

    state.history[device.id] = data
    state.history = state.history
}

// v2.7.0: drain is the larger of the long-term pace since an anchor (replacement, held charge-up, or
// first step seen) and a recent pace backed by 3+ new lows spread over 2+ days. Small rises are jitter;
// a 3%+ rise must hold 24h before re-anchoring, so cold-weather recovery doesn't reset history.
private void updateSpanDrain(String devId, Map data, level) {
    if (level == null || (level as Integer) <= 1) return
    int lvl = level as Integer
    if (data.anchorDate == null || data.anchorLevel == null) seedAnchor(devId, data, lvl)
    int aLvl = data.anchorLevel as Integer
    if (lvl >= aLvl + ANCHOR_RISE) {
        if (!data.riseSince) data.riseSince = now()
        else if (now() - (data.riseSince as Long) >= RISE_HOLD_MS) { setAnchor(data, lvl, true); return }
    } else {
        data.riseSince = null
    }
    def days = (now() - (data.anchorDate as Long)) / DAY_MS
    if (!data.anchorAligned && lvl < aLvl) {
        if (days < UNALIGNED_TRUST_DAYS) { setAnchor(data, lvl, true); return }
        data.anchorAligned = true
    }

    def lowMark = data.lowMark != null ? (data.lowMark as Integer) : aLvl
    def lows    = (data.lows ?: []).findAll { now() - (it.t as Long) <= RECENT_DAYS * DAY_MS }
    if (lvl < lowMark) {
        data.lowMark = lvl
        lows << [t: now(), l: lvl]
    }
    data.lows = lows

    // Explicit doubles: Groovy's Math.max/min throw on mixed BigDecimal and Integer arguments
    Double recent = null
    if (lows.size() >= RECENT_MIN_LOWS && ((lows[-1].t as Long) - (lows[0].t as Long)) / DAY_MS >= RECENT_MIN_SPREAD_DAYS) {
        double rDays = Math.max(((now() - (lows[0].t as Long)) / DAY_MS) as double, 1.0d)
        recent = (Math.max(0, (lows[0].l as Integer) - lvl) as double) / rDays
    }
    Double span = days >= DRAIN_MIN_SPAN_DAYS ? (Math.max(0, aLvl - lvl) as double) / (days as double) : null
    if (span == null && recent == null) return
    data.drain = Math.min(Math.max(span != null ? span : 0d, recent != null ? recent : 0d), 3.0d)
}

private void setAnchor(Map data, int lvl, boolean aligned) {
    data.anchorLevel   = lvl
    data.anchorDate    = now()
    data.anchorAligned = aligned
    data.lowMark       = lvl
    data.lows          = []
    data.riseSince     = null
}

/** Logged replacement level and time when known, else an unaligned anchor at the current level. */
private void seedAnchor(String devId, Map data, int lvl) {
    def rt  = data.replacedTime ? safeTime(data.replacedTime) : null
    def rep = rt ? latestReplacement(devId) : null
    def rl  = rep?.level != null ? (rep.level as Integer) : null
    if (rt && rl != null && rl >= lvl) {
        data.anchorLevel   = rl
        data.anchorDate    = rt as Long
        data.anchorAligned = true
        data.lowMark       = lvl
        data.lows          = []
    } else {
        setAnchor(data, lvl, false)
    }
}

// ============================================================
// ===================== DEAD BATTERY DETECTION ==============
// ============================================================
def isBatteryDead(device) {
    def data      = state.history?.get(device.id)
    if (!data) return false
    def level     = device.currentValue("battery")
    def zeroCount = data.zeroCount ?: 0
    return (level != null && level.toInteger() <= 1 && zeroCount >= 3)
}

// ============================================================
// ===================== DETECT REPLACEMENT ==================
// ============================================================
def detectReplacement(device, newLevel, oldLevel) {
    newLevel = newLevel != null ? newLevel : 100
    oldLevel = oldLevel != null ? oldLevel
                                : (state.history[device.id]?.lastLevel != null
                                   ? state.history[device.id].lastLevel : 0)

    if (!state.history[device.id]) {
        state.history[device.id] = [
            lastLevel:    oldLevel,
            lastDate:     now(),
            lastScanDate: now(),
            drain:        0.3,
            samples:      [],
            justReplaced: false,
            zeroCount:    0
        ]
        state.trend[device.id] = "Stable"
    }

    def data    = state.history[device.id]
    def minJump = (settings?.detectionMinJump ?: 30).toInteger()
    if (!state.pendingReplacement) state.pendingReplacement = [:]

    // A staged jump is judged against its own pre-jump level (lastLevel already holds the new reading)
    def pending = state.pendingReplacement[device.id]
    if (pending) {
        if (now() - (pending.stagedAt as Long) > CONFIRM_WINDOW_MS) {
            if (debugMode) log.debug "${device.displayName}: pending replacement expired after 48h"
            dropPending(device.id)
        } else {
            int sustainThresh = (pending.oldLevel as Integer) + minJump
            if (newLevel < sustainThresh) {
                if (debugMode) log.debug "${device.displayName}: pending replacement cancelled — level dropped back to ${newLevel}% (must hold ≥${sustainThresh}%)"
                dropPending(device.id)
                return
            }
            if (!pendingFresh(device, pending)) {
                if (debugMode) log.debug "${device.displayName}: replacement staged, waiting for a newer battery report or a 12h hold"
                return
            }
            dropPending(device.id)
            data.zeroCount = 0
            logReplacement(device, newLevel, false, pending.stagedAt as Long)
            if (debugMode) log.debug "${device.displayName}: replacement CONFIRMED — ${pending.oldLevel}% → ${newLevel}%"
            return
        }
    }

    // A jump up from a near-empty battery is unambiguous; samples are cleared at ~0%, so skip the sample/age gates
    // (unless it was just logged by hand: that jump is the same battery reporting in late)
    boolean handLogged = data?.lastManualLog && now() - (data.lastManualLog as Long) < 3 * DAY_MS
    def fromEmpty = (oldLevel as Integer) <= 5 && !handLogged

    def sampleCount = data?.samples?.size() ?: 0
    if (!fromEmpty && sampleCount < 3) {
        if (debugMode) log.debug "${device.displayName}: replacement gate — only ${sampleCount}/3 prior samples, skipping"
        return
    }

    def firstSeen = data?.firstSeenDate ?: data?.lastDate ?: now()
    def ageDays   = (now() - (firstSeen as Long)) / (1000 * 60 * 60 * 24)
    if (!fromEmpty && ageDays < 3) {
        if (debugMode) log.debug "${device.displayName}: replacement gate — device only ${ageDays.toInteger()}d old (min 3d), skipping"
        return
    }

    def lastLogged = data?.lastReplacementLogged
    if (lastLogged) {
        def hoursSinceLast = (now() - (lastLogged as Long)) / (1000 * 60 * 60)
        if (hoursSinceLast < 12) {
            if (debugMode) log.debug "${device.displayName}: replacement gate — last replacement ${hoursSinceLast.toInteger()}h ago (cooldown 12h), skipping"
            return
        }
    }

    // Batteries only drain on their own; a jump of minJump% or more means a new battery
    def largeJump = newLevel - oldLevel
    if (largeJump < minJump) return

    state.pendingReplacement[device.id] = [
        stagedAt: now(),
        evtTime:  batteryEventTime(device),
        oldLevel: oldLevel,
        newLevel: newLevel,
        jumpSize: largeJump
    ]
    state.pendingReplacement = state.pendingReplacement
    if (debugMode) log.debug "${device.displayName}: replacement staged (awaiting confirmation) — ${oldLevel}% → ${newLevel}%, jump=${largeJump}%"
}

// ============================================================
// ===================== CONFIRM PENDING REPLACEMENTS ========
// ============================================================
def confirmPendingReplacements() {
    if (!state.pendingReplacement || state.pendingReplacement.isEmpty()) return

    def minJump  = (settings?.detectionMinJump ?: 30).toInteger()
    def toRemove = []

    state.pendingReplacement.each { deviceId, pending ->
        def device = autoDevices?.find { it.id == deviceId }
        if (!device) { toRemove << deviceId; return }

        def currentLevel = device.currentValue("battery")?.toInteger()
        if (currentLevel == null) return

        if (now() - (pending.stagedAt as Long) > CONFIRM_WINDOW_MS) {
            if (debugMode) log.debug "${device.displayName}: pending replacement EXPIRED during scan"
            toRemove << deviceId
            return
        }
        int sustainThresh = (pending.oldLevel as Integer) + minJump
        if (currentLevel < sustainThresh) {
            if (debugMode) log.debug "${device.displayName}: pending replacement DISCARDED by scan — level ${currentLevel}% below ${sustainThresh}%"
            toRemove << deviceId
            return
        }
        // Same reading that staged it is not a confirmation
        if (!pendingFresh(device, pending)) return

        def histData = state.history[device.id]
        if (histData) histData.zeroCount = 0
        logReplacement(device, currentLevel, false, pending.stagedAt as Long)
        toRemove << deviceId
        if (debugMode) log.debug "${device.displayName}: replacement CONFIRMED by scan — level ${currentLevel}% held ≥${sustainThresh}%"
    }

    if (toRemove) {
        toRemove.each { state.pendingReplacement.remove(it) }
        state.pendingReplacement = state.pendingReplacement
    }
}

// ============================================================
// ===================== TREND LOGIC =========================
// ============================================================
def updateTrend(device, drain) {
    if (!device || drain == null) return

    def devType      = (device?.name ?: device?.typeName ?: "").toLowerCase()
    def isLock       = devType.contains("lock")
    def isSensor     = devType.contains("contact") || devType.contains("motion")
    def isSlowSensor = devType.contains("smoke") || devType.contains("carbonmonoxide")

    def adjustedDrain = isLock       ? drain * 0.4 :
                        isSensor     ? drain * 0.5 :
                        isSlowSensor ? drain * 0.5 : drain

    if (adjustedDrain > 5) adjustedDrain = 0.3

    def hist = state.history[device.id]
    if (hist?.samples && hist.samples.size() >= 3) {
        def avg = hist.samples.sum() / hist.samples.size()
        if (avg > 3) adjustedDrain = Math.min(adjustedDrain, 1.0)
    }

    def stableThreshold   = isLock ? 0.9 : (isSensor || isSlowSensor) ? 0.6 : 0.3
    def moderateThreshold = isLock ? 2.0 : (isSensor || isSlowSensor) ? 1.5 : 0.8

    if (adjustedDrain <= stableThreshold)       state.trend[device.id] = "Stable"
    else if (adjustedDrain < moderateThreshold) state.trend[device.id] = "Moderate"
    else                                        state.trend[device.id] = "Heavy Drain"
}

// ============================================================
// ===================== CONFIDENCE HELPERS ==================
// ============================================================
def getConfidence(device) {
    def samples = state.history?.get(device.id)?.samples?.size() ?: 0
    def minN    = 5
    if (samples < 2)     return 0.05
    if (samples >= minN) return 1.0
    return Math.min(1.0, 0.05 + 0.95 * Math.pow((samples - 1) / (minN - 1.0), 1.5))
}

def getSampleQualityLabel(device, healthStr) {
    if (healthStr == "Pending") return null
    def conf  = getConfidence(device)
    def label = conf < 0.20 ? "Low" : conf < 0.60 ? "Medium" : conf < 1.0 ? "High" : "Full"
    return "<span style='color:var(--hubitat-link-color, #1a73e8);'>${label}</span>"
}

// ============================================================
// ===================== DRAIN / HEALTH HELPERS ==============
// ============================================================
def getDrain(device) {
    def d = state.history?.get(device.id)?.drain
    return d != null ? Math.max(0d, d as double) : 0.3
}
def displayDrain(device) { return String.format("%.2f", getDrain(device)) }

def estDays(device) {
    if (health(device) == "Pending") return null
    def level = device.currentValue("battery") != null ? device.currentValue("battery").toInteger() : 100
    def drain = getDrain(device)
    if (drain <= 0) return 365
    def est = Math.round(level / drain)
    return Math.min(est, 365)
}

def health(device) {
    def hist    = state.history?.get(device.id)
    def samples = hist?.samples?.size() ?: 0

    def devType      = (device?.name ?: device?.typeName ?: "").toLowerCase()
    def isLock       = devType.contains("lock")
    def isSensor     = devType.contains("contact") || devType.contains("motion")
    def isSlowSensor = devType.contains("smoke") || devType.contains("carbonmonoxide")
    def minSamples   = (isLock || isSlowSensor) ? 7 : 5

    def daysSinceReplaced = 999
    if (hist?.replacedTime) {
        daysSinceReplaced = (now() - (hist.replacedTime as Long)) / (1000 * 60 * 60 * 24)
    } else if (hist?.firstSeenDate) {
        daysSinceReplaced = (now() - (hist.firstSeenDate as Long)) / (1000 * 60 * 60 * 24)
    } else if (hist?.lastDate) {
        daysSinceReplaced = (now() - (hist.lastDate as Long)) / (1000 * 60 * 60 * 24)
    }

    def slowReporter = (daysSinceReplaced >= 14 && samples >= 2)
    if (!slowReporter && (samples < minSamples || (daysSinceReplaced < 5 && !hist?.seeded))) return "Pending"

    def rawDrain      = getDrain(device)
    def adjustedDrain = isLock ? rawDrain * 0.4 : isSensor ? rawDrain * 0.5 : isSlowSensor ? rawDrain * 0.5 : rawDrain

    def conf     = getConfidence(device)
    def effDrain = 0.3 + conf * (adjustedDrain - 0.3)

    if (effDrain < 0.3)  return "Excellent"
    if (effDrain <= 0.8) return "Good"
    if (effDrain <= 1.5) return "Fair"
    return "Poor"
}

/** Same rule the high drain count and notification use. */
private boolean isHighDrain(device) {
    def h = health(device)
    return (h == "Poor" || h == "Fair") && getDrain(device) > 1.5
}

/** What users see. health() keeps its internal values. */
private String drainWord(device) {
    if (isBatteryDead(device)) return "Dead"
    if (health(device) == "Pending") return "Learning"
    return isHighDrain(device) ? "High" : "Normal"
}
private String drainTone(String w) { w == "Normal" ? "green" : w == "High" ? "amber" : w == "Dead" ? "red" : "gray" }

private String timeLeftText(Integer est) { est == null ? "" : est >= 365 ? "365+ days" : daysText(Math.max(1, est)) }

def getHealthDisplay(device) {
    def h       = health(device)
    def hist    = state.history?.get(device.id)
    def samples = hist?.samples?.size() ?: 0

    def devType      = (device?.name ?: device?.typeName ?: "").toLowerCase()
    def isLock       = devType.contains("lock")
    def isSlowSensor = devType.contains("smoke") || devType.contains("carbonmonoxide")
    def minSamples   = (isLock || isSlowSensor) ? 7 : 5

    if (h == "Pending") {
        def daysSinceReplaced = 0
        if (hist?.replacedTime) {
            daysSinceReplaced = ((now() - (hist.replacedTime as Long)) / (1000 * 60 * 60 * 24)).toInteger()
        } else if (hist?.firstSeenDate) {
            daysSinceReplaced = ((now() - (hist.firstSeenDate as Long)) / (1000 * 60 * 60 * 24)).toInteger()
        } else if (hist?.lastDate) {
            daysSinceReplaced = ((now() - (hist.lastDate as Long)) / (1000 * 60 * 60 * 24)).toInteger()
        }
        def minDays = 5
        return "<span style='color:#94a3b8; font-size:11px;'>⏳ ${Math.min(samples, minSamples)}/${minSamples} samples &nbsp;·&nbsp; ${Math.min(daysSinceReplaced, minDays)}/${minDays} days</span>"
    }

    return "<b>${drainWord(device)}</b>"
}

// ============================================================
// ===================== SAFE HISTORY HELPERS ================
// ============================================================
def safeTime(ts) { return (ts instanceof Number) ? ts : ts?.time }

def safeHistory(device) {
    if (!device) return [:]
    def data = state.history?.get(device.id)
    if (!data) {
        def currentLevel = device.currentValue("battery")
        data = [
            lastLevel:    currentLevel != null ? currentLevel.toInteger() : 100,
            lastDate:     now(),
            lastScanDate: now(),
            drain:        0.3,
            samples:      [],
            justReplaced: false,
            zeroCount:    0
        ]
        state.history[device.id] = data
        state.trend[device.id]   = "Stable"
    }
    return data
}

def getLastBatteryTime(device)  { return safeTime(state.history[device.id]?.lastScanDate ?: state.history[device.id]?.lastDate) }
def getLastActivityTime(device) { return safeTime(device.getLastActivity()) }

def getCatalogBatteryInfo(device) {
    if (!device) return null
    def battType  = settings["battType_${device.id}"]
    def battCount = settings["battCount_${device.id}"]
    if (battType && battType != "" && !battType.startsWith("_sep")) {
        def count        = (battCount != null && battCount.toString().trim() != "") ? battCount.toString().trim() : "1"
        def resolvedType = (battType == "Other") ? (settings["battCustomType_${device.id}"]?.trim() ?: "Other") : battType
        return "${resolvedType} x${count}"
    }
    def info = settings["battInfo_${device.id}"]
    if (!info || info == "" || info.startsWith("_sep")) return null
    return info
}

def isStale(device) { !isHubDisabled(device) && isQuietTooLong(device) }

private boolean isQuietTooLong(device) {
    def lastActivity = getLastActivityTime(device)
    if (!lastActivity) return false
    def key = device.id as String
    if (!isHubDisabled(device)) {
        if (state.disabledAt?.containsKey(key)) return false   // enabled since the last scan
        def back = state.enabledAt?.get(key)
        if (back && (back as Long) > (lastActivity as Long)) lastActivity = back as Long
    }
    def threshold = (settings?.staleThresholdHours != null && settings.staleThresholdHours > 0) ? settings.staleThresholdHours : 24
    def diffHours = (now() - lastActivity) / (1000 * 60 * 60)
    return diffHours >= threshold
}

def formatTimeAgo(ts) {
    if (!ts) return "N/A"
    ts = safeTime(ts)
    def diffMs = now() - ts
    def mins   = (diffMs / (1000 * 60)).toInteger()
    def hours  = (diffMs / (1000 * 60 * 60)).toInteger()
    def days   = (diffMs / (1000 * 60 * 60 * 24)).toInteger()
    def weeks  = (days / 7).toInteger()
    def months = (days / 30).toInteger()
    if (months >= 1) return "${months}mo ago"
    if (weeks  >= 1) return "${weeks}w ago"
    if (days   >= 1) return "${days}d ago"
    if (hours  >= 1) return "${hours}h ago"
    return "${mins}m ago"
}

def formatInactive(ts) {
    if (!ts) return "unknown"
    ts = safeTime(ts)
    def diffMs = now() - ts
    def mins   = (diffMs / (1000 * 60)).toInteger()
    def hours  = (diffMs / (1000 * 60 * 60)).toInteger()
    def days   = (diffMs / (1000 * 60 * 60 * 24)).toInteger()
    def weeks  = (days / 7).toInteger()
    def months = (days / 30).toInteger()
    if (months >= 1) return "${months}mo"
    if (weeks  >= 1) return "${weeks}w"
    if (days   >= 1) return "${days}d"
    if (hours  >= 1) return "${hours}h"
    return "${mins}m"
}

// ============================================================
// ===================== BATTERY DISPLAY =====================
// ============================================================
def getBatteryLevelDisplay(level, device = null) {
    if (device && isBatteryDead(device)) return "<span style='color:#ef4444;'>🪫 Dead</span>"
    level = (level instanceof Number ? level : null) != null ? level : 100
    def label = "${level > 70 ? "🟢" : level > 25 ? "🟠" : "🔴"} ${level}%"
    def data         = (device && state.history?.containsKey(device.id)) ? safeHistory(device) : null
    def showTag      = data?.justReplaced == true
    def replacedTime = data?.replacedTime
    if (showTag) {
        replacedTime = safeTime(replacedTime)
        def hoursSinceReplacement = (now() - replacedTime) / (1000 * 60 * 60)
        if (hoursSinceReplacement >= 24) { if (data) data.justReplaced = false; showTag = false }
    }
    if (device && showTag) label += " (Recently Replaced)"
    return label
}

// ============================================================
// ===================== BATTERY REPLACEMENT LOGGER ==========
// ============================================================
def logReplacement(device, newLevel, manual = false, Long detectedAt = null) {
    if (!device) return
    String devId = device.id as String
    if (manual) dropPending(device.id)

    def data = state.history[device.id]
    if (!data) {
        state.history[device.id] = [
            lastLevel:    newLevel != null ? newLevel : 100,
            lastDate:     now(),
            lastScanDate: now(),
            drain:        0.3,
            samples:      [],
            justReplaced: false,
            zeroCount:    0
        ]
        data = state.history[device.id]
        state.trend[device.id] = "Stable"
    }

    // First logged change: the old battery's real start is unknown, so keep when the app started watching it
    boolean firstLog = !(state.replacements ?: []).any { it.type != "restored" && (it.deviceId as String) == devId }
    Long watched     = firstLog ? data.firstSeenDate as Long : null

    // Archive the outgoing cycle (deleting this entry restores it) and seed the new one from its pace
    long t = now()
    long entryTime = detectedAt ?: t   // dated when the new battery was seen, not when it was confirmed
    Double seed = priorCycleDrain(data)
    def archive = state.cycleArchive ?: [:]
    archive[devId] = [entryTime: entryTime, trend: state.trend[device.id], data: copyCycle(data)]
    state.cycleArchive = archive

    data.drain                 = seed != null ? seed : 0.3
    data.samples               = seed != null ? (1..minSamplesFor(device)).collect { seed } : []
    data.seeded                = seed != null
    data.ewmaDrain             = seed
    data.lastLevel             = newLevel
    data.lastDate              = t
    data.lastScanDate          = t
    data.firstSeenDate         = t
    data.justReplaced          = true
    data.replacedTime          = t
    data.zeroCount             = 0
    state.trend[device.id]     = "Stable"
    data.lastReplacementLogged = t
    if (manual) data.lastManualLog = t
    setAnchor(data, (newLevel != null ? newLevel : 100) as Integer, true)

    state.replacements = state.replacements ?: []
    state.replacements << [
        deviceId: device.id,
        device:   device.displayName,
        level:    newLevel,
        date:     new Date(entryTime).format("MM/dd/yyyy", location.timeZone),
        time:     entryTime,
        type:     manual ? "manual" : "auto"
    ] + (watched ? [watchedSince: watched] : [:])
    state.replacements = state.replacements.sort { a, b -> replacementTime(b) <=> replacementTime(a) }.take(100)

    state.history[device.id] = data
    state.history = state.history
    if (seed != null) updateTrend(device, seed)
}

// ============================================================
// ===================== OAUTH PORTAL HELPERS ================
// ============================================================
def getPortalRedirectHtml(delayMs, msgText) {
    return "<!DOCTYPE html><html><head><meta charset='UTF-8'>" +
           "<script>setTimeout(function(){window.location.href='dashboard?access_token=${state.accessToken}';},${delayMs});</script>" +
           "<style>body{background:#0d0d0d;color:#fff;text-align:center;padding-top:100px;font-family:sans-serif;}p{color:#888;}" +
           "body.bm-light{background:#f3f4f6;color:#111827;}body.bm-light p{color:#6b7280;}</style>" +
           "</head><body class='${portalThemeClass()}'>${portalThemeScript()}" +
           "<h3>🔄 Refreshing...</h3><p>${msgText}</p></body></html>"
}

// ============================================================
// ===================== PORTAL ENDPOINT: REFRESH ============
// ============================================================
def forceRefreshEndpoint() {
    try {
        runIn(1, "scanAllDevices", [overwrite: true])
        return render(contentType: "text/html", data: getPortalRedirectHtml(2500, "Running battery scan..."), status: 200)
    } catch (e) {
        log.error "Battery Monitor portal refresh error: ${e}"
        return render(contentType: "text/html", data: "Error: ${e.message}", status: 500)
    }
}

// ============================================================
// ===================== PORTAL ENDPOINT: DASHBOARD ==========
// ============================================================
def serveDashboardPage() {
    try {
        def rows = buildSummaryRows()
        def ts   = fmtTime(new Date())
        def body = rows ? summaryHtml(rows, "", true) :
            "<div class='bm-ok'>No monitored devices with a battery reading yet.</div>"
        def html = """<!DOCTYPE html><html><head><meta charset='UTF-8'>
<meta name='viewport' content='width=device-width,initial-scale=1'>
<title>Battery Monitor</title>
<link rel='stylesheet' href='https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.1/css/all.min.css'>
<style>${portalCss()}</style>
<script>setTimeout(function(){ location.reload(); }, 120000);</script>
</head><body class='${portalThemeClass()}'>
${portalThemeScript()}
<div class='bm-portal'>
  <div class='bm-portal-head'>
    <div><div class='bm-portal-title'>🔋 Battery Monitor</div>
      <div class='bm-portal-sub'>Updated ${ts} · refreshes every 2 min</div></div>
    <div class='bm-portal-actions'>
      <button type='button' class='bm-theme' onclick='bmToggleTheme()' title='Switch light or dark' aria-label='Switch light or dark'><i class='fa-solid fa-circle-half-stroke'></i></button>
      <a class='bm-scan' href='refresh?access_token=${state.accessToken}'><i class='fa-solid fa-rotate-right'></i>Force scan</a>
    </div>
  </div>
  ${body}
  <div class='bm-portal-foot'>Battery Monitor v${APP_VERSION} · jdthomas24</div>
</div>
</body></html>"""
        return render(contentType: "text/html", data: html, status: 200)
    } catch (Exception e) {
        log.error "Battery Monitor portal error: ${e}"
        return render(contentType: "text/html", data: "<h3 style='color:white;font-family:sans-serif;'>Portal Error</h3><p style='color:#ccc;'>${e}</p>", status: 500)
    }
}

// Portal theme: body class bm-dark or bm-light. The summary markup's own styles are the light look (var() fallbacks);
// bm-dark overrides them. A browser's saved choice (◐ button) wins over the app setting.
private String portalThemeClass() { (settings.portalTheme ?: "dark") == "light" ? "bm-light" : "bm-dark" }

private String portalThemeScript() {
    String pref = (settings.portalTheme ?: "dark").toString()
    """<script>
(function(){
  var pref = '${pref}', saved = null;
  try { saved = localStorage.getItem('bmPortalTheme'); } catch (e) {}
  var dark = saved ? saved === 'dark' : pref === 'auto' ? !!(window.matchMedia && matchMedia('(prefers-color-scheme: dark)').matches) : pref !== 'light';
  function apply(d) { document.body.className = d ? 'bm-dark' : 'bm-light'; }
  apply(dark);
  window.bmToggleTheme = function() {
    dark = !dark; apply(dark);
    try { localStorage.setItem('bmPortalTheme', dark ? 'dark' : 'light'); } catch (e) {}
  };
})();
</script>"""
}

/** Portal shell in both themes; shares markup with the Summary page. */
private String portalCss() {
    """
  body { margin: 0; padding: 16px; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; }
  body.bm-dark { background: #0d0d0d; }
  body.bm-light { background: #f3f4f6; }
  .bm-portal { max-width: 1000px; margin: 0 auto; border-radius: 12px; padding: 18px 20px; box-sizing: border-box; }
  .bm-dark .bm-portal { background: #151515; }
  .bm-light .bm-portal { background: #fff; box-shadow: 0 1px 3px rgba(0,0,0,.08); }
  .bm-portal-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-bottom: 14px; }
  .bm-portal-actions { display: flex; align-items: center; gap: 8px; }
  .bm-portal-title { font-size: 20px; font-weight: 600; }
  .bm-dark .bm-portal-title { color: #fff; }
  .bm-light .bm-portal-title, .bm-light .bm-devname { color: #111827; font-weight: 600; }
  .bm-portal-sub { font-size: 12px; color: #8b8b8b; margin-top: 2px; }
  .bm-light .bm-portal-sub { color: #6b7280; }
  .bm-theme { width: 34px; height: 34px; border-radius: 6px; border: 1px solid #3a3a3a; background: transparent; color: #d1d5db; font-size: 15px; cursor: pointer; }
  .bm-light .bm-theme { border-color: #cfd6de; color: #374151; }
  .bm-light .bm-toolbar input { background: #fff; color: #111827; }
  .bm-scan { display: inline-flex; align-items: center; gap: 6px; padding: 7px 14px; border-radius: 6px; background: #1f618d; color: #fff; text-decoration: none; font-size: 14px; font-weight: 600; }
  .bm-scan:hover { background: #1a5276; }
  .bm-portal-foot { text-align: center; font-size: 11px; color: #555; margin-top: 18px; }
  .bm-light .bm-portal-foot { color: #9ca3af; }
  .bm-dark .bm-wrap { color: #e5e7eb; }
  .bm-dark .bm-devname { color: #fff; font-weight: 600; }
  .bm-dark .bm-stat { background: #1e1e1e; }
  .bm-dark .bm-stat:hover { border-color: #3a3a3a; }
  .bm-dark .bm-stat.bm-on { background: #17263d; border-color: #3b82f6; }
  .bm-dark .bm-stat-label, .bm-dark .bm-sub, .bm-dark .bm-muted, .bm-dark .bm-table th { color: #9ca3af; }
  .bm-dark .bm-list { border-color: #2a2a2a; }
  .bm-dark .bm-item { border-top-color: #232323; }
  .bm-dark .bm-table th { border-bottom-color: #2a2a2a; }
  .bm-dark .bm-table td { border-bottom-color: #222; }
  .bm-dark .bm-table tr.bm-row:hover td { background: #1b1b1b; }
  .bm-dark .bm-bar { background: #333; }
  .bm-dark .bm-ok { background: #12301a; color: #4ade80; }
  .bm-dark .bm-buy, .bm-dark .bm-switch { color: #d1d5db; }
  .bm-dark .bm-toolbar input { background: #1e1e1e; border-color: #333; color: #e5e7eb; }
  .bm-dark .bm-t-red   { background: #3b1212; color: #f87171; }
  .bm-dark .bm-t-green { background: #12301a; color: #4ade80; }
  .bm-dark .bm-t-amber { background: #3b2a12; color: #fbbf24; }
  .bm-dark .bm-t-gray  { background: #262626; color: #a3a3a3; }
  .bm-dark .bm-t-blue  { background: #172554; color: #93c5fd; }
  .bm-dark .bm-t-violet { background: #2a1f47; color: #b79cf8; }
  .bm-dark .bm-c-violet { color: #b79cf8; }
  .bm-dark .bm-c-red   { color: #f87171; }
  .bm-dark .bm-c-amber { color: #fbbf24; }
  .bm-dark .bm-c-green { color: #4ade80; }
  @media (max-width: 700px) {
    body { padding: 8px; }
    .bm-portal { padding: 14px 12px; }
    .bm-dark .bm-table tr.bm-row { border-color: #2a2a2a; }
  }
"""
}

// ============================================================
// ===================== SUMMARY PAGE ========================
// ============================================================
def summaryPage() {
    dynamicPage(name: "summaryPage", title: "Battery Summary & Trends", install: false) {

        if (!state.history || !autoDevices || autoDevices.size() == 0) {
            section("Setup Required") {
                paragraph "⚠ <b>Setup Not Complete</b><br><br>" +
                          "You must click <b>Done</b> after selecting your devices before viewing reports.<br><br>" +
                          "Please exit the app and reopen it, then try again."
            }
            return
        }

        def hubIp = location?.hub?.localIP ?: ""
        def rows  = buildSummaryRows()

        section("") {
            input "summaryForceScan", "button", title: "<i class='fa-solid fa-rotate-right' style='margin-right:6px;'></i>Force scan now",
                  width: 3, styleClass: "bm-sum-scan"
            if (!rows) { paragraph "No battery devices found."; return }
            paragraph rawHtml: true, summaryHtml(rows, hubIp)
        }

        section("<b>📖 Legend</b>", hideable: true, hidden: true) {
            paragraph "<div class='p-message p-message-info app-message' style='font-size:13px;'>" +
                      "<b>Battery</b>: green over 70% &nbsp;·&nbsp; orange 26 to 70% &nbsp;·&nbsp; red 25% or less. <b>Dead</b> = confirmed dead, replace now.<br><br>" +
                      "<b>Disabled in Hubitat</b> = you turned the device off with Hubitat's own Disable control. The level is its last reading.<br><br>" +
                      "<b>Drain</b>: Normal = nothing to do &nbsp;·&nbsp; High = draining faster than it should, take a look &nbsp;·&nbsp; Learning = needs about a week of data. " +
                      "<b>⚠ Draining faster lately</b> = it was fine before, something changed.<br><br>" +
                      "<b>&lt;0.01%/day</b> = very slow drain, normal for smoke and CO detectors.<br><br>" +
                      "Tap a count at the top to filter, a column header to sort, or search by name. <b>Issues only</b> hides devices with nothing flagged and is remembered in this browser." +
                      "</div>"
        }
    }
}

/** One data map per monitored, non-ignored device. Display only. */
private List buildSummaryRows() {
    def devList = (autoDevices ?: []).findAll {
        try { it?.currentValue("battery") != null && !isIgnored(it) } catch (e) { false }
    }
    def healthRank = ["Excellent": 1, "Good": 2, "Fair": 3, "Poor": 4]
    def trendRank  = ["Stable": 1, "Moderate": 2, "Heavy Drain": 3]
    return devList.collect { device ->
        def r = [dev: device, name: device.displayName ?: "Unknown Device", dead: false, level: 0,
                 h: "Pending", drain: 0.3, est: null, actMs: 0, stale: false, low: false, highDrain: false,
                 disabled: false, skipped: false, disIssue: false]
        try {
            r.dead      = isBatteryDead(device)
            r.level     = device.currentValue("battery") != null ? device.currentValue("battery").toInteger() : 0
            r.h         = r.dead ? "Dead" : health(device)
            r.drain     = getDrain(device)
            r.est       = estDays(device)
            try { r.actMs = safeTime(device.getLastActivity()) ?: 0 } catch (e) { }
            r.stale     = isStale(device)
            r.low       = !r.dead && r.level <= 25
            r.highDrain = !r.dead && (r.h == "Poor" || r.h == "Fair") && r.drain > 1.5
            r.disabled  = isHubDisabled(device)
            r.skipped   = isNotMonitored(device)
            r.disIssue  = isDisabledIssue(device)
            if (r.skipped) { r.dead = false; r.low = false; r.highDrain = false }
            r.type      = getCatalogBatteryInfo(device)
            r.replaced  = state.history?.get(device.id)?.justReplaced == true
            def trend   = state.trend?.get(device.id) ?: "Stable"
            def hR      = healthRank[r.h] ?: 2
            def tR      = trendRank[trend] ?: 1
            r.confirming = isConfirming(device)
            r.faster    = !r.dead && !r.confirming && r.h != "Pending" && tR > hR   // the old battery's trend
            if (!r.dead && r.h == "Pending") r.pendingNote = getHealthDisplay(device)
            r.seedNote  = !r.dead && r.h != "Pending" && seededRecently(device)
        } catch (e) {
            log.warn "Battery Monitor: summary row failed for ${device.displayName}: ${e.message}"
        }
        r
    }
}

/** Hub-relative link; hubLinkScript() adds any remote-access path prefix. */
private String hubLink(String path, String inner) {
    "<a href='${path}' class='bm-hublink' data-path='${path}' target='_blank'>${inner}</a>"
}

private String hubLinkScript() {
    """
<script>
(function(){
  var p = location.pathname, i = p.indexOf('/installedapp/');
  var pre = i > 0 ? p.substring(0, i) : '';
  [].forEach.call(document.querySelectorAll('a.bm-hublink'), function(a){
    a.setAttribute('href', pre + a.getAttribute('data-path'));
  });
})();
</script>
"""
}

private String bmEsc(v) {
    (v == null ? "" : v.toString()).replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace('"', "&quot;").replace("'", "&#39;")
}

/** Display-only drain; stored value stays exact. */
private String fmtDrain(d) {
    if (d == null) return "—"
    return (d as double) < 0.01 ? "<0.01" : String.format("%.2f", d as double)
}

private String bmPill(String text, String tone) {
    def t = tone in ["red", "green", "amber", "gray", "blue", "violet"] ? tone : "gray"
    "<span class='bm-pill bm-t-${t}'>${text}</span>"
}

/** Light theme colors for pills, counts, and icons. The portal overrides these for dark mode. */
private String bmToneCss() {
    """
  .bm-t-red   { background: rgba(211,47,47,.14); color: var(--hubitat-validation-color, #b42318); }
  .bm-t-green { background: rgba(34,160,69,.15); color: var(--hubitat-success-color, #1e7b34); }
  .bm-t-amber { background: rgba(224,138,0,.16); color: var(--hubitat-warning-color, #9a5b00); }
  .bm-t-gray  { background: rgba(128,128,128,.15); color: var(--text-color-secondary, #4b5563); }
  .bm-t-blue  { background: rgba(26,115,232,.14); color: var(--hubitat-link-color, #1a56c4); }
  .bm-t-violet { background: rgba(139,92,246,.16); color: #8b5cf6; color: color-mix(in srgb, #8b5cf6 75%, var(--text-color, #1f2937)); }
  .bm-c-violet { color: #8b5cf6; color: color-mix(in srgb, #8b5cf6 75%, var(--text-color, #1f2937)); }
  .bm-c-blue  { color: var(--hubitat-link-color, #1a56c4); }
  .bm-c-gray  { color: var(--text-color-secondary, #4b5563); }
  .bm-c-red   { color: var(--hubitat-validation-color, #b42318); }
  .bm-c-amber { color: var(--hubitat-warning-color, #9a5b00); }
  .bm-c-green { color: var(--hubitat-success-color, #1e7b34); }
"""
}

private String summaryHtml(List rows, String hubIp, boolean portal = false) {
    int nDead  = rows.count { it.dead }
    int nLow   = rows.count { it.low }
    int nDrain = rows.count { it.highDrain }
    int nStale = rows.count { it.stale }

    def nameLink = { r ->
        portal ? "<span class='bm-devname'>${bmEsc(r.name)}</span>" : hubLink("/device/edit/${r.dev.id}", bmEsc(r.name))
    }
    def seenText = { r -> r.actMs ? formatTimeAgo(r.actMs) : "N/A" }

    def sb = new StringBuilder()
    sb << """
<style>
  .bm-wrap { font-size: 14px; color: var(--text-color, #1f2937); }
  .bm-sum-scan button {
    display: inline-block; width: auto !important; min-height: 34px; padding: 0 14px; margin: 0;
    background: var(--surface-card, #fff); color: var(--hubitat-link-color, #1a56c4); border: 1px solid var(--surface-border, #cfd6de); border-radius: 4px; box-shadow: none;
    font-family: inherit; font-size: 14px; font-weight: 500; line-height: 34px; text-transform: none;
  }
  .bm-sum-scan button:hover { background: var(--surface-hover, #f3f6fa); }
  .bm-stats { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 8px; margin: 2px 0 12px; }
  .bm-stat { display: flex; align-items: baseline; justify-content: space-between; gap: 8px; background: var(--surface-ground, #f5f7fa); border: 1.5px solid transparent; border-radius: 6px; padding: 6px 12px; cursor: pointer; user-select: none; }
  .bm-stat:hover { border-color: var(--surface-border, #c9d3df); }
  .bm-stat.bm-on { border-color: var(--hubitat-link-color, #1a73e8); background: var(--hubitat-selection-background, #eef4fd); }
  .bm-stat-label { font-size: 13px; color: var(--text-color-secondary, #6b7280); }
  .bm-stat-num { font-size: 18px; font-weight: 600; }
  .bm-h { font-size: 15px; font-weight: 600; margin: 0; }
  .bm-headrow { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin: 0 0 6px; }
  .bm-list { border: 1px solid var(--surface-border, #e3e6ea); border-radius: 6px; margin-bottom: 14px; }
  .bm-item { display: flex; align-items: center; gap: 10px; padding: 6px 12px; border-top: 1px solid var(--surface-border, #eef0f3); }
  .bm-item:first-child { border-top: 0; }
  .bm-item-main { flex: 1; min-width: 0; }
  .bm-sub { font-size: 12px; color: var(--text-color-secondary, #6b7280); }
  .bm-buy { font-size: 13px; color: var(--text-color, #374151); }
  .bm-ok { background: rgba(34,160,69,.15); color: var(--hubitat-success-color, #1e7b34); border-radius: 6px; padding: 8px 12px; margin-bottom: 14px; }
  .bm-switch { display: inline-flex; align-items: center; gap: 6px; font-size: 13px; color: var(--text-color, #374151); cursor: pointer; user-select: none; white-space: nowrap; }
  .bm-switch input { width: 16px; height: 16px; margin: 0; cursor: pointer; }
  .bm-tools { display: flex; align-items: center; gap: 12px; }
  .bm-pill { display: inline-block; font-size: 11px; font-weight: 600; padding: 2px 9px; border-radius: 999px; white-space: nowrap; margin-left: 4px; }
  ${bmToneCss()}
  .bm-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; margin: 0 0 4px; }
  .bm-toolbar input { max-width: 220px; padding: 6px 10px; border: 1px solid var(--surface-border, #cfd6de); border-radius: 4px; font-size: 14px; }
  .bm-table { width: 100%; border-collapse: collapse; }
  .bm-table th { font-size: 12px; font-weight: 600; color: var(--text-color-secondary, #6b7280); text-align: left; padding: 8px; border-bottom: 1px solid var(--surface-border, #e3e6ea); cursor: pointer; user-select: none; white-space: nowrap; }
  .bm-table th.bm-sorted[data-dir='asc']::after { content: ' ▲'; font-size: 10px; }
  .bm-table th.bm-sorted[data-dir='desc']::after { content: ' ▼'; font-size: 10px; }
  .bm-table td { padding: 6px 8px; border-bottom: 1px solid var(--surface-border, #eef0f3); vertical-align: middle; }
  .bm-foot { font-size: 12px; color: var(--text-color-secondary, #6b7280); margin-top: 6px; }
  .bm-table tr.bm-row:hover td { background: var(--surface-hover, #fafbfc); }
  .bm-bar { display: inline-block; width: 46px; height: 6px; border-radius: 3px; background: var(--surface-border, #e5e7eb); vertical-align: middle; margin-right: 6px; overflow: hidden; }
  .bm-bar > span { display: block; height: 100%; }
  .bm-muted { color: var(--text-color-secondary, #6b7280); }
  .bm-note { font-size: 11px; margin-top: 3px; }
  @media (max-width: 700px) {
    .bm-stats { grid-template-columns: repeat(3, minmax(0, 1fr)); }
    .bm-item { flex-wrap: wrap; }
    .bm-tools { width: 100%; justify-content: space-between; }
    .bm-toolbar input { max-width: none; flex: 1; }
    .bm-table thead { display: none; }
    .bm-table tr.bm-row { display: block; border: 1px solid var(--surface-border, #e3e6ea); border-radius: 6px; margin-bottom: 8px; padding: 4px; }
    .bm-table tr.bm-row td { display: flex; justify-content: space-between; align-items: center; border: 0; padding: 4px 6px; }
    .bm-table tr.bm-row td::before { content: attr(data-label); color: var(--text-color-secondary, #6b7280); font-size: 12px; margin-right: 8px; }
  }
</style>
<div class='bm-wrap'>
<div class='bm-stats'>
  <div class='bm-stat' data-f='dead'><div class='bm-stat-label'>Dead</div><div class='bm-stat-num ${nDead ? "bm-c-red" : ""}'>${nDead}</div></div>
  <div class='bm-stat' data-f='low'><div class='bm-stat-label'>Low</div><div class='bm-stat-num ${nLow ? "bm-c-red" : ""}'>${nLow}</div></div>
  <div class='bm-stat' data-f='drain'><div class='bm-stat-label'>High drain</div><div class='bm-stat-num ${nDrain ? "bm-c-amber" : ""}'>${nDrain}</div></div>
  <div class='bm-stat' data-f='stale'><div class='bm-stat-label'>Stale</div><div class='bm-stat-num ${nStale ? "bm-c-amber" : ""}'>${nStale}</div></div>
  <div class='bm-stat bm-on' data-f='all'><div class='bm-stat-label'>Total</div><div class='bm-stat-num'>${rows.size()}</div></div>
</div>
"""

    // ---------- Needs attention ----------
    def attention = rows.findAll { it.dead || it.low || it.highDrain || it.stale || it.disIssue }.sort { a, b ->
        def pa = a.dead ? 0 : a.low ? 1 : a.highDrain ? 2 : 3
        def pb = b.dead ? 0 : b.low ? 1 : b.highDrain ? 2 : 3
        pa != pb ? pa <=> pb : a.level <=> b.level
    }
    if (!attention) {
        sb << "<div class='bm-ok'><i class='fa-solid fa-circle-check' style='margin-right:6px;'></i>Nothing needs attention</div>"
    } else {
        // What to buy: dead and low devices only
        def buy = [:]
        int untyped = 0
        attention.findAll { it.dead || it.low }.each { r ->
            def bt = settings["battType_${r.dev.id}"]
            if (!bt || bt.startsWith("_sep")) { untyped++; return }
            if (bt == "Integrated") return
            def t = bt == "Other" ? (settings["battCustomType_${r.dev.id}"]?.trim() ?: "Other") : bt
            def q = 1
            try { q = (settings["battCount_${r.dev.id}"] ?: 1) as Integer } catch (e) { }
            buy[t] = (buy[t] ?: 0) + q
        }
        def buyHtml = ""
        if (buy || untyped) {
            def parts = buy.sort { it.key }.collect { t, q -> "<b>${q}×</b> ${bmEsc(t)}" }
            if (untyped) parts << "<span class='bm-muted'>${untyped} with no type set</span>"
            buyHtml = "<div class='bm-buy'><i class='fa-solid fa-cart-shopping' style='margin-right:6px;color:var(--hubitat-link-color, #1a73e8);'></i>To replace: ${parts.join(' &nbsp;·&nbsp; ')}</div>"
        }
        sb << "<div class='bm-headrow'><div class='bm-h'>Needs attention</div>${buyHtml}</div><div class='bm-list'>"
        attention.each { r ->
            def icon = r.dead ? "fa-solid fa-battery-empty bm-c-red' style='" :
                       r.low  ? "fa-solid fa-battery-quarter bm-c-red' style='" :
                       r.highDrain ? "fa-solid fa-arrow-trend-down bm-c-amber' style='" :
                       r.disIssue ? "fa-solid fa-ban bm-c-violet' style='" :
                       "fa-regular fa-clock bm-c-amber' style='"
            def sub = []
            if (r.type) sub << bmEsc(r.type)
            if (r.low) sub << "${r.level}%"
            if (r.highDrain) sub << "${fmtDrain(r.drain)}%/day"
            sub << "last active ${seenText(r)}"
            def pills = ""
            if (r.dead)      pills += bmPill("Dead", "red")
            if (r.low)       pills += bmPill("Low", "red")
            if (r.highDrain) pills += bmPill("High drain", "amber")
            if (r.stale)     pills += bmPill("Stale", "amber")
            if (r.disabled)  pills += bmPill("Disabled in Hubitat", "violet")
            sb << "<div class='bm-item'><i class='${icon} font-size:16px;width:18px;text-align:center;' aria-hidden='true'></i>" +
                  "<div class='bm-item-main'>${nameLink(r)} <span class='bm-sub'>&nbsp;${sub.join(' · ')}</span></div>" +
                  "<div style='white-space:nowrap;'>${pills}</div></div>"
        }
        sb << "</div>"
    }

    // ---------- Table ----------
    sb << """
<div class='bm-toolbar'><div class='bm-h'>All devices</div>
<div class='bm-tools'><label class='bm-switch'><input id='bmIssues' type='checkbox'>Issues only</label>
<input id='bmSearch' type='text' placeholder='Search devices' aria-label='Search devices'></div></div>
<table class='bm-table'>
<thead><tr>
  <th class='bm-th' data-k='name' style='width:34%;'>Device</th>
  <th class='bm-th' data-k='level' style='width:15%;'>Battery</th>
  <th class='bm-th' data-k='drain' style='width:22%;'>Drain</th>
  <th class='bm-th' data-k='est' style='width:14%;'>Time left</th>
  <th class='bm-th' data-k='seen' style='width:15%;'>Last seen</th>
</tr></thead>
<tbody id='bmBody'>
"""
    def nowMs = now()
    rows.each { r ->
        def flags = []
        if (r.dead) flags << "dead"
        if (r.low) flags << "low"
        if (r.highDrain) flags << "drain"
        if (r.stale) flags << "stale"
        if (r.disIssue) flags << "disabled"

        def meta = ""
        if (r.type) meta += bmPill(bmEsc(r.type), "gray")
        if (r.replaced) meta += bmPill("✓ Replaced", "blue")
        if (r.disabled) meta += bmPill("Disabled in Hubitat", "violet")
        if (r.confirming) meta += confirmTag()
        def nameCell = "${nameLink(r)}${meta}"

        def barColor = r.skipped ? "#9ca3af" : r.level > 70 ? "#22a045" : r.level > 25 ? "#e08a00" : "#d93025"
        def battCell = "<span class='bm-bar'><span style='width:${Math.max(0, Math.min(100, r.level))}%;background:${barColor};'></span></span>" +
            "<span class='${r.skipped ? "bm-muted" : r.dead || r.level <= 25 ? "bm-c-red" : r.level <= 70 ? "bm-c-amber" : "bm-c-green"}'>${r.level}%</span>"

        def word      = r.dead ? "Dead" : r.h == "Pending" ? "Learning" : r.highDrain ? "High" : "Normal"
        def drainCell = bmPill(word, drainTone(word))
        if (word in ["Normal", "High"]) drainCell += " <span class='bm-muted'>${fmtDrain(r.drain)}%/day</span>"
        if (r.pendingNote) drainCell += "<div class='bm-note'>${r.pendingNote}</div>"
        if (r.seedNote) drainCell += "<div class='bm-note bm-muted'>From last battery</div>"
        if (r.faster) drainCell += "<div class='bm-note bm-c-amber'>⚠ Draining faster lately</div>"
        if (r.skipped) drainCell = "<span class='bm-muted'>Not monitored</span>"
        def leftCell  = r.skipped || r.dead ? "" : r.est != null ? timeLeftText(r.est as Integer) : "<span class='bm-muted'>Not yet</span>"

        def seenCell = seenText(r) + (r.stale ? bmPill("Stale", "amber") : "")

        def sortLevel  = r.dead ? -1 : r.level
        def sortDrain  = (r.dead || r.h == "Pending") ? -1 : (r.drain as double)
        def sortEst    = r.dead ? 0 : r.est != null ? r.est : 99999
        def sortSeen   = r.actMs ? ((nowMs - (r.actMs as Long)) / 1000).toLong() : 999999999L

        sb << "<tr class='bm-row' data-name=\"${bmEsc(r.name.toLowerCase())}\" data-level='${sortLevel}' " +
              "data-est='${sortEst}' data-drain='${sortDrain}' data-seen='${sortSeen}' data-flags='${flags.join(' ')}'>" +
              "<td data-label='Device'>${nameCell}</td>" +
              "<td data-label='Battery'>${battCell}</td>" +
              "<td data-label='Drain'><div>${drainCell}</div></td>" +
              "<td data-label='Time left'>${leftCell}</td>" +
              "<td data-label='Last seen'>${seenCell}</td></tr>"
    }
    sb << """
</tbody>
<tfoot><tr id='bmEmpty' style='display:none;'><td colspan='5' class='bm-muted' style='text-align:center;padding:16px;'>No devices in this group</td></tr></tfoot>
</table>
</div>
<script>
(function(){
  var tb = document.getElementById('bmBody'); if (!tb) return;
  var rows = [].slice.call(tb.querySelectorAll('tr.bm-row'));
  var f = 'all', k = 'level', asc = true;
  var issuesBox = document.getElementById('bmIssues'), key = 'bmIssuesOnly_' + location.pathname;
  try { issuesBox.checked = localStorage.getItem(key) === '1'; } catch (e) {}
  function draw(){
    var q = (document.getElementById('bmSearch').value || '').toLowerCase(), shown = 0;
    rows.sort(function(a, b){
      var x = a.getAttribute('data-' + k), y = b.getAttribute('data-' + k);
      if (k !== 'name') { x = parseFloat(x); y = parseFloat(y); }
      return (x > y ? 1 : x < y ? -1 : 0) * (asc ? 1 : -1);
    });
    rows.forEach(function(r){
      tb.appendChild(r);
      var fl = r.getAttribute('data-flags');
      var ok = (f === 'all' || (' ' + fl + ' ').indexOf(' ' + f + ' ') >= 0) &&
               (!issuesBox.checked || fl.length > 0) &&
               r.getAttribute('data-name').indexOf(q) >= 0;
      r.style.display = ok ? '' : 'none';
      if (ok) shown++;
    });
    var empty = document.getElementById('bmEmpty');
    empty.style.display = shown ? 'none' : '';
    empty.firstElementChild.textContent = issuesBox.checked && f === 'all' && !q ? 'No devices need attention' : 'No devices in this group';
    [].forEach.call(document.querySelectorAll('.bm-th'), function(t){
      t.classList.toggle('bm-sorted', t.getAttribute('data-k') === k);
      t.setAttribute('data-dir', asc ? 'asc' : 'desc');
    });
  }
  [].forEach.call(document.querySelectorAll('.bm-stat'), function(s){
    s.addEventListener('click', function(){
      [].forEach.call(document.querySelectorAll('.bm-stat'), function(x){ x.classList.remove('bm-on'); });
      s.classList.add('bm-on'); f = s.getAttribute('data-f'); draw();
    });
  });
  [].forEach.call(document.querySelectorAll('.bm-th'), function(t){
    t.addEventListener('click', function(){
      var nk = t.getAttribute('data-k'); asc = (nk === k) ? !asc : (nk !== 'drain'); k = nk; draw();
    });
  });
  document.getElementById('bmSearch').addEventListener('input', draw);
  issuesBox.addEventListener('change', function(){
    try { localStorage.setItem(key, issuesBox.checked ? '1' : '0'); } catch (e) {}
    draw();
  });
  draw();
})();
</script>
"""
    if (!portal) sb << hubLinkScript()
    return sb.toString()
}

// ============================================================
// ===================== SHARED PAGE HELPERS =================
// ============================================================
def batteryTypeOptions() {
    def o = ["": "— Not Set —"]
    o["_sep1"] = "──────── Standard ────────"
    ["AA", "AAA", "CR2", "CR1632", "CR2016", "CR2032", "CR2430", "CR2450", "CR2477", "CR123A", "9V", "ER14250", "LS14250"].each { o[it] = it }
    o["Integrated"] = "Integrated"
    o["_sep2"] = "──────── Rechargeable ────────"
    ["Rechargeable AA", "Rechargeable AAA", "LIR2016", "LIR2032", "LIR2430", "LIR2450", "18650", "RCR123A", "RCR2"].each { o[it] = it }
    o["_sep3"] = "──────── Other ────────"
    o["Other"] = "Other"
    return o
}

private Integer currentLevel(device) {
    try { return device.currentValue("battery") != null ? device.currentValue("battery").toInteger() : 100 } catch (e) { return 100 }
}

private List ignoredIdList() { (settings?.ignoredDevices?.collect { it as String }) ?: [] }

private void resetDrainHistory(device) {
    dropArchive(device.id)
    def existing = state.history[device.id] ?: [:]
    state.history[device.id] = [
        lastLevel:     existing.lastLevel ?: currentLevel(device),
        lastDate:      now(),
        lastScanDate:  now(),
        firstSeenDate: existing.firstSeenDate ?: existing.replacedTime ?: existing.lastDate ?: now(),
        replacedTime:  existing.replacedTime,
        justReplaced:  existing.justReplaced ?: false,
        drain:         0.3,
        samples:       [],
        zeroCount:     0,
        anchorLevel:   currentLevel(device),
        anchorDate:    now(),
        anchorAligned: false
    ]
    state.trend[device.id] = "Stable"
    state.history = state.history
}

private void dropArchive(id) {
    if (state.cycleArchive?.containsKey(id as String)) {
        state.cycleArchive.remove(id as String)
        state.cycleArchive = state.cycleArchive
    }
}

/** Fresh start after un-ignoring: history reset plus a Restored entry. */
private void markRestored(device) {
    dropArchive(device.id)
    def lvl = currentLevel(device)
    state.history[device.id] = [
        lastLevel: lvl, lastDate: now(), lastScanDate: now(),
        firstSeenDate: now(), replacedTime: now(), justReplaced: true,
        drain: 0.3, samples: [], zeroCount: 0,
        anchorLevel: lvl, anchorDate: now(), anchorAligned: true
    ]
    state.trend[device.id] = "Stable"
    state.history = state.history
    state.replacements = state.replacements ?: []
    state.replacements << [deviceId: device.id, device: device.displayName, level: lvl,
        date: new Date().format("MM/dd/yyyy", location.timeZone), time: now(), type: "restored"]
    state.replacements = state.replacements.sort { a, b -> replacementTime(b) <=> replacementTime(a) }.take(100)
}

/** Red = dead/low, amber = high drain/stale, purple = disabled in Hubitat, green = fine. */
private String deviceStatusColor(device) {
    try {
        if (isNotMonitored(device)) return "#8b5cf6"
        if (isBatteryDead(device) || currentLevel(device) <= 25) return "#d93025"
        if (isHubDisabled(device)) return "#8b5cf6"
        if (isHighDrain(device) || isStale(device)) return "#e08a00"
    } catch (e) { }
    return "#22a045"
}

private String bmMsgHtml(Map m) {
    if (!m) return ""
    def cls = m.tone == "ok" ? "bm-msg-ok" : m.tone == "err" ? "bm-msg-err" : "bm-msg-warn"
    return "<div class='bm-msg ${cls}'>${m.text}</div>"
}

private String bmCardsCss() {
    """
  .bm-cards button.hrefElem {
    position: relative; background: var(--surface-card, #fff); border: 1px solid var(--surface-border, #e0e0e0); border-radius: 6px; box-shadow: none;
    min-height: 62px; padding: 8px 28px 8px 48px; font-family: inherit; text-align: left;
  }
  .bm-cards button.hrefElem > span:first-child { color: var(--hubitat-link-color, #1565c0); font-weight: 600; font-size: 16px !important; }
  .bm-cards button.hrefElem > .state-incomplete-text, .bm-cards button.hrefElem > .state-complete-text { color: var(--text-color-secondary, #6b7280); font-size: 14px !important; }
  .bm-cards button.hrefElem i { position: absolute; left: 16px; top: 50%; transform: translateY(-50%); color: var(--hubitat-link-color, #1565c0); font-size: 18px; }
  .bm-cards button.hrefElem::before { color: var(--hubitat-link-color, #1565c0); }
  .bm-cards-primary button.hrefElem { background: var(--hubitat-selection-background, #eef4fd); border-color: var(--surface-border, #c7dafc); }
  .bm-cards-primary button.hrefElem:hover { background: var(--surface-hover, #e3edfc); }
  .bm-settings > .mdl-grid { border: 1px solid var(--surface-border, #e3e6ea); border-radius: 6px; overflow: hidden; padding: 0 !important; margin: 0 8px 8px; }
  .bm-settings .mdl-cell { margin: 0 !important; width: 100% !important; max-width: 100%; box-sizing: border-box; }
  .bm-settings button.hrefElem {
    display: flex; align-items: center; width: 100%; box-sizing: border-box; background: var(--surface-card, #fff); border: 0; border-bottom: 1px solid var(--surface-border, #eef0f3);
    border-radius: 0; box-shadow: none; min-height: 0; padding: 11px 44px 11px 14px; font-family: inherit; text-align: left;
  }
  .bm-settings .mdl-cell:last-child button.hrefElem { border-bottom: 0; }
  .bm-settings button.hrefElem:hover { background: var(--surface-hover, #f7f9fb); }
  .bm-settings button.hrefElem > br { display: none; }
  .bm-settings button.hrefElem > span:first-child { color: var(--text-color, #1f2937); font-weight: 500; font-size: 15px !important; }
  .bm-settings button.hrefElem > .state-incomplete-text,
  .bm-settings button.hrefElem > .state-complete-text { margin-left: auto; padding-left: 16px; color: var(--text-color-secondary, #6b7280); font-size: 14px !important; text-align: right; white-space: nowrap; }
  .bm-settings button.hrefElem i { color: var(--text-color-secondary, #6b7280); width: 18px; text-align: center; margin-right: 10px; }
  @media (max-width: 600px) {
    .bm-settings button.hrefElem { flex-wrap: wrap; }
    .bm-settings button.hrefElem > .state-incomplete-text,
    .bm-settings button.hrefElem > .state-complete-text {
      width: 100%; margin-left: 28px; padding-left: 0; text-align: left; white-space: normal; margin-top: 2px;
    }
  }
  .bm-helprow { text-align: center; font-size: 14px; color: var(--text-color-secondary, #6b7280); margin-top: 4px; }
  .bm-helprow a { color: var(--hubitat-link-color, #1565c0); text-decoration: none; margin: 0 10px; white-space: nowrap; }
  .bm-helprow a:hover { text-decoration: underline; }
  .bm-helprow i { margin-right: 5px; }
  .bm-settings .bm-scan-row button {
    display: flex; align-items: center; width: 100%; min-height: 0; margin: 0; padding: 11px 44px 11px 14px;
    background: var(--surface-ground, #f5f8fd); border: 0; border-bottom: 1px solid var(--surface-border, #eef0f3); border-radius: 0; box-shadow: none;
    font-family: inherit; font-size: 15px; font-weight: 500; color: var(--hubitat-link-color, #1a56c4); text-align: left; text-transform: none; line-height: 1.4;
  }
  .bm-settings .bm-scan-row button:hover { background: var(--hubitat-selection-background, #eef4fd); }
  .bm-settings .bm-scan-row button i { width: 18px; text-align: center; margin-right: 10px; }
  .bm-scan-when { margin-left: auto; padding-left: 16px; color: var(--text-color-secondary, #6b7280); font-size: 14px; font-weight: 400; }
"""
}

private String bmPageCss() {
    """
<style>
  ${tileSecondaryTextCss()}
  ${tipsCardCss()}
  ${bmCardsCss()}
  .bm-pill { display: inline-block; font-size: 11px; font-weight: 600; padding: 2px 9px; border-radius: 999px; white-space: nowrap; margin-left: 4px; }
  ${bmToneCss()}
  .bm-h { font-size: 15px; font-weight: 600; margin: 0 0 2px; }
  .bm-muted { color: var(--text-color-secondary, #6b7280); }
  .bm-hint { font-size: 13px; color: var(--text-color-secondary, #6b7280); }
  .bm-msg { border-radius: 6px; padding: 8px 12px; font-size: 14px; }
  .bm-msg-ok { background: rgba(34,160,69,.15); color: var(--hubitat-success-color, #1e7b34); }
  .bm-msg-warn { background: rgba(224,138,0,.16); color: var(--hubitat-warning-color, #9a5b00); }
  .bm-msg-err { background: rgba(211,47,47,.14); color: var(--hubitat-validation-color, #b42318); }
  .bm-msg-info { background: rgba(26,115,232,.14); color: var(--hubitat-link-color, #1a56c4); }
  .bm-msg-muted { background: var(--surface-ground, #f5f7fa); color: var(--text-color-secondary, #6b7280); }
  .bm-stats { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin-bottom: 10px; }
  .bm-stat { background: var(--surface-ground, #f5f7fa); border-radius: 6px; padding: 6px 12px; }
  .bm-stat-label { font-size: 12px; color: var(--text-color-secondary, #6b7280); }
  .bm-stat-num { font-size: 16px; font-weight: 600; }
  .bm-btn button {
    min-height: 36px; width: 100%; padding: 0 12px; border-radius: 4px; font-family: inherit; font-size: 14px;
    box-shadow: none; background: var(--surface-card, #fff); color: var(--hubitat-link-color, #1a56c4); border: 1px solid var(--surface-border, #cfd6de);
  }
  .bm-btn button:hover { background: var(--surface-hover, #f3f6fa); }
  .bm-btn-primary button { background: #1a73e8 !important; color: #fff !important; border-color: var(--hubitat-link-color, #1a73e8) !important; }
  .bm-past summary { cursor: pointer; color: var(--hubitat-link-color, #1565c0); }
  .bm-past div { font-size: 13px; color: var(--text-color-secondary, #6b7280); padding-top: 3px; white-space: nowrap; }
  .bm-btn-danger button { color: var(--hubitat-validation-color, #b42318) !important; }
  .bm-table { width: 100%; border-collapse: collapse; font-size: 14px; }
  .bm-table th { font-size: 12px; font-weight: 600; color: var(--text-color-secondary, #6b7280); text-align: left; padding: 6px 8px; border-bottom: 1px solid var(--surface-border, #e3e6ea); }
  .bm-table td { padding: 6px 8px; border-bottom: 1px solid var(--surface-border, #eef0f3); vertical-align: middle; }
  @media (max-width: 600px) {
    .bm-stat { padding: 6px 8px; }
    .bm-stat-num { font-size: 13px; }
    .bm-quick { width: calc(50% - 16px) !important; display: inline-block; }
  }
</style>
"""
}

// ===================== DATE DISPLAY =====================
// Display only. Stored history dates stay MM/dd/yyyy text (older entries: yyyy-MM-dd HH:mm).
private String datePattern(boolean year = true) {
    switch (settings?.dateFormat) {
        case "dmy": return year ? "dd/MM/yyyy" : "dd/MM"
        case "ymd": return year ? "yyyy-MM-dd" : "MM-dd"
        default:    return year ? "MM/dd/yyyy" : "MM/dd"
    }
}
private String fmtDate(Date d)      { d.format(datePattern(), location.timeZone) }
private String fmtTime(Date d)      { d.format(settings?.clockFormat == "24" ? "HH:mm" : "h:mm a", location.timeZone) }
private String fmtStamp(Date d)     { d.format(datePattern(false), location.timeZone) + " " + fmtTime(d) }
private String fmtMonthDay(Date d)  { d.format(settings?.dateFormat == "mdy" || !settings?.dateFormat ? "MMM d" : "d MMM", location.timeZone) }

private String displayDate(Map r) {
    if (r?.time instanceof Number) return fmtDate(new Date(r.time as long))
    def d = r?.date?.toString()
    if (!d) return ""
    try {
        return fmtDate((d =~ /^\d{4}-\d{2}-\d{2}/) ? new Date().parse("yyyy-MM-dd HH:mm", d) : new Date().parse("MM/dd/yyyy", d))
    } catch (e) { return d }
}

/** Sort key for history entries. Dates are stored as MM/dd/yyyy text, which sorts by month, not year. */
private long replacementTime(r) {
    if (r?.time instanceof Number) return r.time as long
    def d = r?.date?.toString()
    if (!d) return 0L
    try {
        return (d =~ /^\d{4}-\d{2}-\d{2}/) ? new Date().parse("yyyy-MM-dd HH:mm", d).time : new Date().parse("MM/dd/yyyy", d).time
    } catch (e) {
        return 0L
    }
}

private Map latestReplacement(String devId) {
    def mine = (state.replacements ?: []).findAll { (it.deviceId as String) == devId }
    return mine ? mine.max { replacementTime(it) } : null
}

private Long batteryEventTime(device) {
    try { return device.currentState("battery")?.date?.time } catch (e) { return null }
}

/** Confirmed by a battery report newer than the one that staged it, or by holding 12h. */
private boolean pendingFresh(device, Map pending) {
    Long et   = batteryEventTime(device)
    Long base = (pending.evtTime ?: pending.stagedAt) as Long
    if (et != null && base != null && et > base) return true
    return now() - (pending.stagedAt as Long) >= CONFIRM_HOLD_MS
}

private void dropPending(id) {
    state.pendingReplacement?.remove(id)
    state.pendingReplacement = state.pendingReplacement
}

private Map copyCycle(Map d) {
    def c = [:]
    d?.each { k, v -> c[k] = (v instanceof List) ? v.collect { it instanceof Map ? new HashMap(it) : it } : v }
    return c
}

/** Outgoing battery's long-term pace (anchor to lowest reading over 7+ days), or null if not known yet. */
private Double priorCycleDrain(Map d) {
    if (!d?.anchorAligned || d.anchorDate == null || d.anchorLevel == null) return null
    double days = (now() - (d.anchorDate as Long)) / (DAY_MS as double)
    if (days < DRAIN_MIN_SPAN_DAYS) return null
    int aLvl = d.anchorLevel as Integer
    int low  = d.lowMark != null ? (d.lowMark as Integer) : aLvl
    double pace = (Math.max(0, aLvl - low) as double) / days
    return Math.min(pace, 3.0d)
}

private int minSamplesFor(device) {
    def t = (device?.name ?: device?.typeName ?: "").toLowerCase()
    return (t.contains("lock") || t.contains("smoke") || t.contains("carbonmonoxide")) ? 7 : 5
}

private boolean seededRecently(device) {
    def h = state.history?.get(device.id)
    return h?.seeded == true && h.replacedTime != null && now() - safeTime(h.replacedTime) < 7 * DAY_MS
}

private boolean sameDevice(a, b) {
    return (a.deviceId && b.deviceId) ? (a.deviceId as String) == (b.deviceId as String) : a.device == b.device
}

/** Days a logged battery lasted (to the device's next logged replacement); null while in use. */
private Integer lastedDays(Map r, List all) {
    long t = replacementTime(r)
    if (!t || r?.type == "restored") return null
    def later = all.findAll { o -> o.type != "restored" && sameDevice(o, r) && replacementTime(o) > t }
    if (!later) return null
    long nt = replacementTime(later.min { replacementTime(it) })
    return Math.round((nt - t) / (DAY_MS as double)) as Integer
}

/** Calendar days since a battery went in. */
private Integer daysInUse(Map r) {
    long t = replacementTime(r)
    if (!t) return null
    return Math.round((new Date().clearTime().time - new Date(t).clearTime().time) / (DAY_MS as double)) as Integer
}

private String daysText(Integer d) { d == null ? "" : d <= 0 ? "Today" : "${d} day${d == 1 ? '' : 's'}" }

/** A new battery was detected and is waiting on a newer report or the 12h hold. */
private boolean isConfirming(device) {
    def p = state.pendingReplacement?.get(device.id)
    return p?.stagedAt != null && now() - (p.stagedAt as Long) <= CONFIRM_WINDOW_MS
}

private String confirmTag() { "<div style='margin:3px 0 0 -4px;'>${bmPill('New battery detected, will log automatically', 'amber')}</div>" }

private long stagedTime(device) { (state.pendingReplacement?.get(device.id)?.stagedAt ?: 0L) as long }

/** When the app started watching the battery an entry replaced, for a device's first logged change. */
private Long watchedSince(Map r) {
    if (r?.watchedSince) return r.watchedSince as Long
    def arc = canRestore(r) ? state.cycleArchive?.get(r.deviceId as String) : null
    return arc?.data?.firstSeenDate as Long
}

/**
 * How long the last battery lasted; opens to list earlier ones. reps = one device's entries, newest first.
 * staged = time of a detected change not logged yet (0 if none). The oldest battery has no logged start,
 * so it counts from when the app started watching it.
 */
private String pastBatteriesHtml(List reps, Long staged = 0L, device = null) {
    def txt  = { n -> n > 0 ? daysText(n as Integer) : "Under a day" }
    def past = []
    reps.eachWithIndex { r, i ->
        Integer n = i || !staged ? lastedDays(r, reps) : r.type == "restored" ? null : daysBetween(replacementTime(r), staged)
        if (n != null) past << [short: txt(n), text: "In ${displayDate(r)}, lasted ${txt(n).toLowerCase()}"]
    }
    def logged = reps.findAll { it.type != "restored" }
    Long since = logged ? watchedSince(logged[-1]) : staged ? state.history?.get(device?.id)?.firstSeenDate as Long : null
    long end   = logged ? replacementTime(logged[-1]) : (staged ?: 0L)
    if (since && end) {
        Integer n = daysBetween(since, end)
        if (n > 0) past << [short: daysText(n), text: "Before ${displayDate([time: end])}, lasted ${daysText(n)}"]
    }
    if (!past) return ""
    if (past.size() == 1) return "<b>${past[0].short}</b>"
    return "<details class='bm-past'><summary><b>${past[0].short}</b></summary>" + past.collect { "<div>${it.text}</div>" }.join("") + "</details>"
}

private Integer daysBetween(long a, long b) { Math.round((b - a) / (DAY_MS as double)) as Integer }

private String lastedCell(Map r, List all) {
    if (r?.type == "restored") return "<span class='bm-muted'>—</span>"
    Integer d = lastedDays(r, all)
    return d != null ? "${d} day${d == 1 ? '' : 's'}" : "<span class='bm-muted'>In use</span>"
}

/** True when deleting this entry can restore the battery data it replaced. */
private boolean canRestore(Map r) {
    def arc = r?.deviceId ? state.cycleArchive?.get(r.deviceId as String) : null
    return arc != null && r.time != null && (arc.entryTime as Long) == (r.time as Long)
}

private String entryKey(Map r) { return "${r.deviceId ?: r.device}|${r.time ?: r.date}|${r.level}|${r.type}" }

/** Puts back the archived cycle, continuing from the current reading so the jump isn't detected again. */
private boolean restoreCycle(String devId) {
    def arc = state.cycleArchive?.get(devId)
    if (!arc?.data) return false
    def device = autoDevices?.find { (it.id as String) == devId }
    def d = copyCycle(arc.data)
    def cur = null
    try { cur = device?.currentValue("battery") } catch (e) { }
    if (cur != null) d.lastLevel = cur as Integer
    d.lastScanDate          = now()
    d.justReplaced          = false
    d.lastReplacementLogged = now()
    state.history[devId] = d
    state.history = state.history
    if (arc.trend) { state.trend[devId] = arc.trend; state.trend = state.trend }
    state.cycleArchive.remove(devId)
    state.cycleArchive = state.cycleArchive
    dropPending(devId)
    return true
}

private String historyTypePill(String type) {
    type == "manual"   ? bmPill("Manual", "blue") :
    type == "auto"     ? bmPill("Auto", "green") :
    type == "restored" ? bmPill("Restored", "gray") : bmPill("?", "gray")
}

// ============================================================
// ===================== BUTTON HANDLER ======================
// ============================================================
void appButtonHandler(String btn) {
    switch (btn) {
        case "daReplace":    state.daPending = [action: "replace", deviceId: state.daDeviceId]; break
        case "daReset":      state.daPending = [action: "reset",   deviceId: state.daDeviceId]; break
        case "daIgnore":     state.daPending = [action: "ignore",  deviceId: state.daDeviceId]; break
        case "daCancel":     state.remove("daPending"); break
        case "daConfirm":    runDeviceAction(); break
        case "bulkSelDead":  bulkQuickSelect("dead"); break
        case "bulkSelLow":   bulkQuickSelect("low"); break
        case "bulkSelStale": bulkQuickSelect("stale"); break
        case "bulkSelClear": app.updateSetting("bulkSelectedDevices", [value: [], type: "enum"]); break
        case "bulkApply":    runBulkAction(); break
        case "histLog":      runHistoryAction("replace"); break
        case "histReset":    state.histPending = settings?.histLogDevice as String; break
        case "histCancel":   state.remove("histPending"); break
        case "histConfirm":  runHistoryAction("reset"); break
        case "sendNow":      sendNotificationNow(); break
        case "mainForceScan":    scanAllDevices(); break
        case "summaryForceScan": scanAllDevices(); break
        case "snoozeStart":
            def days = 7
            try { days = Math.max(1, (settings?.snoozeDurationDays ?: 7) as Integer) } catch (e) { }
            state.notifSnoozedUntil = now() + (days * 86400000L)
            break
        case "snoozeClear":
            state.notifSnoozedUntil = 0
            state.snoozeMsg = [tone: "ok", text: "Snooze cleared. Notifications resumed."]
            break
    }
}

// ============================================================
// ===================== DEVICE MANAGE PAGE ==================
// ============================================================
def deviceManagePage(Map params = [:]) {
    def ignoredIds   = ignoredIdList()
    def ignoredNames = (autoDevices ?: []).findAll { ignoredIds.contains(it.id as String) }.collect { it.displayName }
    int untyped = (autoDevices ?: []).count { dev ->
        def t = settings["battType_${dev.id}"] ?: ""
        !t || t.startsWith("_sep") || (t == "Other" && !(settings["battCustomType_${dev.id}"]?.trim()))
    }

    dynamicPage(name: "deviceManagePage", title: "Device Battery Management", install: false) {
        section(sectionClass: "app-ui-links bm-cards") {
            paragraph rawHtml: true, bmPageCss()
            href name: "toDeviceActions", page: "deviceActionsPage",
                 title: "<i class='fa-solid fa-sliders' aria-hidden='true'></i>Device actions",
                 description: "Type, cliff detection, replacements, and history for one device", width: 6, style: "margin:8px;"
            href name: "toBulkActions", page: "bulkActionsPage",
                 title: "<i class='fa-solid fa-layer-group' aria-hidden='true'></i>Bulk actions",
                 description: "Log replacements, reset, ignore, or restore several at once", width: 6, style: "margin:8px;"
            href name: "toBatteryTypes", page: "batteryTypesPage",
                 title: "<i class='fa-solid fa-battery-half' aria-hidden='true'></i>Battery types",
                 description: untyped ? "${untyped} device${untyped == 1 ? '' : 's'} need a type" : "All devices have a type",
                 width: 6, style: "margin:8px;"
        }
        if (ignoredNames) {
            section {
                paragraph rawHtml: true, "<div class='bm-msg bm-msg-warn'><i class='fa-solid fa-ban' style='margin-right:6px;'></i><b>${ignoredNames.size()} ignored:</b> " +
                    "${ignoredNames.collect { bmEsc(it) }.join(', ')}. Restore from Device actions or Bulk actions.</div>"
            }
        }
    }
}

// ============================================================
// ===================== DETECTION SETTINGS PAGE =============
// ============================================================
def detectionSettingsPage() {
    dynamicPage(name: "detectionSettingsPage", title: "Auto-Detection Settings", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() + "<div class='bm-h'>Replacement detection</div>" +
                "<div class='bm-hint'>An upward jump of at least this much is logged as a replacement once a newer report confirms it, or after it holds 12 hours.</div>"
            input "detectionMinJump", "number",
                  title: "Minimum upward jump (%)",
                  description: "Default 30. 25 to 30 works well; under 15 risks false positives.",
                  defaultValue: 30, range: "15..60", required: false, width: 6
            href name: "tipsDetection", page: "tipsPage", params: [topic: "detection"],
                 title: "<i class='pi pi-info-circle' aria-hidden='true'></i>How replacement detection works",
                 description: "Rules, confirmation, and cooldown", width: 6, style: "margin:8px;"
        }
        section {
            paragraph rawHtml: true, "<div class='bm-h'>⚡ Li-ion cliff alerts</div>" +
                "<div class='bm-hint'>Urgent alert when a cliff-enabled device crashes, either in one big step or a fast slide of smaller ones. One alert per cliff. Turn it on per device in Battery types or Device actions.</div>"
            input "cliffDropThreshold", "number",
                  title: "Step: drop between two readings (%)",
                  description: "Default 40. Catches a sudden fall in one report.",
                  defaultValue: 40, range: "15..90", required: false, width: 6
            input "cliffSlideThreshold", "number",
                  title: "Slide: drop from the recent high (%)",
                  description: "Default 50. Catches a fast fall in smaller steps.",
                  defaultValue: 50, range: "20..95", required: false, width: 6
            input "cliffSlideHours", "enum",
                  title: "Slide window",
                  options: ["6": "6 hours", "12": "12 hours", "24": "24 hours"],
                  defaultValue: "12", required: false, width: 6
            href name: "tipsCliff", page: "tipsPage", params: [topic: "cliff"],
                 title: "<i class='pi pi-info-circle' aria-hidden='true'></i>How cliff alerts work",
                 description: "Which battery types, and why", width: 6, style: "margin:8px;"
            input "cliffBypassSnooze", "bool",
                  title: "Cliff alerts bypass Notification Snooze (recommended)",
                  defaultValue: true
        }
    }
}

// ============================================================
// ===================== BATTERY TYPES PAGE ==================
// ============================================================
def batteryTypesPage() {
    def devList = (autoDevices ?: []).sort { a, b -> a.displayName.trim().toLowerCase() <=> b.displayName.trim().toLowerCase() }
    def needsType = { dev ->
        def t = settings["battType_${dev.id}"] ?: ""
        !t || t.startsWith("_sep") || (t == "Other" && !(settings["battCustomType_${dev.id}"]?.trim()))
    }
    syncCliffDefaults(devList)
    def unassigned = devList.findAll { needsType(it) }
    def assigned   = devList.findAll { !needsType(it) }
    def opts       = batteryTypeOptions()

    dynamicPage(name: "batteryTypesPage", title: "Battery Types", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() +
                "<style>.bm-bt-name { padding-top: 14px; font-size: 14px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }" +
                "@media (max-width: 600px) { .bm-bt-name { padding-top: 10px; font-weight: 600; }" +
                " .bm-bt-type, .bm-bt-custom { width: calc(65% - 16px) !important; display: inline-block; }" +
                " .bm-bt-qty { width: calc(35% - 16px) !important; display: inline-block; }" +
                " .bm-bt-cliff { width: calc(100% - 16px) !important; border-bottom: 1px solid var(--surface-border, #eef0f3); padding-bottom: 6px; } }</style>" +
                "<div class='bm-hint'>Assign a type and quantity so notifications and the to-replace list show what to buy. " +
                "<b>⚡ Cliff</b> turns on Li-ion cliff alerts for that device. Changes save when you tap Done.</div>"
            href name: "tipsCliffTypes", page: "tipsPage", params: [topic: "cliff"],
                 title: "<i class='pi pi-info-circle' aria-hidden='true'></i>Which batteries need cliff detection?",
                 description: "LIR, 18650, RCR, and custom cells", width: 6, style: "margin:8px;"
        }
        section("<b>Needs a type</b> ${unassigned ? bmPill("${unassigned.size()}", "red") : bmPill("All assigned", "green")}",
                hideable: true, hidden: !unassigned) {
            if (!unassigned) paragraph "All devices have a battery type."
            unassigned.each { dev -> batteryTypeRow(dev, opts) }
        }
        section("<b>Assigned</b> ${bmPill("${assigned.size()}", "blue")}", hideable: true, hidden: true) {
            if (!assigned) paragraph "No devices assigned yet."
            assigned.each { dev -> batteryTypeRow(dev, opts) }
        }
    }
}

/** One compact row: name, type, (custom), qty, cliff. Widths total 12. */
private void batteryTypeRow(dev, Map opts) {
    def t       = settings["battType_${dev.id}"]
    def isOther = t == "Other"
    def lvl     = "—"
    try { def l = dev.currentValue("battery"); if (l != null) lvl = "${l}%" } catch (e) { }
    paragraph rawHtml: true, "<div class='bm-bt-name'>${bmEsc(dev.displayName)} <span class='bm-muted'>${lvl}</span></div>", width: isOther ? 3 : 4
    input "battType_${dev.id}", "enum", title: "", options: opts, required: false,
          defaultValue: t ?: "", submitOnChange: true, width: 3, styleClass: "bm-bt-type"
    if (isOther) {
        input "battCustomType_${dev.id}", "text", title: "", description: "Custom type",
              required: false, width: 2, styleClass: "bm-bt-custom"
    }
    input "battCount_${dev.id}", "number", title: "", description: "Qty",
          defaultValue: settings["battCount_${dev.id}"] ?: 1, required: false, range: "1..99", width: isOther ? 1 : 2,
          styleClass: "bm-bt-qty"
    input "cliffEnabled_${dev.id}", "bool", title: "⚡ Cliff",
          defaultValue: (settings["cliffEnabled_${dev.id}"] != null) ? settings["cliffEnabled_${dev.id}"] : isAutoCliffType(t),
          width: 3, styleClass: "bm-bt-cliff"
}

// ============================================================
// ===================== BULK ACTIONS PAGE ===================
// ============================================================
def bulkActionsPage() {
    def cooldownMs  = 60000
    def elapsed     = now() - (state.bulkActionLastRun ?: 0)
    def secondsLeft = elapsed < cooldownMs ? Math.ceil((cooldownMs - elapsed) / 1000).toInteger() : 0
    def res         = state.remove("bulkResult")
    def ignored     = ignoredIdList()
    def devList     = (autoDevices ?: []).sort { a, b -> a.displayName.trim().toLowerCase() <=> b.displayName.trim().toLowerCase() }
    def action      = settings?.bulkAction ?: "replace"
    def selected    = (settings?.bulkSelectedDevices ?: []).collect { it as String }
    def actions     = [replace: "Log battery replacement", reset: "Reset drain history (no replacement)",
                       ignore: "Ignore devices", restore: "Restore ignored devices"]

    dynamicPage(name: "bulkActionsPage", title: "Bulk Actions", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() + "<div class='bm-h'>1. Choose an action</div>"
            input "bulkAction", "enum", title: "", options: actions, defaultValue: "replace",
                  required: true, submitOnChange: true
        }
        section {
            paragraph rawHtml: true, "<div class='bm-h'>2. Select devices</div><div class='bm-hint'>Quick select, or pick from the list.</div>"
            input "bulkSelDead",  "button", title: "All dead",  width: 3, styleClass: "bm-btn bm-quick"
            input "bulkSelLow",   "button", title: "All low",   width: 3, styleClass: "bm-btn bm-quick"
            input "bulkSelStale", "button", title: "All stale", width: 3, styleClass: "bm-btn bm-quick"
            input "bulkSelClear", "button", title: "Clear",     width: 3, styleClass: "bm-btn bm-quick"
            input "bulkSelectedDevices", "enum", title: "",
                  options: devList.collectEntries { d -> [(d.id as String): bulkLabel(d, ignored)] },
                  multiple: true, required: false, submitOnChange: true
        }
        section {
            int n = selected.size()
            def verbs = [replace: "be logged as replaced", reset: "have drain history reset (no replacement logged)",
                         ignore: "be ignored", restore: "be restored"]
            def review = n ? "<b>${n}</b> device${n == 1 ? '' : 's'} will ${verbs[action]}." : "Select at least one device."
            paragraph rawHtml: true, (res ? bmMsgHtml(res) + "<div style='height:8px;'></div>" : "") +
                "<div class='bm-msg ${n ? 'bm-msg-info' : 'bm-msg-muted'}'>${review}</div>"
            if (secondsLeft > 0) {
                paragraph rawHtml: true, "<div class='bm-hint'><i class='fa-regular fa-clock' style='margin-right:4px;'></i>" +
                    "Bulk actions pause for 60 seconds after each run. Available again in about ${secondsLeft}s.</div>"
            } else {
                input "bulkApply", "button", title: "Apply", width: 3, styleClass: "bm-btn bm-btn-primary"
            }
        }
    }
}

private String bulkLabel(d, List ignored) {
    def tags = []
    try {
        if (ignored.contains(d.id as String)) {
            tags << "ignored"
        } else {
            if (isHubDisabled(d)) tags << "disabled in Hubitat"
            if (isNotMonitored(d)) return "${d.displayName} (${currentLevel(d)}%) · ${tags.join(', ')}"
            if (isBatteryDead(d)) tags << "dead"
            else if (currentLevel(d) <= 25) tags << "low"
            if (isStale(d)) tags << "stale"
        }
    } catch (e) { }
    return "${d.displayName} (${currentLevel(d)}%)" + (tags ? " · ${tags.join(', ')}" : "")
}

private void bulkQuickSelect(String kind) {
    def ignored = ignoredIdList()
    def ids = (autoDevices ?: []).findAll { d ->
        if (ignored.contains(d.id as String) || isNotMonitored(d)) return false
        try {
            if (kind == "dead")  return isBatteryDead(d)
            if (kind == "low")   return !isBatteryDead(d) && currentLevel(d) <= 25
            if (kind == "stale") return isStale(d)
        } catch (e) { }
        return false
    }.collect { it.id as String }
    app.updateSetting("bulkSelectedDevices", [value: ids, type: "enum"])
}

private void runBulkAction() {
    if (now() - (state.bulkActionLastRun ?: 0) < 60000) {
        state.bulkResult = [tone: "warn", text: "Bulk actions are pausing between runs. Try again shortly."]
        return
    }
    def action  = settings?.bulkAction ?: "replace"
    def ids     = (settings?.bulkSelectedDevices ?: []).collect { it as String }
    def devices = (autoDevices ?: []).findAll { ids.contains(it.id as String) }
    if (!devices) {
        state.bulkResult = [tone: "err", text: "Select at least one device first."]
        return
    }
    def done = [], skipped = []
    def ignored = ignoredIdList()
    devices.each { d ->
        def idStr = d.id as String
        try {
            if (action == "replace") {
                logReplacement(d, currentLevel(d), true); done << d.displayName
            } else if (action == "reset") {
                resetDrainHistory(d); done << d.displayName
            } else if (action == "ignore") {
                if (!ignored.contains(idStr)) { ignored << idStr; done << d.displayName }
                else skipped << "${d.displayName} (already ignored)".toString()
            } else if (action == "restore") {
                if (ignored.contains(idStr)) { ignored.remove(idStr); markRestored(d); done << d.displayName }
                else skipped << "${d.displayName} (not ignored)".toString()
            }
        } catch (e) {
            skipped << "${d.displayName} (error)".toString()
            log.warn "Bulk action failed for ${d.displayName}: ${e.message}"
        }
    }
    if (action in ["ignore", "restore"]) app.updateSetting("ignoredDevices", [value: ignored, type: "enum"])
    state.bulkActionLastRun = now()
    app.updateSetting("bulkSelectedDevices", [value: [], type: "enum"])
    def verb = [replace: "Replacement logged", reset: "Drain history reset", ignore: "Ignored", restore: "Restored"][action]
    def text = done ? "${verb} for ${done.size()} device${done.size() == 1 ? '' : 's'}: ${done.collect { bmEsc(it) }.join(', ')}." : "Nothing changed."
    if (skipped) text += "<br>Skipped: ${skipped.collect { bmEsc(it) }.join(', ')}."
    state.bulkResult = [tone: done ? "ok" : "warn", text: text.toString()]
}

// ============================================================
// ===================== DEVICE ACTIONS PAGE =================
// ============================================================
def deviceActionsPage(params) {
    // Hubitat can resend page params on refresh, so only reset when the device actually changes
    if (params?.deviceId && (params.deviceId as String) != (state.daDeviceId as String)) {
        state.daDeviceId = params.deviceId as String
        state.remove("daPending")
    }
    def ignoredIds = ignoredIdList()
    def rank = { d ->
        if (ignoredIds.contains(d.id as String)) return 3
        def c = deviceStatusColor(d)
        return c == "#d93025" ? 0 : c == "#e08a00" ? 1 : 2
    }
    def devList = (autoDevices ?: []).sort { a, b ->
        def ra = rank(a), rb = rank(b)
        ra != rb ? ra <=> rb : a.displayName.trim().toLowerCase() <=> b.displayName.trim().toLowerCase()
    }
    def selId  = state.daDeviceId ?: settings?.ddDeviceId
    def device = selId ? devList.find { (it.id as String) == (selId as String) } : null
    if (!device && devList) { device = devList[0]; state.daDeviceId = device.id as String }
    if (device) syncCliffDefaults([device])
    def msg     = state.remove("daMessage")
    def pending = state.daPending
    if (pending && (pending.deviceId as String) != (device?.id as String)) { state.remove("daPending"); pending = null }

    dynamicPage(name: "deviceActionsPage", title: "Device Actions", install: false) {
        section(sectionClass: "bm-da-index") {
            paragraph rawHtml: true, bmPageCss() + daStylesHtml() +
                "<input id='daSearch' class='bm-search' type='text' placeholder='Search devices' aria-label='Search devices'>"
            devList.each { d ->
                def dot = ignoredIds.contains(d.id as String) ? "#9ca3af" : deviceStatusColor(d)
                def cur = (d.id as String) == (device?.id as String) ? "bm-da-current" : ""
                href name: "daDev_${d.id}", page: "deviceActionsPage", params: [deviceId: d.id as String],
                     title: "<span class='${cur}'><span class='bm-dot' style='background:${dot};'></span>${bmEsc(d.displayName)}</span>",
                     description: "", width: 12, style: "margin:0 8px;"
            }
            paragraph rawHtml: true, daSearchScript()
        }
        section(sectionClass: "app-ui-links bm-da-detail") {
            if (!device) {
                paragraph "No monitored devices. Select devices on the main page, then tap Done."
                return
            }
            def idStr   = device.id as String
            def isIgn   = ignoredIds.contains(idStr)
            def dead    = isBatteryDead(device)
            def lvl     = currentLevel(device)
            def word    = drainWord(device)
            def pills   = bmPill(word in ["Normal", "High"] ? "${word} drain" : word, drainTone(word))
            if (isConfirming(device)) pills += bmPill("New battery detected, will log automatically", "amber")
            if (isStale(device)) pills += bmPill("Stale", "amber")
            if (isHubDisabled(device)) pills += bmPill("Disabled in Hubitat", "violet")
            if (isIgn) pills += bmPill("Ignored", "gray")
            def cliffOn = isCliffEnabled(device)
            def est     = estDays(device)
            def drainTx = dead ? "Dead" : word == "Learning" ? "Learning" : "${fmtDrain(getDrain(device))}%/day${est != null ? ' · ' + timeLeftText(est as Integer) : ''}"
            def name    = bmEsc(device.displayName)

            paragraph rawHtml: true, """
<div class='bm-da-head'><div class='bm-da-title'>${name}</div><div style='white-space:nowrap;'>${pills}</div></div>
<div class='bm-stats'>
  <div class='bm-stat'><div class='bm-stat-label'>Battery</div><div class='bm-stat-num'>${lvl}%</div></div>
  <div class='bm-stat'><div class='bm-stat-label'>Drain and time left</div><div class='bm-stat-num'>${drainTx}</div></div>
  <div class='bm-stat'><div class='bm-stat-label'>Cliff detection</div><div class='bm-stat-num' style='color:${cliffOn ? "var(--hubitat-success-color, #1e7b34)" : "var(--text-color-secondary, #6b7280)"};'>${cliffOn ? "On" : "Off"}</div></div>
</div>
${bmMsgHtml(msg)}
"""
            def bt      = settings["battType_${device.id}"]
            def isOther = bt == "Other"
            input "battType_${device.id}", "enum", title: "Battery type", options: batteryTypeOptions(), required: false,
                  defaultValue: bt ?: "", submitOnChange: true, width: isOther ? 5 : 8
            if (isOther) {
                input "battCustomType_${device.id}", "text", title: "Custom type", description: "e.g. CR17450",
                      required: false, submitOnChange: true, width: 3
            }
            input "battCount_${device.id}", "number", title: "Qty", defaultValue: settings["battCount_${device.id}"] ?: 1,
                  required: false, range: "1..99", submitOnChange: true, width: 4
            def cliffNote = isAutoCliffType(bt) ? "auto-enabled, ${bt} is always Li-ion" :
                            isCliffCandidateType(bt) ? "${bt} is usually Li-ion, confirm before enabling" :
                            "enable only for Li-ion cells"
            input "cliffEnabled_${device.id}", "bool",
                  title: "⚡ Cliff detection <span class='bm-hint'>· ${cliffNote}</span>",
                  defaultValue: (settings["cliffEnabled_${device.id}"] != null) ? settings["cliffEnabled_${device.id}"] : isAutoCliffType(bt),
                  submitOnChange: true

            if (pending) {
                def ask = pending.action == "replace" ? "Log a replacement for <b>${name}</b> at ${lvl}%? Drain history restarts." :
                          pending.action == "reset"   ? "Reset drain history for <b>${name}</b>? No replacement is logged." :
                          isIgn ? "Restore <b>${name}</b>? Drain history resets and a Restored entry is logged." :
                                  "Ignore <b>${name}</b>? It's excluded from reports, notifications, and the portal until restored."
                paragraph rawHtml: true, "<div class='bm-msg bm-msg-warn'>${ask}</div>"
                input "daConfirm", "button", title: "Confirm", width: 3, styleClass: "bm-btn bm-btn-primary"
                input "daCancel",  "button", title: "Cancel",  width: 3, styleClass: "bm-btn"
            } else {
                input "daReplace", "button", title: "<i class='fa-solid fa-battery-full' style='margin-right:6px;'></i>Log replacement",
                      width: 4, styleClass: "bm-btn"
                input "daReset", "button", title: "<i class='fa-solid fa-rotate-left' style='margin-right:6px;'></i>Reset drain history",
                      width: 4, styleClass: "bm-btn"
                input "daIgnore", "button",
                      title: isIgn ? "<i class='fa-solid fa-rotate' style='margin-right:6px;'></i>Restore device" :
                                     "<i class='fa-solid fa-ban' style='margin-right:6px;'></i>Ignore device",
                      width: 4, styleClass: isIgn ? "bm-btn" : "bm-btn bm-btn-danger"
            }

            def hist = (state.replacements ?: []).findAll { r ->
                (r.deviceId as String) == idStr || r.device == device.displayName
            }.sort { a, b -> replacementTime(b) <=> replacementTime(a) }
            def allReps  = state.replacements ?: []
            def histHtml = hist ? "<table class='bm-table'>" + hist.collect { r ->
                "<tr><td>${displayDate(r)}</td><td>${r.level}%</td><td>${lastedCell(r, allReps)}</td><td style='text-align:right;'>${historyTypePill(r.type)}</td></tr>"
            }.join("") + "</table>" : "<div class='bm-hint'>No replacements logged yet.</div>"
            paragraph rawHtml: true, "<div class='bm-h' style='margin-top:6px;'>Replacement history</div>${histHtml}"
        }
    }
}

private void runDeviceAction() {
    def p = state.remove("daPending")
    def device = p ? autoDevices?.find { (it.id as String) == (p.deviceId as String) } : null
    if (!device) return
    def name = bmEsc(device.displayName)
    try {
        if (p.action == "replace") {
            def lvl = currentLevel(device)
            logReplacement(device, lvl, true)
            state.daMessage = [tone: "ok", text: "Replacement logged for <b>${name}</b> at ${lvl}%.".toString()]
        } else if (p.action == "reset") {
            resetDrainHistory(device)
            state.daMessage = [tone: "ok", text: "Drain history reset for <b>${name}</b>. No replacement logged.".toString()]
        } else if (p.action == "ignore") {
            def ids   = ignoredIdList()
            def idStr = device.id as String
            if (ids.contains(idStr)) {
                app.updateSetting("ignoredDevices", [value: ids.findAll { it != idStr }, type: "enum"])
                markRestored(device)
                state.daMessage = [tone: "ok", text: "<b>${name}</b> restored. Drain history reset and a Restored entry logged.".toString()]
            } else {
                app.updateSetting("ignoredDevices", [value: ids + [idStr], type: "enum"])
                state.daMessage = [tone: "warn", text: "<b>${name}</b> is now ignored.".toString()]
            }
        }
    } catch (e) {
        log.warn "Battery Monitor: device action failed for ${device.displayName}: ${e.message}"
        state.daMessage = [tone: "err", text: "That action failed for <b>${name}</b>. Check the logs.".toString()]
    }
}

private String daStylesHtml() {
    """
<style>
  div.panel-body { padding: 0 !important; margin-left: -0.5em; margin-right: -0.5em; }
  .bm-da-index { float: left; width: calc(30% - 8px); box-sizing: border-box; }
  .bm-da-detail { float: right; width: 70%; border-left: 1px solid var(--surface-border, #e0e0e0); padding-left: 8px; box-sizing: border-box; }
  .bm-da-index > .mdl-grid, .bm-da-detail > .mdl-grid { padding: 4px 0 !important; }
  .bm-da-index > .mdl-grid { max-height: 72vh; overflow-y: auto; align-content: flex-start; padding-top: 0 !important; }
  .bm-da-index .mdl-cell { margin-top: 0 !important; margin-bottom: 0 !important; }
  .bm-da-index .mdl-cell:first-child {
    position: sticky; top: 0; z-index: 2; background: var(--surface-card, #fff); padding: 4px 0 6px;
    box-shadow: 0 4px 4px -4px rgba(0, 0, 0, 0.18);
  }
  .bm-da-index button.hrefElem {
    background: transparent; box-shadow: none; border: 0; border-left: 3px solid transparent; border-radius: 0;
    padding: 6px 10px; min-height: 0; font-family: inherit; font-size: 14px; color: var(--text-color, #1f2937); text-align: left;
  }
  .bm-da-index button.hrefElem::before,
  .bm-da-index button.hrefElem > br,
  .bm-da-index button.hrefElem > .state-incomplete-text,
  .bm-da-index button.hrefElem > .state-complete-text { display: none; }
  .bm-da-index button.hrefElem:has(.bm-da-current) { background: var(--hubitat-selection-background, #eaf2fc); border-left-color: var(--hubitat-link-color, #1565c0); font-weight: 600; }
  .bm-da-index button.hrefElem:hover { background: var(--surface-hover, #f3f6fa); }
  .bm-dot { display: inline-block; width: 8px; height: 8px; border-radius: 50%; margin-right: 8px; vertical-align: middle; }
  .bm-search { width: 100%; box-sizing: border-box; padding: 6px 10px; border: 1px solid var(--surface-border, #cfd6de); border-radius: 4px; font-size: 14px; margin: 0 0 6px; }
  .bm-da-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 10px; }
  .bm-da-title { font-size: 17px; font-weight: 600; }
  #formApp:has(.bm-da-index) #fieldsetAppButtons { clear: both; }
  @media (max-width: 1000px) {
    .bm-da-index, .bm-da-detail { float: none; width: 100%; padding: 0; border-left: 0; }
    .bm-da-index > .mdl-grid { max-height: 280px; }
  }
</style>
"""
}

private String daSearchScript() {
    """
<script>
(function(){
  // Keep the selected device in view inside the scrolling list after a reload
  var list = document.querySelector('.bm-da-index > .mdl-grid');
  var cur = document.querySelector('.bm-da-index .bm-da-current');
  var btn = cur ? (cur.closest('button') || cur) : null;
  if (list && btn) {
    var offset = btn.getBoundingClientRect().top - list.getBoundingClientRect().top;
    list.scrollTop += offset - list.clientHeight / 3;
  }
  var box = document.getElementById('daSearch'); if (!box) return;
  box.addEventListener('input', function(){
    var q = box.value.toLowerCase();
    [].forEach.call(document.querySelectorAll('.bm-da-index button.hrefElem'), function(b){
      var cell = b.closest('.mdl-cell') || b;
      cell.style.display = b.textContent.toLowerCase().indexOf(q) >= 0 ? '' : 'none';
    });
  });
})();
</script>
"""
}

// ============================================================
// ===================== HISTORY PAGE ========================
// ============================================================
def historyPage() {
    def hubIp   = location?.hub?.localIP ?: ""
    def msg     = state.remove("histMessage")
    def ignored = ignoredIdList()
    def devList = (autoDevices ?: []).findAll { !ignored.contains(it.id as String) }
                  .sort { a, b -> a.displayName.trim().toLowerCase() <=> b.displayName.trim().toLowerCase() }
    def picked  = settings?.histLogDevice ? devList.find { (it.id as String) == (settings.histLogDevice as String) } : null
    if (state.histPending && state.histPending != (picked?.id as String)) state.remove("histPending")
    dynamicPage(name: "historyPage", title: "Battery Replacement History", install: false) {
        section {
            paragraph rawHtml: true, bmPageCss() + "<div class='bm-h'>Log or reset a battery</div>" +
                "<div class='bm-hint'>Changed a battery and don't see it below? Pick the device to add it.</div>" + bmMsgHtml(msg)
            input "histLogDevice", "enum", title: "", description: "Pick a device",
                  options: devList.collectEntries { d -> [(d.id as String): "${d.displayName} (${currentLevel(d)}%)".toString()] },
                  required: false, submitOnChange: true, width: 6
            if (picked && state.histPending) {
                paragraph rawHtml: true, "<div class='bm-msg bm-msg-warn'>Reset drain history for <b>${bmEsc(picked.displayName)}</b>? It shows Learning until there's enough new data. No replacement is logged.</div>"
                input "histConfirm", "button", title: "Confirm", width: 3, styleClass: "bm-btn bm-btn-primary"
                input "histCancel",  "button", title: "Cancel",  width: 3, styleClass: "bm-btn"
            } else if (picked) {
                input "histLog", "button", title: "<i class='fa-solid fa-battery-full' style='margin-right:6px;'></i>Log replacement",
                      width: 3, styleClass: "bm-btn bm-btn-primary"
                input "histReset", "button", title: "<i class='fa-solid fa-rotate-left' style='margin-right:6px;'></i>Reset drain history",
                      width: 3, styleClass: "bm-btn"
                paragraph rawHtml: true, "<div class='bm-hint'><b>Log replacement:</b> new battery in ${bmEsc(picked.displayName)}, logged today at ${currentLevel(picked)}%.<br>" +
                    "<b>Reset drain history:</b> same battery, start its drain numbers over.</div>"
            }
        }
        section {
            paragraph rawHtml: true, "<div class='bm-h'>History</div>" +
                "<div class='bm-hint'>Tap a device to open its page. Tap the days under <b>Last battery</b> to see older ones, when there are any.</div>"
            def waiting = devList.findAll { isConfirming(it) }
            if (!state.replacements && !waiting) {
                paragraph "No battery replacements have been logged yet."
                return
            }
            def devFor   = { r -> r.deviceId ? autoDevices?.find { (it.id as String) == (r.deviceId as String) } : autoDevices?.find { it.displayName == r.device } }
            def byDevice = (state.replacements ?: []).sort(false) { a, b -> replacementTime(b) <=> replacementTime(a) }
                                  .groupBy { r -> (devFor(r)?.id ?: r.deviceId ?: r.device) as String }
            // Detected but not logged yet: on top, shown as already replaced
            def items = waiting.sort(false) { a, b -> stagedTime(b) <=> stagedTime(a) }.collect { [dev: it, reps: byDevice[it.id as String] ?: [], staged: stagedTime(it)] }
            def onTop = items.collect { it.dev.id as String }
            byDevice.each { key, reps -> if (!onTop.contains(key)) items << [dev: devFor(reps[0]), reps: reps, staged: 0L] }
            def rowsHtml = items.collect { Map item ->
                def dev  = item.dev
                def r    = item.staged ? [time: item.staged] : item.reps[0]
                def name = bmEsc(dev ? dev.displayName : r.device)
                def nameHtml = dev ? hubLink("/device/edit/${dev.id}", name) : "<span class='bm-muted'>${name} <em>(device removed)</em></span>"
                def info = dev ? getCatalogBatteryInfo(dev) : null
                "<tr${dev ? '' : " style='opacity:0.6;'"}><td>${nameHtml}${info ? bmPill(bmEsc(info), 'gray') : ''}${item.staged ? confirmTag() : ''}</td>" +
                    "<td>${dev ? "${currentLevel(dev)}%" : ""}</td><td>${displayDate(r)}</td><td>${dev ? daysText(daysInUse(r)) : ""}</td>" +
                    "<td>${pastBatteriesHtml(item.reps, item.staged as Long, dev)}</td><td style='text-align:right;'>${historyTypePill(item.staged ? "auto" : r.type)}</td></tr>"
            }.join("")
            paragraph rawHtml: true, "<div style='overflow-x:auto;'><table class='bm-table'>" +
                "<thead><tr><th>Device</th><th>Level now</th><th>Replaced</th><th>In use</th><th>Last battery</th><th style='text-align:right;'>Type</th></tr></thead>" +
                "<tbody>${rowsHtml}</tbody></table></div>" +
                hubLinkScript()
        }
        section {
            href(name: "histToActions", page: "deviceActionsPage",
                 title: "<i class='fa-solid fa-sliders' style='margin-right:6px;'></i>Device actions", description: "Battery type, ignore, and more", width: 6)
            href(name: "toDeleteHistory", page: "deleteHistoryPage",
                 title: "<i class='fa-regular fa-trash-can' style='margin-right:6px;'></i>Delete a history entry", description: "Undo a wrong entry", width: 6)
        }
    }
}

private void runHistoryAction(String action) {
    def device = settings?.histLogDevice ? autoDevices?.find { (it.id as String) == (settings.histLogDevice as String) } : null
    app.removeSetting("histLogDevice")
    state.remove("histPending")
    if (!device) return
    def name = bmEsc(device.displayName)
    try {
        if (action == "reset") {
            resetDrainHistory(device)
            state.histMessage = [tone: "ok", text: "Drain history reset for <b>${name}</b>. No replacement logged.".toString()]
            return
        }
        def lvl = currentLevel(device)
        logReplacement(device, lvl, true)
        state.histMessage = [tone: "ok", text: "Replacement logged for <b>${name}</b> at ${lvl}%.".toString()]
    } catch (e) {
        log.warn "Battery Monitor: history page action failed for ${device.displayName}: ${e.message}"
        state.histMessage = [tone: "err", text: "That action failed for <b>${name}</b>. Check the logs.".toString()]
    }
}

// ============================================================
// ===================== DELETE HISTORY PAGE =================
// ============================================================
def deleteHistoryPage() {
    app.removeSetting("deleteEntrySelection")
    app.updateSetting("confirmEntryDelete", [value: false, type: "bool"])

    dynamicPage(name: "deleteHistoryPage", title: "Delete a History Entry", install: false) {
        if (!state.replacements || state.replacements.size() == 0) {
            section() { paragraph "No replacement history to delete." }
        } else {
            def options = [:]
            state.replacements.sort { a, b -> replacementTime(b) <=> replacementTime(a) }.take(100).eachWithIndex { r, i ->
                options["${i}"] = "🗑️ ${r.device} — ${displayDate(r)}${canRestore(r) ? ' (restores previous battery data)' : ''}"
            }
            section("<b>Select Entry to Delete</b>") {
                paragraph "Deleting a device's newest entry also restores the data from its previous battery, " +
                          "so a false detection can be undone. Older entries only remove the history line."
                input "deleteEntrySelection", "enum",
                      title: "Choose entry",
                      options: options,
                      multiple: false,
                      required: false
            }
            section("<b>Confirm Deletion</b>") {
                input "confirmEntryDelete", "bool",
                      title: "Confirm deletion",
                      defaultValue: false
            }
            section() {
                href(name: "toDeleteHistoryConfirm", page: "deleteHistoryConfirmPage", title: "Submit")
            }
        }
    }
}

// ============================================================
// ============= DELETE HISTORY CONFIRM PAGE =================
// ============================================================
def deleteHistoryConfirmPage() {
    dynamicPage(name: "deleteHistoryConfirmPage", title: "Delete Entry", install: false) {
        section("<b>Result</b>") {
            if (!confirmEntryDelete) {
                paragraph "⚠️ Deletion cancelled — confirm checkbox was not checked."
            } else if (deleteEntrySelection == null) {
                paragraph "⚠️ No entry selected."
            } else {
                def sorted = state.replacements.sort { a, b -> replacementTime(b) <=> replacementTime(a) }.take(100)
                def idx    = deleteEntrySelection.toInteger()
                if (idx >= 0 && idx < sorted.size()) {
                    def entry    = sorted[idx]
                    def restored = canRestore(entry) && restoreCycle(entry.deviceId as String)
                    def key      = entryKey(entry)
                    boolean gone = false
                    state.replacements = state.replacements.findAll { r ->
                        if (!gone && entryKey(r) == key) { gone = true; return false }
                        return true
                    }
                    app.updateSetting("confirmEntryDelete", [value: false, type: "bool"])
                    paragraph "✅ Deleted entry for ${entry.device} on ${displayDate(entry)}." + (restored ? " Previous battery data restored." : "")
                } else {
                    paragraph "⚠️ Entry not found — it may have already been deleted."
                }
            }
        }
    }
}

// ============================================================
// ===================== SEND NOW ============================
// ============================================================
/** Sends the summary immediately, bypassing snooze. Result shown on the Notifications page. */
private void sendNotificationNow() {
    if (!(autoDevices?.size())) {
        state.sendMsg = [tone: "err", text: "No monitored devices are selected yet."]
        return
    }
    def hasTargets = (settings?.notifyDevices?.size() ?: 0) > 0 || (settings?.pushoverDevices?.size() ?: 0) > 0 ||
                     settings?.enablePush == true
    if (!hasTargets) {
        state.sendMsg = [tone: "err", text: "Add at least one notification device first."]
        return
    }
    def savedSnooze = state.notifSnoozedUntil
    def sent = false
    try {
        state.notifSnoozedUntil = 0
        sent = scheduledSummary() == true
    } catch (e) {
        log.warn "Battery Monitor: send now failed: ${e.message}"
        state.sendMsg = [tone: "err", text: "Sending failed. Check the logs."]
        return
    } finally {
        state.notifSnoozedUntil = savedSnooze
    }
    if (!sent) {
        state.sendMsg = [tone: "warn", text: "Nothing sent. There's nothing to report and <b>Skip when nothing to report</b> is on."]
        return
    }
    def sentTo = []
    if (settings?.notifyDevices)   sentTo.addAll(settings.notifyDevices.collect { bmEsc(it.displayName) })
    if (settings?.pushoverDevices) sentTo.addAll(settings.pushoverDevices.collect { "${bmEsc(it.displayName)} (Pushover)".toString() })
    state.sendMsg = [tone: "ok", text: (sentTo ? "Sent to ${sentTo.join(', ')}." : "Sent via hub push.").toString()]
}

// ============================================================
// ===================== UI: STATUS BANNER ===================
// ============================================================

private String bmStatusBannerHtml() {
    def devs = (autoDevices ?: []).findAll { !isIgnored(it) }
    if (!devs) return statusBannerHtml(false, "Setup required", "Choose <b>Monitored devices</b> below, then tap <b>Done</b>")

    int low = 0, dead = 0, stale = 0, drain = 0, dis = 0, disIssue = 0
    devs.each { d ->
        try {
            if (isHubDisabled(d)) {
                dis++
                if (!monitorDisabled()) return
                if (isDisabledIssue(d)) disIssue++
            }
            if (isBatteryDead(d)) { dead++; return }
            def lvl = d.currentValue("battery")
            if (lvl != null && lvl.toInteger() <= 25) low++
            if (isStale(d)) stale++
            if (isHighDrain(d)) drain++
        } catch (e) { }
    }
    def part  = { String tone, String text -> "<span class='bm-c-${tone}' style='font-weight:600;white-space:nowrap;'>${text}</span>" }
    def parts = [part("blue", "${countText(devs.size(), 'device')} monitored")]
    if (low)   parts << part("red", "${low} low")
    if (dead)  parts << part("red", "${dead} dead")
    if (drain) parts << part("amber", "${drain} high drain")
    if (stale) parts << part("amber", "${stale} stale")
    if (dis)   parts << part("violet", "${dis} disabled in Hubitat${monitorDisabled() ? '' : ', not monitored'}")
    boolean ok = !(low || dead || drain || stale || disIssue)
    String hint = !dis ? "" : monitorDisabled() ?
        "Don't want the disabled ones monitored? Turn off <b>Monitor disabled devices</b> in Settings, General." :
        "To monitor them again, turn on <b>Monitor disabled devices</b> in Settings, General."
    return statusBannerHtml(ok, ok ? "No issues found" : "Attention needed", parts.join(" &middot; "), hint)
}

private String statusBannerHtml(boolean ok, String title, String summary, String hint = "") {
    String tone = ok ? "p-message p-message-success app-message" : "p-message p-message-warn app-message"
    String icon = ok ? "pi pi-check-circle hub-text-success" : "fa-solid fa-exclamation-triangle hub-text-warning"
    """
<style>
  ${tileSecondaryTextCss()}
  ${tipsCardCss()}
  .app-heading { font-size: 16px; }
  .p-message.app-message { padding: 0.75rem !important; margin: 0; border: 0 !important; }
  .app-message .text-color-secondary, .app-message .hub-text-link, .app-message .hub-text-warning,
  .app-message .hub-text-success, .app-message .hub-text-danger { color: inherit !important; }
  .app-main-support button.hrefElem[name^='_action_href_tips'] { height: 61.5px; padding-bottom: 13.5px; box-sizing: border-box; }
  ${bmCardsCss()}
  ${bmToneCss()}
  #formApp .form > div:has(> h3:empty):has(+ .app-main-overview) { display: none; }
  #formApp .form > .app-main-overview { margin-bottom: 0.429rem !important; }
  .app-main-overview > .mdl-grid { padding-top: 0.286rem !important; padding-bottom: 0.286rem !important; }
  .app-main-overview .mdl-cell { margin-top: 0.286rem !important; margin-bottom: 0.286rem !important; min-width: 0; }
  .app-main-summary { overflow-wrap: anywhere; }
  @media (max-width: 37.5rem) {
    .app-main-summary { flex-direction: column; align-items: flex-start !important; }
  }
</style>
<div class='app-main-summary bm-banner flex align-items-center justify-content-between gap-3 ${tone} border-round p-3'>
  <div class='flex align-items-center gap-3 min-w-0'>
    <div class='flex-shrink-0'><i class='${icon} text-xl' aria-hidden='true'></i></div>
    <div class='min-w-0'>
      <div class='app-heading font-semibold'>${title}</div>
      <div class='text-color-secondary mt-1' style='font-size:14px;'>${summary}</div>
      ${hint ? "<div class='text-color-secondary mt-1' style='font-size:13px;'>${hint}</div>" : ""}
    </div>
  </div>
  <a href='/logs?tab=past&amp;appId=${app.id}' target='_blank' class='hub-text-link font-semibold white-space-nowrap no-underline'>
    View logs <i class='fa-regular fa-external-link'></i>
  </a>
</div>
"""
}

private String countText(int count, String singular) {
    "${count} ${singular}${count == 1 ? '' : 's'}"
}

// ============================================================
// ===================== UI: HELP & SUPPORT ==================
// ============================================================

/** href must stay named "tips" for tipsCardCss() to style it. */
private void helpAndSupportSection() {
    section(title: "<b>Help & Support</b>", sectionClass: "app-ui-links app-main-support") {
        href name: "tips", title: "<i class='pi pi-info-circle' aria-hidden='true'></i>Tips & Troubleshooting",
            page: "tipsPage", description: "Colors, drain, detection, and known quirks", width: 6, style: "margin:8px;"
        paragraph rawHtml: true, supportLinkHtml(COMMUNITY_URL, "pi pi-comments",
            "Hubitat Community Thread", "Questions, feedback, and release notes"), width: 6
        paragraph rawHtml: true, supportLinkHtml(DHM_URL, "fa-solid fa-heart-pulse",
            "Device Health Monitor", "Companion app for device check-ins and offline alerts"), width: 6
        paragraph rawHtml: true, supportLinkHtml(COFFEE_URL, "fa-solid fa-mug-hot",
            "Buy Me a Coffee", "Support development"), width: 6
    }
}

private void versionFooterSection() {
    section {
        paragraph "<div class='text-center text-color-secondary text-xs mt-2'>Battery Monitor v${APP_VERSION}</div>"
    }
}

private String supportLinkHtml(String url, String iconClass, String title, String subtitle) {
    """
<a href='${url}' target='_blank' rel='noopener noreferrer'
   class='flex align-items-center gap-3 border-1 surface-border border-round px-3 py-2 text-color no-underline'>
  <i class='${iconClass} hub-text-link text-xl flex-shrink-0'></i>
  <span class='min-w-0'>
    <span class='block hub-text-link font-semibold'>${title}</span>
    <span class='block text-color-secondary mt-1' style='font-size:14px;'>${subtitle}</span>
  </span>
</a>
"""
}

// ============================================================
// ===================== UI: TIPS PAGE =======================
// ============================================================

def tipsPage(params = null) {
    def topics = tipsTopics()
    def topic = topics.find { it.id == params?.topic } ?: topics.find { it.id == DEFAULT_TIP_TOPIC } ?: topics[0]
    int i = topics.indexOf(topic)
    def next = i + 1 < topics.size() ? topics[i + 1] : null
    dynamicPage(name: "tipsPage", title: "Tips & Troubleshooting", install: false) {
        section(sectionClass: "app-tips-index") {
            paragraph rawHtml: true, tipsStylesHtml()
            topics.groupBy { it.group }.each { group, entries ->
                paragraph rawHtml: true, "<div class='app-heading font-semibold mt-2'>${group}</div>"
                entries.each { entry ->
                    String selected = entry.id == topic.id ? "app-topic-current" : ""
                    href name: "tip_${entry.id}",
                        title: "<span class='${selected}'><i class='pi ${entry.icon} mr-3' aria-hidden='true'></i>${entry.label}</span>",
                        description: "", page: "tipsPage", params: [topic: entry.id], width: 12, style: "margin:0 8px;"
                }
            }
        }
        section(sectionClass: "app-ui-links app-tips-article") {
            paragraph rawHtml: true, tipsArticleHtml(topic)
            if (topic.append) {
                def extra = topics.find { it.id == topic.append }
                if (extra) paragraph rawHtml: true, tipsArticleHtml(extra)
            }
            if (next) {
                href name: "nextTip", title: "<span class='hub-text-link'>${next.label}</span>",
                    description: "Next topic", page: "tipsPage", params: [topic: next.id], width: 12, style: "margin:8px;"
            }
        }
    }
}

/**
 * intro: one line. rows: [left cell, heading, text]. note: [tone, text], the one takeaway.
 * more: fine print, folded. bar() gives a row a color where there is no label to show.
 */
private List tipsTopics() {
    def bar  = { String tone -> "<span class='bm-tip-bar bm-b-${tone}'></span>" }
    def lbl  = { String t -> "<span class='bm-tip-lbl'>${t}</span>" }
    def num  = { n -> "<span class='bm-tip-num'>${n}</span>" }
    def note = { String t -> "<span class='bm-note bm-muted'>${t}</span>" }
    [
        // ---------- Getting started ----------
        [id: "best", label: "Tips for best results", title: "Tips for best results", group: "Getting started", icon: "pi-star",
            intro: "A few habits that make the app more useful.",
            rows: [
                [lbl("Be patient"), "Give new devices a week", "Drain shows ${bmPill('Learning', 'gray')} until there are enough readings."],
                [lbl("Battery types"), "Set the type for each device", "Notifications and the To replace list can then tell you what to buy."],
                [lbl("Not listed?"), "Log it yourself", "Open Replacement history, pick the device, and tap Log replacement."],
                [lbl("Spare devices"), "Ignore the ones in a drawer", "They stay in Hubitat but leave your reports."],
                [lbl("Going away?"), "Snooze notifications", "Scanning keeps going. Only the messages pause."]
            ]],
        [id: "pending", label: "Learning a new battery", title: "Learning a new battery", group: "Getting started", icon: "pi-hourglass",
            rows: [
                [bmPill("Learning", "gray"), "New device, about a week", "The app is working out how fast the battery drains."],
                [note("⏳ 3/5 samples · 3/5 days"), "How far along it is", "It needs 5 readings over 5 days. Locks, smoke, and CO detectors need 7 readings."],
                [bmPill("Normal", "green") + "<br>" + note("From last battery"), "You replaced the battery", "It borrows the old battery's drain for about a week. Then it uses its own and the note goes away."]
            ],
            note: ["ok", "Nothing to do. These clear on their own."],
            more: "Devices that rarely report finish after 14 days with 2 or more readings. A replacement can only borrow the old drain if the old battery was tracked for at least a week."],

        // ---------- Reading the report ----------
        [id: "levels", label: "Battery levels", title: "Battery level colors", group: "Reading the report", icon: "pi-bolt",
            intro: "The number is the level the device last reported. The color tells you how soon it needs you.",
            rows: [
                [bar("green") + "<span class='bm-c-green'><b>85%</b></span>", "Over 70%", "Nothing to do."],
                [bar("amber") + "<span class='bm-c-amber'><b>50%</b></span>", "26 to 70%", "Getting lower."],
                [bar("red") + "<span class='bm-c-red'><b>18%</b></span>", "25% or less", "Replace it soon. These count as ${bmPill('Low', 'red')}"],
                [bmPill("Dead", "red"), "0%, three readings in a row", "Replace it now."]
            ]],
        [id: "drain", label: "Drain: Normal or High", title: "Drain: Normal or High", group: "Reading the report", icon: "pi-chart-line",
            intro: "Drain is how fast a battery is going down. A battery can be at 80% and still show High.",
            rows: [
                [bmPill("Normal", "green"), "All good", "Nothing to do."],
                [bmPill("High", "amber"), "Take a look", "It's draining faster than it should, about 1.5% a day or more."],
                [bmPill("Learning", "gray"), "Too soon to tell", "Give it about a week."],
                ["<span class='bm-note bm-c-amber'>⚠ Draining faster lately</span>", "It was fine, then something changed", "Often the first sign of a failing battery."],
                [lbl("Time left"), "An estimate", "The level divided by the drain, up to 365 days."]
            ],
            note: ["info", "Smoke and CO detectors often show <b>&lt;0.01%/day</b>. That's normal."],
            more: "<b>When High starts:</b> about 1.5% a day for most devices, 2% for locks, and 1.6% for motion, contact, smoke, and CO sensors, which use more by nature.<br><br>" +
                "<b>How it's measured:</b> the average since the battery was replaced or its level last stepped down, so one big step (some devices report in 10% chunks) doesn't read as fast drain. " +
                "If the level keeps dropping over several days, the faster recent pace takes over.<br><br>" +
                "<b>Li-ion cells:</b> drain is a long-term average and won't catch a sudden crash. See Li-ion cliff alerts."],
        [id: "stale", label: "Last seen and stale", title: "Last seen and stale", group: "Reading the report", icon: "pi-clock",
            rows: [
                [lbl("Last seen"), "The last time you heard from it", "Any activity counts, not just battery reports."],
                [bmPill("Stale", "amber"), "It's been quiet too long", "No activity for 24 hours. Change that under Settings, General."],
                [lbl("Force scan"), "Reads every level right now", "It can't wake up a sleeping device."]
            ],
            note: ["info", "Stale doesn't mean the battery is dead. Some sensors only report when something happens."]],

        [id: "disabled", label: "Disabled devices", title: "Devices disabled in Hubitat", group: "Reading the report", icon: "pi-ban",
            intro: "For a device you've turned off with Hubitat's own <b>Disable</b> control, like holiday lights or something waiting on a repair.",
            rows: [
                [bmPill("Disabled in Hubitat", "violet"), "You turned it off, it isn't stale", "The battery level is the last one it reported."],
                [bmPill("Low", "red"), "It can still show Low or Dead", "That battery may need changing before you use it again."],
                [lbl("Monitor disabled devices"), "Turn it off to leave them alone", "It's in Settings, General. They stay in the list, but aren't counted as issues or put in messages."],
                [lbl("Enable it again"), "It picks up where it left off", "The time it was disabled doesn't count toward its drain."]
            ],
            note: ["info", "The setting is on to start with, so a disabled device can still show under Needs attention."],
            more: "<b>Changed the battery while it was disabled?</b> It's picked up like any other change, once you enable the device and it reports the higher level.<br><br>" +
                "<b>Disabled or ignored?</b> Disabling is done in Hubitat and stops the device from working. Ignoring is only in this app. The device keeps working, but it's left out of the report."],

        // ---------- Replacements ----------
        [id: "detection", label: "Replacement detection", title: "Automatic replacement detection", group: "Replacements", icon: "pi-sync",
            intro: "Batteries only go down on their own. When a level jumps up, the app knows you put in a new one.",
            rows: [
                [bmPill("New battery detected", "amber"), "The app saw it", "It's making sure the reading is real. It's already at the top of Replacement history."],
                [bmPill("Auto", "green"), "Logged by the app", "After the next battery report, or the first scan after 12 hours."],
                [bmPill("Manual", "blue"), "Logged by you", "This cancels the automatic entry, so it's never logged twice."]
            ],
            note: ["ok", "Nothing to do. It logs on its own."],
            more: "<b>What it looks for</b><br>&bull; The level jumps by at least 30%. Change that under Settings, Auto-detection. 25 to 30% works well, and going lower can log a battery you didn't change.<br>" +
                "&bull; A newer battery report confirms it within 48 hours, or the level holds for 12 hours. A forced scan of the same reading doesn't count.<br>" +
                "&bull; The device has been watched for 3 days and has 3 or more readings, unless the old battery was at 5% or below.<br>" +
                "&bull; It's been 12 hours since the last one."],
        [id: "manage", label: "Logging and managing", title: "Logging and managing batteries", group: "Replacements", icon: "pi-cog",
            intro: "Most of what you need is on the <b>Replacement history</b> page.",
            rows: [
                [lbl("Log replacement"), "You put in a new battery", "Pick the device at the top of the page."],
                [lbl("Reset drain history"), "Same battery, start over", "Use it when the drain numbers look wrong."],
                [lbl("Last battery"), "How long the old one lasted", "Tap the days to see older ones, when there are any."],
                [lbl("Delete an entry"), "Undo a mistake", "Deleting a device's newest entry brings back the old battery's data."],
                [bmPill("Ignored", "gray"), "Leave a device out", "No reports, notifications, or portal. Set it in Device management."]
            ],
            more: "<b>First change:</b> the first time you change a device's battery, the days count from when the app started watching that device, so the old battery may have been in longer.<br><br>" +
                "<b>Restored devices:</b> restoring an ignored device resets its drain history and adds a Restored entry.<br><br>" +
                "<b>Bulk actions:</b> these work on several devices at once, with a 60-second pause between runs."],

        // ---------- Notifications ----------
        [id: "snooze", label: "Notification snooze", title: "Notification snooze", group: "Notifications", icon: "pi-bell-slash",
            intro: "Going away? Pause the messages for as many days as you like.",
            rows: [
                [lbl("Where"), "Bottom of the Notifications page", "Pick the days and tap Snooze."],
                [lbl("While snoozed"), "Scanning keeps going", "Only the messages pause. It ends on its own."],
                [lbl("Send now"), "Still works", "It sends a report even while snoozed."]
            ],
            note: ["warn", "Li-ion cliff alerts still come through. Change that under Settings, Auto-detection."]],
        [id: "cliff", label: "Li-ion cliff alerts", title: "Li-ion cliff-drop alerts", group: "Notifications", icon: "pi-bolt",
            intro: "Rechargeable Li-ion cells look full for most of their life, then can go from healthy to nearly dead in hours. This sends an urgent alert when that happens.",
            rows: [
                [lbl("Step"), "One big drop", "40% or more between two readings."],
                [lbl("Slide"), "A fast run of smaller drops", "50% or more below its highest reading in 12 hours, like 100, 69, 66, 46, 25."],
                [bmPill("On", "green"), "LIR2016, LIR2032, LIR2430, LIR2450", "Always Li-ion, so it's on by itself."],
                [bmPill("Off", "gray"), "18650, RCR123A, RCR2, and the rest", "Turn it on yourself if you know the cell is Li-ion."]
            ],
            note: ["warn", "<b>Set the battery type first.</b> It decides whether cliff alerts start on or off."],
            more: "<b>Where to change it:</b> turn it on per device in Battery types or Device actions. Changing a device's type resets the switch. Step, Slide, and the time window are for the whole app, under Settings, Auto-detection.<br><br>" +
                "<b>One alert per cliff:</b> the device stays quiet while it keeps falling. It's ready again after the level holds 90% or more for 12 hours, or after 7 days.<br><br>" +
                "<b>Bounces:</b> a failing cell often jumps back up for a while, like 69% to 98%. Slide measures from the highest reading, so a bounce doesn't fool it.<br><br>" +
                "<b>Missed one?</b> Lower Step to 30%, lower Slide, or widen the window. <b>False alerts?</b> Raise them. A healthy cell only loses a few percent a week.<br><br>" +
                "<b>Why some start off:</b> 18650, RCR123A, and RCR2 are sizes, and other chemistries come in the same sizes."],
        [id: "thresholds", label: "Level thresholds", title: "Why the level colors are fixed", group: "Notifications", icon: "pi-sliders-h",
            intro: "The color cutoffs can't be changed. The whole app uses them, so changing one spot would make the rest disagree.",
            rows: [
                [bar("red") + "<b>25% or less</b>", "Low", "Drives the red color, the Low count, notifications, and the web portal."],
                [bar("amber") + "<b>26 to 70%</b>", "Getting lower", "Drives the orange color, notifications, and the web portal."]
            ],
            note: ["info", "Does a device always read low? It's usually the device, its driver, or the battery type. See <b>Readings look wrong</b>."]],

        // ---------- Web portal ----------
        [id: "portal", label: "Web portal", title: "Battery web portal", group: "Web portal", icon: "pi-globe",
            intro: "Your Summary page on any phone, tablet, or computer. It refreshes every 2 minutes.",
            rows: [
                [num(1), "Open Apps Code", "Find Battery Monitor 2.0 in the list."],
                [num(2), "Turn on OAuth", "Tap OAuth at the top right, then Enable OAuth in App, then Update."],
                [num(3), "Go back to the app and tap Done", "Your links show up under Settings, Web portal."]
            ],
            note: ["info", "Add a Link tile to a Hubitat dashboard and paste in a link for one-tap access."]],

        // ---------- Troubleshooting ----------
        [id: "readings", label: "Readings look wrong", title: "When battery readings look wrong", group: "Troubleshooting", icon: "pi-exclamation-triangle",
            intro: "The app shows what each device reports. Check these first.",
            rows: [
                [lbl("The driver"), "Some guess", "They report rarely, round a lot, or estimate from voltage."],
                [lbl("The battery"), "Rechargeables read differently", "They run at a different voltage, so some devices misread them."],
                [lbl("The device"), "How often does it report?", "Look at the battery events on its device page."]
            ],
            note: ["warn", "Did a rechargeable suddenly drop after weeks near full? That's often the battery itself. Turn on cliff alerts for it."]],
        [id: "logging", label: "Scan logging", title: "Scan messages in the logs", group: "Troubleshooting", icon: "pi-file",
            intro: "Both switches are at the bottom of the main page.",
            rows: [
                [lbl("Info logging"), "Shows each scan start and finish", "On by default. Turn it off for quieter logs."],
                [lbl("Debug logging"), "Step-by-step detail", "Turns itself off after 30 minutes."]
            ],
            note: ["info", "Warnings and errors always show, even with both off."]]
    ]
}

private String tipsArticleHtml(Map topic) {
    String rows = (topic.rows ?: []).collect { row ->
        "<div class='bm-tip-row'><div class='bm-tip-left'>${row[0]}</div><div><div class='font-semibold'>${row[1]}</div><div class='bm-muted'>${row[2]}</div></div></div>"
    }.join("")
    def icons = [ok: "pi-check-circle", info: "pi-info-circle", warn: "pi-exclamation-triangle"]
    def tones = [ok: "green", info: "blue", warn: "amber"]
    String box = topic.note ? "<div class='bm-tip-box bm-t-${tones[topic.note[0]]}'><i class='pi ${icons[topic.note[0]]}' aria-hidden='true'></i><div>${topic.note[1]}</div></div>" : ""
    String more = topic.more ? "<details class='bm-tip-more'><summary>More detail</summary><div>${topic.more}</div></details>" : ""
    """
<article class='app-tip-card'>
  <div class='app-tip-card-header flex align-items-center gap-3'>
    <i class='pi ${topic.icon} hub-text-link text-xl' aria-hidden='true'></i>
    <h4 class='app-heading font-semibold m-0'>${topic.title}</h4>
  </div>
  <div class='app-tip-copy'>${topic.intro ? "<p>${topic.intro}</p>" : ""}${rows}${box}${more}</div>
</article>
"""
}

private String tipsStylesHtml() {
    """
<style>
  ${appPageSpacingCss()}
  .app-tips-index { float: left; width: calc(27% - 8px); box-sizing: border-box; }
  .app-tips-article { float: right; width: 73%; border-left: 1px solid var(--surface-border, #e0e0e0); padding-left: 8px; box-sizing: border-box; }
  .app-tips-index > .mdl-grid, .app-tips-article > .mdl-grid { padding: 4px 0 !important; }
  .app-tips-index .mdl-cell:has(> style) { display: none; }
  .app-tips-index button.hrefElem {
    background: transparent; box-shadow: none; border: 0; border-left: 3px solid transparent;
    border-radius: 0; padding: 9px 10px; font-family: inherit; font-size: 16px; color: var(--hubitat-link-color, #1565c0);
  }
  .app-tips-index button.hrefElem::before { display: none; }
  .app-tips-index button.hrefElem:has(.app-topic-current) { background: var(--hubitat-selection-background, #eaf2fc); border-left-color: var(--hubitat-link-color, #1565c0); font-weight: 600; }
  .app-tips-index button.hrefElem:hover { background: var(--surface-hover, #f3f6fa); }
  .app-tips-index button.hrefElem:focus-visible { outline: 2px solid var(--hubitat-link-color, #1565c0); outline-offset: 2px; }
  .app-tip-card { border: 1px solid var(--surface-border, #dfe3e8); border-radius: 4px; overflow: hidden; margin-bottom: 12px; }
  .app-tip-card-header { padding: 16px; background: var(--surface-ground, #f5f7fa); border-bottom: 1px solid var(--surface-border, #e4e7ec); }
  .app-tip-copy { padding: 16px; line-height: 1.55; overflow-wrap: anywhere; }
  .app-tip-copy p { margin: 0 0 16px; }
  .app-tip-copy p:last-child { margin-bottom: 0; }
  ${bmToneCss()}
  .bm-pill { display: inline-block; font-size: 12px; font-weight: 600; padding: 2px 10px; border-radius: 999px; white-space: nowrap; }
  .bm-muted { color: var(--text-color-secondary, #6b7280); }
  .bm-note { font-size: 13px; }
  .bm-tip-row { display: grid; grid-template-columns: 180px minmax(0, 1fr); gap: 16px; align-items: center; padding: 12px 0; border-top: 1px solid var(--surface-border, #e4e7ec); }
  .app-tip-copy > .bm-tip-row:first-child { border-top: 0; padding-top: 0; }
  .bm-tip-lbl { font-weight: 600; color: var(--hubitat-link-color, #1565c0); }
  .bm-tip-num { display: inline-block; width: 28px; height: 28px; line-height: 28px; border-radius: 50%; text-align: center; font-weight: 600; background: rgba(26,115,232,.14); color: var(--hubitat-link-color, #1565c0); }
  .bm-tip-bar { display: inline-block; width: 34px; height: 8px; border-radius: 4px; margin-right: 8px; vertical-align: middle; }
  .bm-b-green { background: #22a045; } .bm-b-amber { background: #e08a00; } .bm-b-red { background: #d93025; }
  .bm-tip-box { display: flex; gap: 10px; align-items: center; border-radius: 6px; padding: 10px 14px; margin-top: 12px; }
  .bm-tip-more { margin-top: 14px; }
  .bm-tip-more summary { cursor: pointer; font-weight: 600; color: var(--hubitat-link-color, #1565c0); }
  .bm-tip-more > div { padding-top: 10px; color: var(--text-color-secondary, #6b7280); }
  @media (max-width: 600px) { .bm-tip-row { grid-template-columns: minmax(0, 1fr); gap: 4px; } }
  .app-tips-article button.hrefElem { background: var(--surface-card, #fff); box-shadow: none; border: 1px solid var(--surface-border, #dfe3e8); border-radius: 4px; font-family: inherit; }
  .app-tips-article button.hrefElem::before { color: var(--hubitat-link-color, #1565c0); }
  #formApp:has(.app-tips-index) #fieldsetAppButtons { clear: both; }
  @media (max-width: 1000px) {
    .app-tips-index, .app-tips-article { float: none; width: 100%; padding: 0; border-left: 0; }
    .app-tips-index > .mdl-grid { max-height: 260px; overflow-y: auto; border-bottom: 1px solid var(--surface-border, #e0e0e0); }
  }
</style>
"""
}

// ============================================================
// ===================== UI: SHARED STYLES ===================
// ============================================================

private String appPageSpacingCss() {
    """
  ${tileSecondaryTextCss()}
  .app-heading { font-size: 16px; }
  .p-message.app-message { padding: 0.75rem !important; margin: 0; border: 0 !important; }
  .app-message .text-color-secondary, .app-message .hub-text-link, .app-message .hub-text-warning,
  .app-message .hub-text-success, .app-message .hub-text-danger { color: inherit !important; }
  div.panel-body { padding: 0 !important; margin-left: -0.5em; margin-right: -0.5em; }
  fieldset#fieldsetAppButtons { margin-left: 0.5em; margin-right: 0.5em; }
"""
}

// Light fallback for firmware without the hub's semantic app classes (pre-2.5.3); scoped to this app's form
// and logging dialog. Capable firmware marks data-hubitat-app-ui-semantics="1" and these rules step aside.
private String legacyLightThemeCss() {
    """
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .hub-text-link { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .hub-text-success { color: var(--hubitat-success-color, #356700) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .hub-text-warning { color: var(--hubitat-warning-color, #8a5a00) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .hub-text-danger { color: var(--hubitat-validation-color, #b71c1c) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-links .hrefElem { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-links .hrefElem > .state-incomplete-text,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-links .hrefElem > .state-complete-text { color: var(--text-color-secondary, #616161); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button { background: var(--hubitat-control-background, rgba(158,158,158,.2)); color: var(--hubitat-control-text, #363636); border: 1px solid transparent; border-radius: 4px; box-shadow: 0 2px 2px rgba(0,0,0,.14); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button:enabled:hover { background: var(--hubitat-control-hover-background, #cacfdc); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button-primary,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button-primary:enabled:hover { background: var(--hubitat-brand-background, #81bc00); color: var(--hubitat-on-brand, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button-secondary { background: var(--surface-card, #fff); color: var(--hubitat-link-color, #1565c0); border-color: var(--hubitat-control-border, #b0bec5); box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button-danger,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button-danger:enabled:hover { background: var(--hubitat-danger-background, #d32f2f); color: var(--hubitat-on-danger, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button:enabled:active { box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button:disabled { background: var(--hubitat-control-background, #eee); color: var(--text-color-secondary, #616161); opacity: .6; cursor: not-allowed; box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-navigation .hrefElem { background: transparent; color: var(--hubitat-link-color, #1565c0) !important; border: 0; border-left: 3px solid transparent; border-radius: 0; box-shadow: none; padding: 12px; font-family: inherit; font-size: 16px; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-navigation .hrefElem::before { display: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-navigation .hrefElem:not(:disabled):not(:has(.app-ui-navigation-selected)):hover { background: var(--surface-hover, #f3f6fa); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-navigation .hrefElem:has(.app-ui-navigation-selected) { background: var(--hubitat-selection-background, #eaf2fc); border-left-color: var(--hubitat-link-color, #1565c0); font-weight: 600; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-navigation .hrefElem:disabled { opacity: .6; cursor: not-allowed; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) button.mdl-button.app-ui-button:focus-visible,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .bm-dialog) .app-ui-navigation .hrefElem:focus-visible { outline: 2px solid var(--hubitat-link-color, #1565c0); outline-offset: 2px; }
"""
}

private String tileSecondaryTextCss() {
    legacyLightThemeCss() + "#formApp .hrefElem > .state-incomplete-text, #formApp .hrefElem > .state-complete-text { font-size: 14px !important; }"
}

private String tipsCardCss() {
    """
  button.hrefElem[name^='_action_href_tips'] {
    position: relative; background: var(--surface-card, #fff); border: 1px solid var(--surface-border, #e0e0e0); border-radius: 4px; box-shadow: none;
    color: var(--text-color, #333); height: 56px; font-family: inherit; font-size: 16px; font-weight: 500; line-height: 1.4;
    padding: 8px 28px 8px 46px;
  }
  button.hrefElem[name^='_action_href_tips'] > span:first-child { color: var(--hubitat-link-color, #1565c0); font-weight: 600; font-size: 16px !important; }
  button.hrefElem[name^='_action_href_tips'] > span.state-incomplete-text { color: var(--text-color-secondary, #777); font-size: 14px; font-weight: 500; line-height: 1.4; }
  button.hrefElem[name^='_action_href_tips'] i.pi {
    position: absolute; left: 14px; top: 50%; transform: translateY(-50%); color: var(--hubitat-link-color, #1565c0); font-size: 20px;
  }
  button.hrefElem[name^='_action_href_tips']::before { color: var(--hubitat-link-color, #1565c0); }
"""
}
