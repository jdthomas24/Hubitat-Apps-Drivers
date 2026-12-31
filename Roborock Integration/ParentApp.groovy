/*
    Roborock Integration - Parent App
    Copyright 2026 JDThomas. All Rights Reserved

    Notes:
     -One-time Roborock sign-in (email PIN) brings in the account's vacuums with their local keys and room names.
      After that each vacuum runs locally (Roborock Vacuum driver); the cloud is only used for Rescan and scenes.
     -Sign-in and HomeData calls follow bloodtick's Roborock driver (Hawk auth, getUrlByEmail region lookup).
     -HomeData has no IP address, so each vacuum's IP is entered here (use a DHCP reservation).
     -IP recovery (0.2.0): when a vacuum can't be reached past its grace period, the hidden Roborock Cloud Helper
      asks Roborock's cloud for its current IP (get_network_info). A matching MAC updates the IP setting and the
      driver reconnects locally. The MAC is learned locally on every connect. Needs a sign-in; signed out = no lookups.
     -Log level is the only logging control; children log through childLog(). Full turns off after 30 minutes.
     -0.2.10: scenes list refreshes itself: daily (random 3-5 am per install), on a vacuum's Initialize (5-min cooldown),
      after a failed scene, and with Rescan. Scene list request only, one vacuum at a time.
     -1.0.1: Rescan no longer errors on the Cloud Helper; vacuums get the new rooms/scenes right away.
     -1.0.0: first release. Full logging back to 30 minutes, Diagnostics kept for support, Confirmed models in Tips.
     -1.0.3: error attribute is a string (the 1.0.2 enum list was over the hub's limit and wouldn't save).
     -1.0.2: full error code list from python-roborock (Home Assistant), Errors and alerts tip, Q7 Max wording.
     -1.0.4: each vacuum card lists its rooms and scenes with IDs. Sign out keeps room and scene names (shown as
      last known, scenes greyed) and the banner reads Signed out. Room names refresh daily with the scenes (one
      home data read). Dock Control on the vacuum; Execute tip lists more commands.
     -1.0.5: vacuum card is a bordered card (like Sofabaton's) with smaller room and scene pills.
     -1.0.7 (includes unreleased 1.0.6): children are told about changes 1 s later (pushConfig), since a child
      reading componentConfig() in the run that changed state got the last saved state. A failed scene read keeps
      the old list and isn't stamped (retries right away). Rescan's home read goes through cloudRefused().
      Full logging's 30-minute shutoff starts when Full is picked, not only on Done. Qrevo 2 Pro and Qrevo Curv
      2 Flow added to Confirmed models.
     -1.1.0: Roborock sign-in and local keys stored encrypted (state.auth/state.keys = [enc: ...]), decrypted once
      into SECRETS; a value from another hub won't decrypt, so the app asks for sign-in again. MACs, room lists and
      IP lookup times live in thread-safe memory (MEM), saved to state as a copy. IP lookups run one at a time
      (lookupBusy/lookupWait); the 10-min limit counts only lookups that ran. Refresh on a vacuum also re-reads
      its scenes (same 5-min cooldown; skip logged once per cooldown).
     -1.1.1: Buttons tip (one-tap actions with the vacuum's PushableButton).
     -1.1.2: Vacuum Scene takes a scene name as well as an ID. Digits go straight through as before; a name is
      matched (case-insensitive) on that vacuum's scenes, then any vacuum's. No match logs an error, refreshes the
      list (5-min cooldown) and sends nothing. Idea from loverso (PR #9).
     -1.1.3: Region "Auto" (the new default) asks each Roborock server (US, EU, CN, RU) in turn for the account and
      keeps the first that knows it. A picked region is tried first, then the others. The server found shows
      under the email once signed in. Lookup is redone when the email or Region changes.
     -1.1.4: Finished or recharging tip (mission attribute, with the in_cleaning data behind it).
     -1.1.6 (includes unreleased 1.1.5): a vacuum whose room IDs changed (remap) reports it through componentMapChanged(); the banner and its card
      say so until a Rescan. Rescan also has each vacuum read its room IDs again. After a remap tip. Rescan only asks for an IP when a vacuum has none.
     -1.1.7: tips redesigned (labels, short explanations, fine print under More detail) and reordered, Setup first.
*/

import groovy.transform.Field
import groovy.json.JsonSlurper
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

@Field static final String APP_VERSION = "1.1.7"
@Field static final long SCENES_COOLDOWN_MS = 300000L
@Field static final Map scenesPending = new ConcurrentHashMap()
@Field static final Map MEM = new ConcurrentHashMap()          // "appId:name" -> per-vacuum data (macs, vacRooms, ipLookups)
@Field static final Map SECRETS = new ConcurrentHashMap()      // "appId:auth|keys" -> [enc, value], decrypted once
@Field static final Map lookupBusy = new ConcurrentHashMap()   // appId -> start time of the running IP lookup
@Field static final Map lookupWait = new ConcurrentHashMap()   // appId -> (duid -> queued time)
@Field static final Map sceneSkipLog = new ConcurrentHashMap() // duid -> scenesLast stamp already reported as skipped
@Field static final String APP_NAME = "Roborock Integration"
@Field static final String DRIVER = "Roborock Vacuum"
@Field static final String CLOUD_DRIVER = "Roborock Cloud Helper"
@Field static final String CLOUD_DNI = "RR-CLOUD"
@Field static final long IP_LOOKUP_GAP_MS = 600000L   // one cloud IP lookup per vacuum per 10 min
@Field static final long RESCAN_GAP_MS = 300000L      // Roborock allows home data about 5 times an hour
@Field static final String NS = "jdthomas24"
@Field static final String COFFEE_URL = "https://paypal.me/jdthomas24?locale.x=en_US&country.x=US"
@Field static final Map REGIONS = ["auto": "Auto (find my account)", "https://usiot.roborock.com": "US", "https://euiot.roborock.com": "EU",
                                   "https://cniot.roborock.com": "CN", "https://ruiot.roborock.com": "RU"]
@Field static final String US_URL = "https://usiot.roborock.com"
@Field static final List LOG_LEVELS = ["Errors Only", "Normal", "Full"]
@Field static final int FULL_LOG_SEC = 1800   // 30 minutes

definition(
    name: "Roborock Integration",
    namespace: NS,
    author: "jdthomas24",
    importUrl: "https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Roborock%20Integration/ParentApp.groovy",
    description: "Local control of Roborock vacuums. Sign in once to bring in your vacuums.",
    category: "Convenience",
    menu: "Integrations",
    installOnOpen: true,
    iconUrl: "", iconX2Url: "",
    singleInstance: true
)

preferences {
    page(name: "mainPage")
    page(name: "tipsPage")
}

def mainPage() {
    List vacs = (state.vacuums ?: []) as List
    Map banner = bannerState(vacs)
    String msg = state.msg
    state.remove("msg")
    dynamicPage(name: "mainPage", title: "", install: true, uninstall: true) {
        section(sectionClass: "app-main-overview") {
            paragraph rawHtml: true, statusBannerHtml(banner.ok, banner.title, banner.summary)
            if (msg) paragraph rawHtml: true, "<div class='text-color-secondary' style='font-size:14px;'>${msg}</div>"
        }
        section(sectionClass: "app-ui-links app-main-content") {
            paragraph rawHtml: true, columnHeader("Roborock account")
            if (!authData()) {
                if (vacs) paragraph "<span class='text-color-secondary' style='font-size:14px;'>Signed out. Local control keeps working, and room names stay as last known. Sign in again for scenes, Rescan and finding a changed IP.</span>"
                input "email", "email", title: "Roborock account email", required: false, submitOnChange: true, width: 8
                input "region", "enum", title: "Region", options: REGIONS, defaultValue: "auto", width: 4
                input "sendCode", "button", title: "Email me a sign-in code", width: 6
                input "pin", "text", title: "Code from the email", required: false, width: 6
                input "verify", "button", title: "Sign in", width: 6
            } else {
                paragraph "<span class='text-color-secondary' style='font-size:14px;'>Signed in as ${esc(settings.email)}${state.regionName ? ' (' + state.regionName + ' server)' : ''}. Status and commands from Hubitat are local; the cloud is only used for sign-in, Rescan and scenes.</span>"
                input "rescan", "button", title: "Rescan vacuums and rooms", width: 6
                input "signOut", "button", title: "Sign out", width: 6
            }
            if (vacs) {
                paragraph rawHtml: true, columnHeader("Vacuums")
                paragraph "<span class='text-color-secondary' style='font-size:14px;'>Enter each vacuum's IP address (a DHCP reservation keeps it from changing), then tap <b>Done</b>.</span>"
                vacs.each { Map v ->
                    paragraph rawHtml: true, vacuumCardHtml(v)
                    input "inc_${v.duid}", "bool", title: "Include", defaultValue: true, width: 4
                    input "ip_${v.duid}", "text", title: "IP address", required: false, width: 8
                }
            }
        }
        section(sectionClass: "app-ui-links app-main-settings") {
            paragraph rawHtml: true, columnHeader("Quick Settings")
            input "logLevel", "enum", title: "Log level", options: LOG_LEVELS, defaultValue: "Errors Only", submitOnChange: true, width: 12
            fullLogsTimer()
            paragraph rawHtml: true, loggingDetailsPopupHtml()
            label title: "App name", required: false
        }
        section(title: "<b>Help & Support</b>", sectionClass: "app-ui-links app-main-support") {
            href name: "tips", title: "<i class='pi pi-info-circle' aria-hidden='true'></i>Tips & Troubleshooting", page: "tipsPage",
                description: "Local vs cloud, setup and diagnostics", width: 6, style: "margin:8px;"
            paragraph rawHtml: true, supportLinkHtml(COFFEE_URL, "fa-solid fa-mug-hot", "Buy Me a Coffee", "Support development"), width: 6
        }
        versionFooterSection()
    }
}

private Map bannerState(List vacs) {
    if (!authData() && !vacs) return [ok: false, title: "Setup required", summary: "Sign in to your Roborock account below to bring in your vacuums."]
    if (state.authBad) return [ok: false, title: "Sign in again", summary: "Roborock didn't accept the saved sign-in. Local control keeps working; Rescan, scenes and finding a changed IP need you to sign out and sign in again."]
    List kids = vacs.collect { getChildDevice(dniFor(it.duid)) }.findAll { it }
    if (!kids) return [ok: false, title: "Setup required", summary: "Enter each vacuum's IP address below, then tap <b>Done</b>."]
    List off = kids.findAll { it.currentValue("healthStatus") != "online" }
    if (off) return [ok: false, title: off.size() == kids.size() ? "Vacuum offline" : "Some vacuums offline",
        summary: "Can't reach ${off.collect { esc(it.displayName) }.join(', ')}. Retrying on its own."]
    List remapped = kids.findAll { mem("mapChanged")[duidFor(it.deviceNetworkId)] == true }.collect { esc(it.displayName) }
    if (remapped) return [ok: false, title: remapped.size() == 1 ? "${remapped[0]}'s map changed" : "${remapped.join(' and ')}: maps changed",
        summary: (authData() ? "Tap" : "Sign in below, then tap") + " <b>Rescan vacuums and rooms</b> to update your room list, then check any rules that use room IDs. See <b>After a remap</b> in Tips."]
    String proto = kids.collect { it.currentValue("protocol") }.findAll { it }.unique().join("/")
    String conn = "${countText(kids.size(), 'vacuum')} connected locally${proto ? ' &middot; ' + proto : ''}"
    if (!authData()) return [ok: false, title: "Signed out", summary: "${conn}. Local control keeps working; sign in for scenes, Rescan and IP recovery."]
    return [ok: true, title: "Integration ready", summary: conn]
}

private String vacuumCardHtml(Map v) {
    def child = getChildDevice(dniFor(v.duid))
    String tag = v.gone ? "<span class='p-tag p-tag-warning border-round-xl px-2 py-1 text-xs font-bold'>Not in your Roborock account</span>" :
        !child ? "<span class='p-tag p-tag-warning border-round-xl px-2 py-1 text-xs font-bold'>Not added</span>" :
        child.currentValue("healthStatus") == "online" ? "<span class='p-tag p-tag-success border-round-xl px-2 py-1 text-xs font-bold'>Connected</span>" :
        "<span class='p-tag p-tag-danger border-round-xl px-2 py-1 text-xs font-bold'>Offline</span>"
    if (child && mem("mapChanged")[v.duid] == true) tag += "<span class='p-tag p-tag-warning border-round-xl px-2 py-1 text-xs font-bold'>Map changed</span>"
    String proto = child?.currentValue("protocol") ?: "not connected"
    String mac = mem("macs")[v.duid] ? " &middot; MAC ${esc(mem("macs")[v.duid])}" : ""
    String link = child ? " &middot; <a href='/device/edit/${child.id}' target='_blank' class='hub-text-link no-underline'>device page " +
        "<i class='fa-regular fa-external-link' style='font-size:0.8em'></i></a>" : ""
    // Bordered card, same as Sofabaton's hub cards.
    "<div style='border:1px solid var(--surface-border, rgba(0,0,0,.12));border-radius:10px;padding:10px 14px;margin:6px 0 0;background:var(--surface-card, transparent)'>" +
        "<div class='flex align-items-center gap-2'><span class='font-semibold'>${esc(v.name)}</span>${tag}</div>" +
        "<div class='text-color-secondary' style='font-size:13px;'>${esc(v.model ?: '')} &middot; local protocol ${esc(proto)}${mac}${link}</div>" +
        (child ? roomsScenesHtml(v.duid as String, child) : "") + "</div>"
}

// Rooms (local, by ID) and scenes (cloud) as pills, like Sofabaton's activities. Signed out: last known, scenes greyed.
private String roomsScenesHtml(String duid, child) {
    boolean on = authData() as boolean
    String at = state.roomsAt ? new Date(state.roomsAt as long).format("MMM d, h:mm a", location.timeZone) : null
    Map rooms = (mem("vacRooms")[duid] ?: [:]) as Map
    Map scenes = (state.scenes?.get(duid) ?: [:]) as Map
    String here = child.currentValue("switch") == "on" ? child.currentValue("currentRoom") : null
    String lbl = "font-size:12px;font-weight:700;margin:10px 0 5px"
    String note = on ? "for Vacuum Rooms${at ? ' &middot; updated ' + at : ''}" : "last known${at ? ' &middot; from ' + at : ''}"
    StringBuilder h = new StringBuilder("<div style='${lbl}'>Rooms <span class='text-color-secondary' style='font-weight:400'>${note}</span></div>")
    if (rooms) {
        h << "<div style='display:flex;flex-wrap:wrap;gap:5px'>"
        rooms.sort { a, b -> (a.key as int) <=> (b.key as int) }.each { k, n -> h << pillHtml(n as String, k as String, n == here, false) }
        h << "</div>"
    } else h << "<div class='text-color-secondary' style='font-size:13px'>Waiting for the vacuum's room list. Reload this page once it's connected.</div>"
    if (scenes) {
        h << "<div style='${lbl}'>Scenes <span class='text-color-secondary' style='font-weight:400'>${on ? 'for Vacuum Scene (cloud)' : 'need sign-in'}</span></div>"
        h << "<div style='display:flex;flex-wrap:wrap;gap:5px${on ? '' : ';opacity:.5'}'>"
        scenes.each { k, n -> h << pillHtml(n as String, k as String, false, true) }
        h << "</div>"
    }
    if (!on) h << "<div class='hub-text-warning' style='font-size:12px;margin-top:8px'>Rooms still clean by ID while signed out. Scenes run through Roborock's cloud, so they wait until you sign in.</div>"
    return h.toString()
}

private String pillHtml(String name, String id, boolean here, boolean scene) {
    String dot = here ? "<span style='display:inline-block;width:7px;height:7px;border-radius:50%;margin-right:5px;background:var(--hubitat-success-color, #2e9e5b)'></span>" : ""
    "<span title='${scene ? 'Scene' : 'Room'} ID ${esc(id)}' style='display:inline-flex;align-items:center;border:1px solid var(--surface-border, rgba(0,0,0,.15));border-radius:12px;padding:1px 4px 1px 8px;font-size:12px;line-height:18px;white-space:nowrap'>" +
        "${dot}${esc(name)}<span class='text-color-secondary' style='margin-left:5px;border-radius:8px;padding:0 5px;font-size:11px;background:var(--surface-ground, rgba(0,0,0,.06))'>${esc(id)}</span></span>"
}

private String currentLogLevel() { settings.logLevel ?: "Errors Only" }

def installed() { initialize() }
def updated() { initialize() }
def uninstalled() { getChildDevices().each { deleteChildDevice(it.deviceNetworkId) } }

def initialize() {
    state.remove("fullSince")
    fullLogsTimer()
    scheduleDailyScenes()
    syncChildren()
}

def fullLogsOff() { state.remove("fullSince"); app.updateSetting("logLevel", [type: "enum", value: "Normal"]); logN "Full logging turned off after 30 minutes" }

// Starts the 30-minute shutoff when Full is picked (the input saves without Done, which skips initialize()).
private void fullLogsTimer() {
    if (settings.logLevel == "Full") {
        if (!state.fullSince) { state.fullSince = now(); runIn(FULL_LOG_SEC, "fullLogsOff") }
    } else if (state.fullSince) { state.remove("fullSince"); unschedule("fullLogsOff") }
}

// ---------- buttons ----------

def appButtonHandler(String btn) {
    state.remove("msg")
    try {
        switch (btn) {
            case "sendCode": requestCode(); break
            case "verify": verifyCode(); break
            case "rescan": rescan(); break
            case "signOut":
                // Room and scene names stay (not sensitive) so devices and cards keep them as last known.
                ["auth", "authBad", "homeId", "base", "country", "countryCode", "lookupFor", "regionName"].each { state.remove(it) }
                SECRETS.remove("${app.id}:auth".toString())
                syncCloudHelper()
                state.msg = "Signed out. Vacuums keep running locally and room names stay as last known. Scenes, Rescan and finding a changed IP need a sign-in."
                break
        }
    } catch (e) {
        state.msg = "<span style='color:#c62828;'>${esc(e.message)}</span>"
        logE "${btn} failed: ${e}"
    }
}

// Sign-in follows python-roborock's current flow (v4 email code + user agreement version); v1 only if the
// account lookup returns no country. Error codes: 2018 bad code, 3006/3009 agreement, 3039 wrong region, 9002 too many codes.
private void requestCode() {
    if (!settings.email) { state.msg = "Enter your Roborock account email first."; return }
    lookupAccount()
    Map r
    if (state.country) {
        r = postForm(state.base, "/api/v4/email/code/send", [email: settings.email.toString(), type: "login", platform: ""],
            ["header_clientlang": "en"])
    } else {
        r = post(state.base, "/api/v1/sendEmailCode", "username=${enc(settings.email)}&type=auth")
    }
    int c = (r?.code ?: 0) as int
    state.msg = (c == 200 || r?.msg == "success") ? "Code sent. Check your email, enter the code, then tap <b>Sign in</b>." :
        err(c == 2008 ? "No Roborock account uses that email." : c == 9002 ? "Too many codes requested. Wait a few minutes and try again." :
            "Couldn't send a code (${r?.msg ?: 'no reply'}${c ? ', code ' + c : ''}).")
}

private void verifyCode() {
    if (!settings.pin) { state.msg = "Enter the code from the email."; return }
    lookupAccount()
    String pin = settings.pin.toString().trim()
    Map r
    if (state.country) {
        String ks = UUID.randomUUID().toString().replaceAll("-", "").take(16)
        Map sign = post(state.base, "/api/v3/key/sign", "s=${ks}")
        String k = sign?.data?.k
        if (!k) { state.msg = err("Roborock didn't accept the sign-in request (${sign?.msg ?: 'no reply'}). Try again in a minute."); return }
        r = postForm(state.base, "/api/v4/auth/email/login/code",
            [country: state.country, countryCode: state.countryCode, email: settings.email.toString(), code: pin] + agreementVersion(),
            ["x-mercy-ks": ks, "x-mercy-k": k, "header_clientlang": "en", "header_appversion": "4.54.02",
             "header_phonesystem": "iOS", "header_phonemodel": "iPhone16,1"])
    } else {
        r = post(state.base, "/api/v1/loginWithCode", "username=${enc(settings.email)}&verifycode=${enc(pin)}&verifycodetype=AUTH_EMAIL_CODE")
    }
    if (!r?.data?.rriot) {
        int c = (r?.code ?: 0) as int
        state.msg = err(c == 2018 ? "That code didn't work. Check it, or request a new one." :
            c == 3009 ? "Roborock needs you to accept its user agreement. Open the Roborock app, accept it, then sign in here again." :
            c == 3006 ? "Roborock needs you to accept its updated user agreement. Open the Roborock app (sign out and back in if no prompt shows), then try again." :
            c == 3039 ? "Roborock couldn't find that account on this server. Check the email, or set Region to Auto." :
            "Sign-in failed (${r?.msg ?: 'no reply'}${c ? ', code ' + c : ''}). Request a new code and try again.")
        logE "Roborock sign-in failed: code ${c}, ${r?.msg}"
        return
    }
    putSecret("auth", [token: r.data.token, rriot: r.data.rriot])
    state.remove("authBad")
    app.removeSetting("pin")
    logN "Signed in to Roborock"
    scan()
    syncCloudHelper()
}

private Map agreementVersion() {
    try {
        Map r = null
        httpGet([uri: state.base, path: "/api/v3/app/agreement/latest", query: [country: state.country],
                 headers: ["header_clientlang": "en"]]) { resp -> r = asMap(resp.data) }
        if (r?.code == 200 && r.data?.majorVersion != null) return [majorVersion: r.data.majorVersion, minorVersion: r.data.minorVersion]
    } catch (e) { logE "Couldn't read Roborock's agreement version: ${e.message}" }
    return [majorVersion: 14, minorVersion: 0]
}

private String err(String m) { "<span style='color:#c62828;'>${esc(m)}</span>" }

// Rescan button: Roborock limits home data to about 5 times an hour, and blocks for hours past that.
private void rescan() {
    long ago = now() - ((state.lastScan ?: 0L) as long)
    if (ago < RESCAN_GAP_MS) {
        int mins = Math.max(1, Math.ceil((RESCAN_GAP_MS - ago) / 60000.0) as int)
        state.msg = "Rescanned a moment ago. Roborock limits how often this can run, so try again in ${mins} minute${mins == 1 ? '' : 's'}."
        return
    }
    scan()
}

// Too many requests (9002) or a rejected sign-in: a plain message, and the banner for the sign-in.
private boolean cloudRefused(Map r, String what) {
    int c = (r?.code ?: 0) as int
    String m = (r?.msg ?: "").toString().toLowerCase()
    if (c == 9002 || m.contains("frequen")) {
        state.msg = err("Roborock says there have been too many requests. Wait an hour before ${what} again. Local control keeps working.")
        logE "Roborock refused ${what}: too many requests (9002)"
        return true
    }
    if (authRejected(c, m)) { markAuthBad(what); state.msg = err("Roborock didn't accept the saved sign-in. Sign out and sign in again."); return true }
    return false
}

private boolean authRejected(int code, String msg) {
    code in [401, 403, 2010] || ["token", "unauthori", "not authori", "login"].any { msg?.toLowerCase()?.contains(it) }
}

private void markAuthBad(String what) {
    if (!state.authBad) logE "Roborock didn't accept the saved sign-in (${what}). Sign out and sign in again in the app; local control keeps working."
    state.authBad = true
}

// Home detail -> HomeData (devices, products, rooms) -> scenes per vacuum.
private void scan() {
    Map auth = authData()
    if (!auth) { state.msg = "Sign in first."; return }
    state.lastScan = now()
    Map detail = null
    try {
        detail = getJson(baseUrl(), "/api/v1/getHomeDetail",
            ["header_clientid": md5hex(settings.email).bytes.encodeBase64().toString(), "Authorization": auth.token])
    } catch (e) {
        if (authRejected(0, e.toString())) { markAuthBad("Rescan"); state.msg = err("Roborock didn't accept the saved sign-in. Sign out and sign in again."); return }
        throw e
    }
    if (cloudRefused(detail, "Rescan")) return
    String homeId = detail?.data?.rrHomeId?.toString()
    if (!homeId) { state.msg = "<span style='color:#c62828;'>Couldn't read your Roborock home. Try signing in again.</span>"; return }
    state.remove("authBad")
    state.homeId = homeId
    Map homeResp = hawkGet("/v2/user/homes/${homeId}")
    if (cloudRefused(homeResp, "Rescan")) return
    Map home = homeResp?.result as Map
    if (!home) { state.msg = "<span style='color:#c62828;'>Couldn't read your vacuums.</span>"; return }
    Map prods = (home.products ?: []).collectEntries { [(it.id.toString()): it] }
    List devs = ((home.devices ?: []) + (home.receivedDevices ?: [])).findAll { it.localKey }
    List found = devs.collect { Map p = (prods[it.productId?.toString()] ?: [:]) as Map
        [duid: it.duid, name: it.name, model: p.name ?: p.model, modelCode: p.model, fw: it.fv, pv: it.pv] }
    // Vacuums with a device here that the account no longer lists: kept and flagged, not deleted.
    List gone = ((state.vacuums ?: []) as List).findAll { Map o -> !found.any { it.duid == o.duid } && getChildDevice(dniFor(o.duid)) }
        .collect { it + [gone: true] }
    gone.each { logE "${vacName(it)} is no longer in your Roborock account. Its device is kept. To remove it, turn off Include on its card and tap Done." }
    state.vacuums = found + gone
    Map keys = new LinkedHashMap(keysData())
    devs.each { keys[it.duid] = it.localKey }
    putSecret("keys", keys)
    state.rooms = (home.rooms ?: []).collectEntries { [(it.id.toString()): it.name] }
    state.roomsAt = now()
    Map scenes = [:], oldScenes = (state.scenes ?: [:]) as Map, last = (state.scenesLast ?: [:]) as Map
    devs.each { d ->
        def res = hawkGet("/user/scene/device/${d.duid}")?.result
        if (res instanceof List) { scenes[d.duid] = res.collectEntries { [(it.id.toString()): it.name] }; last[d.duid] = now() }
        else { scenes[d.duid] = oldScenes[d.duid] ?: [:]; logN "Couldn't read the scenes for ${d.name}. The list stays as it was." }
    }
    state.scenes = scenes
    state.scenesLast = last
    List noIp = found.findAll { settings["inc_${it.duid}"] != false && !settings["ip_${it.duid}"] }.collect { esc(vacName(it)) }
    state.msg = "Found ${devs.size()} vacuum${devs.size() == 1 ? '' : 's'}. " +
        (noIp ? "Enter the IP address for ${noIp.join(', ')} below, then tap <b>Done</b>." : "Rooms and scenes are up to date.") +
        (gone ? " ${gone.collect { esc(vacName(it)) }.join(', ')} ${gone.size() == 1 ? 'is' : 'are'} no longer in your Roborock account." : "")
    logN "Scan found ${devs.collect { it.name }.join(', ') ?: 'no vacuums'}"
    if (mem("mapChanged").any { it.value == true }) state.msg += " Room IDs update in a few seconds. If your map changed, check any rules that use room IDs."
    mem("mapChanged").keySet().toList().each { memPut("mapChanged", it, false) }
    pushConfig()
    runIn(3, "readRoomIds")   // after pushConfig, so the new names are there first
}

def readRoomIds() { getChildDevices().findAll { it.deviceNetworkId != CLOUD_DNI }.each { it.readRooms() } }

// ---------- children ----------

private void syncCloudHelper() {
    def h = getChildDevice(CLOUD_DNI)
    if (authData() && !h) {
        try { addChildDevice(NS, CLOUD_DRIVER, CLOUD_DNI, [name: CLOUD_DRIVER, label: "Roborock Cloud Helper", isComponent: true]) }
        catch (e) { logE "Couldn't add the ${CLOUD_DRIVER}: ${e}. Update through HPM so the driver is installed." }
    } else if (!authData() && h) deleteChildDevice(CLOUD_DNI)
}

// Called by a vacuum that can't be reached. One cloud lookup at a time (the helper holds one); others wait
// their turn. The 10-minute limit per vacuum counts only lookups that ran.
void componentIpLost(String dni) {
    Map v = ((state.vacuums ?: []) as List).find { dniFor(it.duid) == dni } as Map
    if (!v) return
    if (now() - ((mem("ipLookups")[v.duid] ?: 0L) as long) < IP_LOOKUP_GAP_MS) return
    def h = getChildDevice(CLOUD_DNI)
    if (!authData() || !h) { log.warn "${vacName(v)} isn't answering at ${settings["ip_${v.duid}"]}. Sign in to Roborock in the app so a changed IP can be found automatically, or update the IP by hand."; return }
    if (state.authBad) { logN "${vacName(v)} isn't answering at ${settings["ip_${v.duid}"]}. Sign in again in the app so a changed IP can be found; keeps trying locally."; return }
    String k = app.id.toString()
    Long busy = lookupBusy[k] as Long
    if (busy && now() - busy < 45000L) {
        lookupWait.putIfAbsent(k, new ConcurrentHashMap())
        if (lookupWait[k].putIfAbsent(v.duid, now()) == null) logN "${vacName(v)} isn't answering either. Its IP check runs after the one in progress."
        return
    }
    startLookup(v, h)
}

private void startLookup(Map v, h) {
    lookupBusy[app.id.toString()] = now()
    memPut("ipLookups", v.duid, now())
    logN "${vacName(v)} isn't answering at ${settings["ip_${v.duid}"]}, checking with Roborock's cloud in case its IP changed"
    h.lookupNetworkInfo(v.duid as String, [rriot: authData().rriot, localKey: keysData()[v.duid]])
}

// Next queued IP lookup, oldest first.
def nextLookup() {
    String k = app.id.toString()
    Map w = lookupWait[k] as Map
    if (!w) return
    String duid = w.min { it.value as Long }?.key
    if (!duid) return
    w.remove(duid)
    Map v = ((state.vacuums ?: []) as List).find { it.duid == duid } as Map
    def h = getChildDevice(CLOUD_DNI)
    if (!v || !h || !authData() || state.authBad) { if (w) runIn(1, "nextLookup"); return }
    startLookup(v, h)
}

// From the vacuum (via: local, on each connect) or the Cloud Helper (via: cloud, after a lookup).
void componentNetworkInfo(String duid, Map info, String err, String via) {
    if (via == "cloud") {
        lookupBusy.remove(app.id.toString())
        if (lookupWait[app.id.toString()]) runIn(2, "nextLookup")
    }
    Map v = ((state.vacuums ?: []) as List).find { it.duid == duid } as Map
    if (!v) return
    if (err) {
        if (authRejected(0, err)) { markAuthBad("IP lookup"); return }
        logN "${vacName(v)}: Roborock's cloud can't reach it either (${err}). It's probably off, restarting or out of Wi-Fi. IP unchanged, keeps trying locally."
        return
    }
    String mac = info?.mac?.toString()?.toUpperCase()
    Map macs = mem("macs")
    if (mac && macs[duid] && macs[duid] != mac) {
        log.warn "${vacName(v)}: the cloud reported MAC ${mac}, but this vacuum is ${macs[duid]}. IP not changed."
        return
    }
    if (mac && macs[duid] != mac) memPut("macs", duid, mac)
    if (via != "cloud") return
    String ip = info?.ip?.toString()
    String cur = settings["ip_${duid}"]?.toString()?.trim()
    if (!ip) return
    if (ip == cur) { logN "${vacName(v)}: Roborock's cloud says the IP is still ${ip}. It's probably off, restarting or out of Wi-Fi. IP unchanged, keeps trying locally."; return }
    app.updateSetting("ip_${duid}", [type: "text", value: ip])
    log.info "${vacName(v)}: IP changed from ${cur} to ${ip} (found through Roborock's cloud). Reconnecting locally. A DHCP reservation for MAC ${macs[duid] ?: mac ?: '?'} will keep it from changing."
    pushConfig()
}

private void syncChildren() {
    syncCloudHelper()
    ((state.vacuums ?: []) as List).each { Map v ->
        String dni = dniFor(v.duid)
        def child = getChildDevice(dni)
        boolean want = settings["inc_${v.duid}"] != false && settings["ip_${v.duid}"]
        if (want && !child) {
            try {
                child = addChildDevice(NS, DRIVER, dni, [name: "Roborock ${v.model ?: 'Vacuum'}", label: v.name, isComponent: false])
                logN "Added ${v.name}"
            } catch (e) { logE "Couldn't add ${v.name}: ${e}. Is the ${DRIVER} driver installed?" }
        } else if (!want && child && settings["inc_${v.duid}"] == false) {
            deleteChildDevice(dni)
            logN "Removed ${v.name}"
        } else if (child) {
            child.configChanged()
        }
    }
}

// Tells the vacuums to re-read their config, 1 s later: a child reading componentConfig() in the same run
// that changed state gets the state as last saved (one refresh behind). configChanged() only reconnects
// when the IP or key changed. The helper has no configChanged.
private void pushConfig() { runIn(1, "pushConfigNow") }

def pushConfigNow() { getChildDevices().findAll { it.deviceNetworkId != CLOUD_DNI }.each { it.configChanged() } }

Map componentConfig(String dni) {
    if (!state.scenesAt) scheduleDailyScenes()   // installs updated through HPM without a Done
    Map v = ((state.vacuums ?: []) as List).find { dniFor(it.duid) == dni } as Map
    if (!v) return [:]
    return [duid: v.duid, ip: settings["ip_${v.duid}"]?.toString()?.trim(), localKey: keysData()[v.duid], model: v.model,
            modelCode: v.modelCode, fw: v.fw, pv: v.pv, appVersion: APP_VERSION, rooms: state.rooms ?: [:], scenes: state.scenes?.get(v.duid) ?: [:],
            tipsUrl: "/installedapp/configure/${app.id}/tipsPage"]
}

void componentScene(String dni, String sceneId) {
    if (!authData()) { logE "Scenes need a Roborock sign-in. Sign in again in the app."; return }
    sceneId = sceneId?.trim()
    if (!sceneId) { logE "Vacuum Scene needs a scene name or ID (see scenesList)."; return }
    if (!(sceneId ==~ /\d+/)) {
        String name = sceneId
        Map all = (state.scenes ?: [:]) as Map
        def hit = ((all[duidFor(dni)] ?: [:]) as Map).find { k, v -> v?.toString()?.equalsIgnoreCase(name) } ?:
            all.values().collectMany { ((it ?: [:]) as Map).entrySet() as List }.find { it.value?.toString()?.equalsIgnoreCase(name) }
        if (!hit) {
            logE "No Roborock scene named '${name}'. Check scenesList for the exact name; the list is being refreshed."
            componentScenesRefresh(dni, "Scene name not found")
            return
        }
        sceneId = hit.key.toString()
        logN "Scene '${name}' is ID ${sceneId}"
    }
    String path = "/user/scene/${sceneId}/execute"
    Map rriot = authData().rriot as Map
    asynchttpPost("sceneDone", [uri: rriot.r.a, path: path, contentType: "application/json", body: [sceneId: sceneId],
        headers: ["Authorization": hawk(path)]], [sceneId: sceneId, dni: dni])
}

def sceneDone(resp, data) {
    def body = null
    try { body = resp.status == 200 ? resp.json : null } catch (ignored) { }
    if (resp.status == 200 && !(body instanceof Map && body.success == false)) { logN "Scene ${data.sceneId} started"; return }
    if (resp.status in [401, 403]) { markAuthBad("scene ${data.sceneId}"); return }
    logE "Scene ${data.sceneId} failed (${resp.status == 200 ? (body?.msg ?: 'not accepted') : 'HTTP ' + resp.status}). It may have been deleted in the Roborock app; refreshing the scenes list."
    if (data.dni) scenesRefresh([duidFor(data.dni as String)].findAll(), "scene failed", true)
}

// ---------- scenes refresh (cloud, scene list only) ----------
// Daily at a fixed random time per install (3:00-4:59 am), on a vacuum's Initialize (5-minute cooldown per vacuum),
// after a scene fails, and with Rescan. One request per vacuum, run one after another.

private void scheduleDailyScenes() {
    if (!state.scenesAt) state.scenesAt = [new Random().nextInt(2) + 3, new Random().nextInt(60)]
    unschedule("dailyScenes")
    schedule("0 ${state.scenesAt[1]} ${state.scenesAt[0]} * * ?", "dailyScenes")
}

def dailyScenes() {
    roomsRefresh()
    scenesRefresh(((state.vacuums ?: []) as List).findAll { !it.gone }.collect { it.duid as String }, "daily", true)
}

// Daily room names: one home data read (Roborock allows about 5 an hour). Vacuums, keys and IPs are left alone.
private void roomsRefresh() {
    if (!authData() || !state.homeId) return
    String path = "/v2/user/homes/${state.homeId}"
    try {
        asynchttpGet("roomsFetched", [uri: authData().rriot.r.a, path: path, contentType: "application/json", headers: ["Authorization": hawk(path)]])
    } catch (e) { logN "Daily room names refresh failed: ${e.message}" }
}

def roomsFetched(resp, data) {
    if (resp.status in [401, 403]) { markAuthBad("room names refresh"); return }
    def body = null
    try { body = resp.status == 200 ? resp.json : null } catch (ignored) { }
    List rooms = body instanceof Map && body.result instanceof Map ? body.result.rooms as List : null
    if (rooms == null) { logN "Daily room names refresh failed (${resp.status == 200 ? 'no list returned' : 'HTTP ' + resp.status}). Names stay as they were."; return }
    Map fresh = rooms.collectEntries { [(it.id.toString()): it.name] }
    state.roomsAt = now()
    if (fresh == (state.rooms ?: [:])) { if (settings.logLevel == "Full") log.debug "Room names unchanged (daily)"; return }
    state.rooms = fresh
    logN "Room names updated (daily): ${fresh.values().join(', ') ?: 'none'}"
    pushConfig()
}

// From each vacuum: its rooms as segment ID -> name, for the vacuum card.
void componentRooms(String dni, Map segs) {
    String duid = duidFor(dni)
    if (!duid) return
    if (segs == null || mem("vacRooms")[duid] == segs) return
    memPut("vacRooms", duid, segs)
}

// From each vacuum: room IDs differ from the last Rescan (true), or match again (false).
void componentMapChanged(String dni, boolean changed) {
    String duid = duidFor(dni)
    if (duid && (mem("mapChanged")[duid] == true) != changed) memPut("mapChanged", duid, changed)
}

// Vacuums that Initialize together (hub start) are batched into one queued run.
void componentScenesRefresh(String dni, String why = "Initialize") {
    if (!state.scenesAt) scheduleDailyScenes()   // installs updated through HPM without a Done
    String duid = duidFor(dni)
    if (!duid) return
    String k = app.id.toString()
    scenesPending.putIfAbsent(k, new ConcurrentHashMap())
    scenesPending[k][duid] = why
    runIn(3, "scenesQueued")
}

def scenesQueued() {
    Map q = scenesPending[app.id.toString()] as Map
    List duids = q ? q.keySet().collect { it } : []
    String why = duids ? duids.collect { q[it] }.unique().join("/") : "Initialize"
    duids.each { q.remove(it) }
    scenesRefresh(duids, why, false)
}

private String duidFor(String dni) { ((state.vacuums ?: []) as List).find { dniFor(it.duid) == dni }?.duid as String }

private void scenesRefresh(List duids, String why, boolean force) {
    if (!authData() || !duids) return
    Map last = (state.scenesLast ?: [:]) as Map
    List due = force ? duids : duids.findAll { now() - ((last[it] ?: 0L) as long) >= SCENES_COOLDOWN_MS }
    (duids - due).each { d ->   // once per cooldown, so a rule refreshing every minute doesn't flood the log
        if (sceneSkipLog[d] != last[d]) {
            sceneSkipLog[d] = last[d]
            long ago = ((now() - (last[d] as long)) / 60000L) as long
            logN "Scenes for ${vacNameFor(d)} were read ${ago < 1 ? 'less than a minute' : ago + ' min'} ago. ${why} can read them again in ${5 - ago} min."
        }
    }
    if (!due) return
    due.each { last[it] = now() }
    state.scenesLast = last
    scenesNext(due, why)
}

private void scenesNext(List queue, String why) {
    if (!queue) return
    String duid = queue[0]
    String path = "/user/scene/device/${duid}"
    try {
        asynchttpGet("scenesFetched", [uri: authData().rriot.r.a, path: path, contentType: "application/json", headers: ["Authorization": hawk(path)]],
            [duid: duid, rest: queue.drop(1), why: why])
    } catch (e) { logN "Scenes refresh for ${vacNameFor(duid)} failed: ${e.message}"; scenesNext(queue.drop(1), why) }
}

def scenesFetched(resp, data) {
    String duid = data.duid
    if (resp.status in [401, 403]) { markAuthBad("scenes refresh"); return }
    def body = null
    try { body = resp.status == 200 ? resp.json : null } catch (ignored) { }
    List res = body instanceof Map ? body.result as List : null
    if (res == null) {
        logN "Scenes refresh (${data.why}) for ${vacNameFor(duid)} failed (${resp.status == 200 ? 'no list returned' : 'HTTP ' + resp.status}). The list stays as it was."
        Map last = (state.scenesLast ?: [:]) as Map
        if (last.remove(duid) != null) state.scenesLast = last   // so Initialize can retry without the 5-minute wait
    }
    else {
        Map fresh = res.collectEntries { [(it.id.toString()): it.name] }
        Map all = ((state.scenes ?: [:]) as Map) + [:]
        if (fresh != (all[duid] ?: [:])) {
            all[duid] = fresh
            state.scenes = all
            logN "Scenes for ${vacNameFor(duid)} updated (${data.why}): ${fresh.values().join(', ') ?: 'none'}"
            pushConfig()
        } else if (settings.logLevel == "Full") log.debug "Scenes for ${vacNameFor(duid)} unchanged (${data.why})"
    }
    scenesNext((data.rest ?: []) as List, data.why as String)
}

private String vacNameFor(String duid) {
    Map v = ((state.vacuums ?: []) as List).find { it.duid == duid } as Map
    return v ? vacName(v) : duid
}

void childLog(String level, String source, String msg) {
    String line = "${source}: ${msg}"
    if (level == "error") log.error line
    else if (level == "warn") log.warn line
    else if (level == "diag") log.info line   // Diagnostics button: always shown
    else if (level == "info" && settings.logLevel in ["Normal", "Full"]) log.info line
    else if (level == "debug" && settings.logLevel == "Full") log.debug line
}

String componentLogLevel() { settings.logLevel ?: "Errors Only" }

// ---------- cloud helpers ----------

private String baseUrl() {
    if (!state.base) lookupAccount()
    return state.base ?: pickedRegion() ?: US_URL
}

private String pickedRegion() { settings.region && settings.region != "auto" && REGIONS.containsKey(settings.region) ? settings.region : null }

// Finds the account's server plus its country (needed by the v4 sign-in). Auto, or a picked region that
// doesn't know the email, asks each Roborock server in turn and keeps the first one that answers with a URL.
private void lookupAccount() {
    String key = "${settings.email}|${settings.region ?: 'auto'}"
    if (state.base && state.lookupFor == key) return
    String picked = pickedRegion()
    List urls = ([picked] + REGIONS.keySet().findAll { it != "auto" && it != picked }).findAll { it }
    Map hit = null
    for (String u : urls) {
        try {
            Map r = post(u, "/api/v1/getUrlByEmail", "email=${enc(settings.email)}&needtwostepauth=false")
            if (r?.code == 200 && r.data?.url) { hit = r.data as Map; break }
            logD "Roborock account lookup: ${REGIONS[u]} answered ${r?.code} ${r?.msg ?: ''}"
        } catch (e) { logD "Roborock account lookup: ${REGIONS[u]} didn't answer (${e.message})" }
    }
    state.base = hit?.url ?: picked ?: US_URL
    state.country = hit?.country
    state.countryCode = hit?.countrycode
    state.regionName = hit ? (REGIONS[hit.url] ?: hit.url.replaceAll(/^https?:\/\//, "")) : null
    if (hit) { state.lookupFor = key; logN "Roborock account found on the ${state.regionName} server" }
    else state.remove("lookupFor")
}

private Map postForm(String uri, String path, Map body, Map headers) {
    Map out = null
    httpPost([uri: uri, path: path, requestContentType: "application/x-www-form-urlencoded", body: body,
              headers: ["header_clientid": clientId()] + headers]) { resp -> out = asMap(resp.data) }
    return out
}

private Map post(String uri, String path, String query) {
    Map out = null
    httpPostJson([uri: uri, path: path, queryString: query, headers: ["header_clientid": clientId()]]) { resp -> out = asMap(resp.data) }
    return out
}

// ---------- stored secrets and shared per-vacuum data ----------

// Sign-in and local keys are kept encrypted (state.auth / state.keys = [enc: ...]) and decrypted once into SECRETS.
// A value encrypted on another hub doesn't decrypt: sign-in is dropped (the banner asks to sign in again) and keys
// come back with the next Rescan. Plain values from before 1.1.0 are encrypted on first use.
private Map authData() { secret("auth") }
private Map keysData() { secret("keys") ?: [:] }

private Map secret(String name) {
    def raw = state[name]
    if (!(raw instanceof Map) || !raw) return null
    if (!raw.enc) { putSecret(name, raw as Map); return raw as Map }   // pre-1.1.0 plain value
    String k = "${app.id}:${name}"
    Map c = SECRETS[k] as Map
    if (c?.enc == raw.enc) return c.value as Map
    String dec = null
    try { dec = decrypt(raw.enc as String) } catch (e) { }
    if (!dec) {
        state.remove(name); SECRETS.remove(k)
        logE name == "auth" ? "The saved Roborock sign-in couldn't be read (moved to a new hub?). Sign in again in the app; local control keeps working until then."
                            : "The saved local keys couldn't be read (moved to a new hub?). Sign in and tap Rescan to bring them back."
        return null
    }
    Map v = new groovy.json.JsonSlurper().parseText(dec) as Map
    SECRETS[k] = [enc: raw.enc, value: v]
    return v
}

private void putSecret(String name, Map v) {
    String enc = encrypt(groovy.json.JsonOutput.toJson(v))
    state[name] = [enc: enc]
    SECRETS["${app.id}:${name}".toString()] = [enc: enc, value: v]
}

// Thread-safe per-vacuum data, loaded from state once and saved back as a copy on each change.
private Map mem(String name) {
    String k = "${app.id}:${name}"
    Map m = MEM[k] as Map
    if (m == null) {
        m = new ConcurrentHashMap(((state[name] ?: [:]) as Map).findAll { it.key != null && it.value != null })
        def prev = MEM.putIfAbsent(k, m)
        if (prev != null) m = prev as Map
    }
    return m
}

private void memPut(String name, key, val) {
    if (key == null || val == null) return
    Map m = mem(name)
    m[key] = val
    state[name] = new LinkedHashMap(m)
}

private Map getJson(String uri, String path, Map headers) {
    Map out = null
    httpGet([uri: uri, path: path, headers: headers]) { resp -> out = asMap(resp.data) }
    return out
}

private Map hawkGet(String path) {
    Map rriot = authData()?.rriot as Map
    try { return getJson(rriot.r.a, path, ["Authorization": hawk(path)]) }
    catch (e) { logE "Roborock request ${path} failed: ${e}"; return null }
}

private String hawk(String path) {
    Map rriot = authData().rriot as Map
    long ts = (now() / 1000L) as long
    String nonce = UUID.randomUUID().toString().replaceAll('-', '').take(8)
    String pre = "${rriot.u}:${rriot.s}:${nonce}:${ts}:${md5hex(path)}::"
    Mac mac = Mac.getInstance("HmacSHA256")
    mac.init(new SecretKeySpec(rriot.h.toString().getBytes("UTF-8"), "HmacSHA256"))
    String sig = mac.doFinal(pre.getBytes("UTF-8")).encodeBase64().toString()
    return "Hawk id=\"${rriot.u}\", s=\"${rriot.s}\", ts=\"${ts}\", nonce=\"${nonce}\", mac=\"${sig}\""
}

private String clientId() {
    MessageDigest md = MessageDigest.getInstance("MD5")
    md.update(settings.email.toString().bytes)
    md.update("hubitat-${app.id}".toString().bytes)
    return md.digest().encodeBase64().toString()
}

private Map asMap(data) {
    if (data instanceof Map) return data as Map
    if (data == null) return null
    def txt = data instanceof String ? data : data.text
    return new JsonSlurper().parseText(txt.toString()) as Map
}

private String md5hex(String s) { MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8")).encodeHex().toString() }
private String enc(s) { URLEncoder.encode(s.toString(), "UTF-8") }
private String esc(v) { (v == null ? "" : v.toString()).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;") }
private String dniFor(duid) { "RR-${duid}" }

// The Hubitat device name if there is one, else the Roborock name.
private String vacName(Map v) { getChildDevice(dniFor(v.duid))?.displayName ?: v.name }

private void logN(String m) { if (settings.logLevel in ["Normal", "Full"]) log.info m }
private void logE(String m) { log.error m }
private void logD(String m) { if (settings.logLevel == "Full") log.debug m }

// ---------- Tips & Troubleshooting ----------
@Field static final String DEFAULT_TIP_TOPIC = "setup"

/**
 * intro: one line. rows: [left cell, heading, text]. note: [tone, text], the one takeaway.
 * more: fine print, folded.
 */
private List tipsTopics() {
    def lbl  = { String t -> "<span class='tip-lbl'>${t}</span>" }
    def num  = { n -> "<span class='tip-num'>${n}</span>" }
    def pill = { String t, String tone -> "<span class='tip-pill tip-t-${tone}'>${t}</span>" }
    [
        // ---------- Getting started ----------
        [id: "setup", label: "Setup", title: "Setting up a vacuum", group: "Getting started", icon: "pi-cog",
            rows: [
                [num(1), "Sign in", "Use your Roborock email and the code they send you. Your vacuums show up on the main page."],
                [num(2), "Enter each vacuum's IP address", "Find it in your router, or in the Roborock app under Device info."],
                [num(3), "Tap Done", "Each vacuum gets a device. It should show <b>healthStatus online</b> in a few seconds."]
            ],
            note: ["info", "Reserving the IP in your router keeps it from changing. The vacuum's card shows the <b>MAC</b> address you need once it's connected."],
            more: "Roborock doesn't share the IP address, which is why you have to enter it. If it changes later, the app finds the new one through Roborock's cloud, as long as you're signed in."],
        [id: "models", label: "Confirmed models", title: "Confirmed models", group: "Getting started", icon: "pi-check-circle",
            rows: [
                [pill("Confirmed", "green"), "Qrevo Curv X, Qrevo Curv 2 Flow, Qrevo 2 Pro, Saros 10R, S8 MaxV Ultra", "These use the L01 protocol."],
                [pill("Confirmed", "green"), "Qrevo MaxV, Q5 Max+", "These use the 1.0 protocol."],
                [pill("Should work", "blue"), "Other models on L01 or 1.0", "Your vacuum's card in the app shows which one it uses."],
                [pill("Not supported", "red"), "Dyad, Zeo and the newer Q7 and Q10 models", "They use Roborock's B01 protocol. Older ones like the Q7 Max work."]
            ],
            note: ["info", "<b>Yours isn't listed?</b> Tap <b>Diagnostics</b> on its device and post the report in the forum thread so it can be added."],
            more: "Vacuums made for the China market may refuse local status outside China."],
        [id: "updates", label: "Status updates", title: "How status stays up to date", group: "Getting started", icon: "pi-refresh",
            intro: "The vacuum doesn't send updates on its own, so the driver checks it. Want it now? Tap <b>Refresh</b>.",
            rows: [
                [lbl("Working"), "Every 20 seconds", "Cleaning, returning, or busy at the dock."],
                [lbl("Docked"), "Every 1, 2 or 5 minutes", "You pick, with the <b>Docked poll</b> setting."],
                [lbl("After a command"), "3 seconds later", "To pick up what changed."]
            ],
            note: ["info", "<b>switch</b> is on while the vacuum is working, and off when it's docked, paused or idle. To know when a whole job is done, use <b>mission</b> (see Finished or recharging)."],
            more: "<b>Clean area</b> shows as <b>cleanArea (sq ft)</b> or <b>cleanArea (sq m)</b>. The <b>Area unit</b> preference follows the hub unless you pick one (Celsius hubs use square meters). Changing it renames the attribute, so update any rules that use it.<br><br>" +
                "<b>Refresh</b> logs one line at the Normal log level: <i>Refreshed, no changes</i>, or how many values changed.<br><br>" +
                "<b>Dropped connections:</b> the vacuum closes its connection now and then. The driver reconnects within seconds, and only shows offline if it stays down for 90 seconds."],

        // ---------- How it works ----------
        [id: "local", label: "Local vs cloud", title: "What works without the internet", group: "How it works", icon: "pi-home",
            intro: "After you sign in once, Hubitat talks straight to each vacuum on your network.",
            rows: [
                [lbl("Status"), "All of it", "State, room, battery, errors, clean area, time and percent, fan and mop modes, and consumables."],
                [lbl("Vacuum Control"), "Start, Pause, Resume, Dock", "Straight from Hubitat."],
                [lbl("Vacuum Rooms"), "Clean the rooms you pick", "By room ID."],
                [lbl("Dock Control"), "Empty the bin, wash the mop", "While it's docked."],
                [lbl("Execute"), "Fan and mop settings", "And other raw commands."]
            ],
            note: ["ok", "These keep working when your internet is down."],
            more: "The local connection uses TCP port 58867.",
            append: "cloud"],
        [id: "cloud", label: "Cloud only", title: "What still needs Roborock's cloud", group: "How it works", icon: "pi-cloud",
            intro: "These stop working if your internet or Roborock's cloud is down.",
            rows: [
                [lbl("Sign-in and Rescan"), "Brings in vacuums, rooms and scenes", "Only for setup, or after you rename or remap rooms."],
                [lbl("Vacuum Scene"), "Runs a Roborock scene", "It's the only device command that uses the cloud."],
                [lbl("Finding a new IP"), "When a vacuum's address changes", "Automatic, while you're signed in."],
                [lbl("Room and scene names"), "Updated once a day", "Early in the morning."],
                [lbl("The Roborock app"), "Sends its own commands through the cloud", "Hubitat still sees the job once it starts."]
            ],
            note: ["ok", "<b>Signing out doesn't stop local control.</b> You only need to sign back in to Rescan, run scenes, or find a changed IP."],
            more: "<b>Banner says Signed out:</b> room names stay as they were.<br><br>" +
                "<b>Banner says Sign in again:</b> Roborock stopped accepting the saved sign-in. Sign out and back in.<br><br>" +
                "<b>Moved to a new hub?</b> Your sign-in and local keys are stored encrypted, and a new hub can't read them. Sign in again and tap <b>Rescan</b>.<br><br>" +
                "<b>Finding a new IP:</b> after 90 seconds without an answer, the app asks Roborock for the vacuum's current IP, checks that the MAC matches, and reconnects. At most once every 10 minutes per vacuum.<br><br>" +
                "<b>Scenes</b> also update when you tap Refresh or Initialize on a vacuum (at most once every 5 minutes), and after a scene fails to run. <b>Room names</b> only update on the daily read or a Rescan, because Roborock limits how often they can be read."],

        // ---------- Using it ----------
        [id: "rooms", label: "Rooms and scenes", title: "Rooms and scenes", group: "Using it", icon: "pi-th-large",
            intro: "Each vacuum's card on the main page lists its rooms and scenes with their IDs.",
            rows: [
                [lbl("Clean rooms"), "Vacuum Rooms, with room IDs", "Like <code>16, 17</code>."],
                [lbl("Run a scene"), "Vacuum Scene, with its name or ID", "Like <code>After Dinner</code>. Capital letters don't matter."],
                [lbl("Renamed a room"), "Shows up overnight", "Or tap <b>Rescan vacuums and rooms</b> on the main page."],
                [lbl("Changed a scene"), "Tap Initialize on the vacuum", "Or wait for the overnight update."]
            ],
            note: ["warn", "<b>Remapped your home?</b> Room IDs can change. See After a remap before your next clean."],
            more: "<b>Scenes</b> are the routines you build in the Roborock app. Keep their names unique.<br><br>" +
                "<b>Scene name or ID?</b> A name keeps working if you rebuild the scene, because that gives it a new ID. An ID keeps working if you rename it.<br><br>" +
                "<b>On the device:</b> <b>roomsList</b> shows each room as <i>( Room name: ID )</i>, and <b>scenesList</b> shows your scenes. On the card, a green dot marks the room it's cleaning now.<br><br>" +
                "<b>Update limits:</b> Rescan and scene updates each wait 5 minutes between tries, because Roborock limits them. A scene that fails to run, usually a deleted one, also updates the list.<br><br>" +
                "<b>Signed out?</b> Names and scenes stay as they were, and rooms still clean by ID.<br><br>" +
                "<b>More than one floor:</b> room IDs are only for the map the vacuum has loaded. Switch maps in the Roborock app and the list follows within a few minutes, or tap Rescan.<br><br>" +
                "<b>mopMode</b> and <b>mopWaterMode</b> show the vacuum's saved settings. A one-time choice in the Roborock app, like Deep+ for one run, isn't saved, so it won't show. Vacuums with a water flow slider, like the Saros, also show the number in <b>mopWaterLevel</b>."],
        [id: "remap", label: "After a remap", title: "After you remap your home", group: "Using it", icon: "pi-map",
            intro: "Remapping, or splitting and merging rooms, can give rooms new IDs. The app updates its own list, but it can't change your rules.",
            rows: [
                [num(1), "Tap Rescan vacuums and rooms", "On the main page."],
                [num(2), "Compare the IDs", "The rooms on the vacuum's card against the ones in your rules."],
                [num(3), "Fix anything using an old ID", "The vacuum device's <b>In Use By</b> list shows where to look."],
                [num(4), "Test one room", "Run <b>Vacuum Rooms</b> with one ID before your next scheduled clean."]
            ],
            note: ["warn", "A rule only knows the number. If 16 was the Kitchen and is now the Bedroom, that rule cleans the Bedroom."],
            more: "<b>Forgot to Rescan?</b> The app notices changed room IDs within about 6 hours and shows a banner.<br><br><b>Only renamed a room?</b> Its ID stays the same, so your rules keep working."],
        [id: "mission", label: "Finished or recharging", title: "Finished, or just recharging?", group: "Using it", icon: "pi-flag",
            intro: "On a big job the vacuum may stop to charge, then go back out. <b>state</b> and <b>switch</b> look the same either way. <b>mission</b> tells you which it is.",
            rows: [
                [pill("in progress", "blue"), "The job isn't done", "Cleaning, returning, washing the mop, or charging so it can finish."],
                [pill("complete", "green"), "The job is done", "It changes to this once, when the job really ends."]
            ],
            note: ["info", "<b>For a \"vacuum done\" rule:</b> trigger on <b>mission</b> changing to <i>complete</i>, not on state or switch."],
            more: "<b>To catch a recharge stop:</b> state is <i>charging</i> while mission is <i>in progress</i>.<br><br>" +
                "<b>Paused it and sent it to the dock?</b> The job stays open, so mission stays <i>in progress</i> until you resume it, or cancel it in the Roborock app.<br><br>" +
                "<b>Where this comes from:</b> the vacuum reports <code>in_cleaning</code> with its status, and it goes to 0 after a finished clean. Home Assistant's Roborock library reads the same field. " +
                "If yours acts differently, Diagnostics shows it in the raw get_status reply."],
        [id: "errors", label: "Errors and alerts", title: "Using errors in rules", group: "Using it", icon: "pi-exclamation-triangle",
            rows: [
                [lbl("error"), "What's wrong with the vacuum", "In Roborock's own words, like <i>robot trapped</i> or <i>main brush jammed</i>."],
                [lbl("dockError"), "What's wrong with the dock", "Works the same way."],
                [pill("no error", "green"), "All is well", "Both show this when there's nothing wrong."]
            ],
            note: ["info", "<b>For alerts:</b> trigger when <b>error</b> changes and isn't <i>no error</i>, and put the error text in the message. That catches every problem, even ones you didn't plan for."],
            more: "<b>The words may not be the cause.</b> The vacuum reports what its sensors see. A trapped vacuum with something against its intake can say <i>filter blocked or wet</i> when the filter is fine.<br><br>" +
                "<b>Shows a number, like error 47?</b> The integration doesn't know that code yet. Post it in the forum thread so it can be added."],
        [id: "tile", label: "Dashboard tile", title: "A vacuum card on your dashboard", group: "Using it", icon: "pi-desktop",
            intro: "Shows status, battery, errors, and the current or last clean. It's off by default.",
            rows: [
                [num(1), "Turn on Dashboard tile", "In the vacuum device's Preferences, then tap <b>Save Preferences</b>."],
                [num(2), "Add a tile to your dashboard", "Pick the vacuum, the <b>Attribute</b> template, and <b>tile</b>."],
                [num(3), "Make it 2 x 2", "Make it taller if the vacuum's name wraps."]
            ],
            note: ["warn", "Keep the vacuum's device name to 40 characters or fewer. A longer one can leave the card blank or broken."],
            more: "<b>Why the limit?</b> Dashboards cut a tile off at 1,024 characters, and the card uses most of that. The logs warn when it goes over.<br><br>" +
                "<b>Updates:</b> at most once a minute, so a change can take that long to show.<br><br>" +
                "<b>Also on the card:</b> online or offline, cleaning progress while it runs, and filter and brush life while docked.<br><br>" +
                "<b>Turning it off</b> removes the tile attribute."],
        [id: "buttons", label: "Buttons", title: "One-tap buttons for your own actions", group: "Using it", icon: "pi-bolt",
            intro: "Set up buttons like <b>Clean Kitchen and Dining</b>. The button only says it was pushed. Your rule decides what the vacuum does.",
            rows: [
                [num(1), "Set how many buttons", "<b>Set Number of Buttons</b> in the vacuum device's Preferences, then tap <b>Save Preferences</b>."],
                [num(2), "Make a rule for each one", "In <b>Button Controller</b> or Rule Machine. Like button 1 pushed: <b>Vacuum Rooms</b> 16, 17."],
                [num(3), "Add dashboard tiles", "Use the <b>Button</b> template and the button number."]
            ],
            note: ["ok", "Not using buttons? Leave it at 1. Nothing happens unless a rule listens for it."],
            more: "A button can run a scene too. Use <b>Vacuum Scene</b> with the scene's name or ID from scenesList."],
        [id: "execute", label: "Execute (advanced)", title: "Sending a raw command with Execute", group: "Using it", icon: "pi-code",
            intro: "Sends a Roborock command straight to the vacuum. It also works from a Rule Machine custom action, like setting fan power before a room clean.",
            rows: [
                [lbl("find_me"), "The vacuum speaks up", "Leave parameters blank."],
                [lbl("set_custom_mode"), "Fan power", "[101] Quiet, [102] Balanced, [103] Turbo, [104] Max, [105] Off (mop only), [106] Custom, [108] Max+, [110] Smart"],
                [lbl("set_mop_mode"), "Mop route", "[300] Standard, [301] Deep, [302] Custom, [303] Deep+, [304] Fast, [306] Smart"],
                [lbl("set_water_box_custom_mode"), "Water flow, older models", "[200] Off, [201] Low, [202] Medium, [203] High"],
                [lbl("change_sound_volume"), "Voice volume", "0 to 100, like [60]. <b>test_sound_volume</b> plays a sample."],
                [lbl("set_child_lock_status"), "Lock the buttons on the vacuum", "{\"lock_status\":1} locks, {\"lock_status\":0} unlocks"],
                [lbl("app_set_dryer_setting"), "Mop dryer time, in seconds", "{\"status\":1,\"on\":{\"dry_time\":10800}} is 3 hours"]
            ],
            note: ["warn", "Nothing is checked before it's sent. Read a setting with its <b>get_</b> command before you change it."],
            more: "<b>Parameters</b> are JSON: a list like [104], or an object like {\"lock_status\":0}. Not every model has every command or level. If the vacuum refuses one, the logs say why.<br><br>" +
                "<b>Slider models like the Saros</b> use other water flow values. Read yours first with get_water_box_custom_mode.<br><br>" +
                "<b>Same as Dock Control</b> (no parameters, while docked): app_start_collect_dust and app_stop_collect_dust empty the bin. app_start_wash and app_stop_wash wash the mop.<br><br>" +
                "<b>Read only</b> (no parameters, the reply shows in the logs at Normal): get_clean_summary, get_custom_mode, get_mop_mode, get_water_box_custom_mode, get_child_lock_status, get_sound_volume, get_dnd_timer, get_multi_maps_list and app_get_dryer_setting.<br><br>" +
                "<b>get_status, get_consumable and get_room_mapping</b> update the device instead. Diagnostics shows them raw.<br><br>" +
                "The commands come from python-roborock, the library Home Assistant uses."],
        [id: "moving", label: "Moving from bloodtick", title: "Moving from bloodtick's driver", group: "Using it", icon: "pi-arrow-right-arrow-left",
            intro: "Both drivers can run side by side, so you can move your rules over a few at a time.",
            rows: [
                [num(1), "Add the vacuum here first", "Leave the old device alone for now."],
                [num(2), "Open the old device", "<b>In Use By</b>, at the bottom, lists every rule, dashboard and app that uses it."],
                [num(3), "Change each one to the new device", "The command names are different. See the list under More detail."],
                [num(4), "Remove the old device", "Once its In Use By list is empty."]
            ],
            note: ["info", "Hubitat's <b>Swap Device</b> doesn't list devices made by an app, so this has to be done by hand."],
            more: "<b>Old name, new name</b><br>&bull; appClean, appDock, appPause, appRoomResume: <b>Vacuum Control</b> (Start, Dock, Pause, Resume)<br>&bull; appRoomClean: <b>Vacuum Rooms</b><br>&bull; appScene: <b>Vacuum Scene</b><br>&bull; xxTile health card: <b>tile</b> (see Dashboard tile)<br><br>" +
                "The commands take the same values as before. Attributes match too, except <b>roomsList</b> and <b>scenesList</b>."],

        // ---------- Troubleshooting ----------
        [id: "offline", label: "Stays offline", title: "When a vacuum stays offline", group: "Troubleshooting", icon: "pi-wifi",
            intro: "The driver keeps trying on its own. If it doesn't come back, check these in order.",
            rows: [
                [num(1), "The vacuum", "On, and connected to Wi-Fi."],
                [num(2), "The IP address", "In this app, against your router or the Roborock app (Device info)."],
                [num(3), "The Roborock app", "Make sure it's still signed in. An expired sign-in there can cut off local access."]
            ],
            note: ["info", "If you're signed in here, the app also asks Roborock's cloud whether the IP changed."],
            more: "<b>Error -10002 in the logs:</b> vacuums made for China may refuse local status when used elsewhere.<br><br>" +
                "<b>Too many requests (9002)</b> on Rescan or sign-in: wait an hour. Local control keeps working."],
        [id: "diag", label: "Diagnostics", title: "Sending a diagnostics report", group: "Troubleshooting", icon: "pi-file",
            intro: "Only needed when you're asking for help.",
            rows: [
                [num(1), "Tap Diagnostics", "On the vacuum device."],
                [num(2), "Open Logs", "Find the block that runs from <b>DIAGNOSTICS</b> to <b>END</b>."],
                [num(3), "Copy all of it into your forum post", "The whole block, not just part of it."]
            ],
            note: ["ok", "It never includes your vacuum's local key, and nothing on the vacuum changes."],
            more: "<b>Reporting a problem?</b> Set Log level to <b>Full</b> (it stays on for 30 minutes), make it happen again, and send those lines too.<br><br>" +
                "<b>What's in it:</b> your model, firmware, protocol and the raw status from the vacuum."]
    ]
}

def tipsPage(params = null) {
    def topics = tipsTopics()
    def topic = topics.find { it.id == params?.topic } ?: topics.find { it.id == DEFAULT_TIP_TOPIC } ?: topics[0]
    int i = topics.indexOf(topic)
    def next = i + 1 < topics.size() ? topics[i + 1] : null
    dynamicPage(name: "tipsPage", title: "Tips & Troubleshooting") {
        section(sectionClass: "app-ui-links app-tips-index app-ui-navigation") {
            paragraph rawHtml: true, tipsStylesHtml() + tipsScrollScript(params?.topic != null)
            topics.groupBy { it.group }.each { group, entries ->
                paragraph rawHtml: true, "<div class='app-heading font-semibold mt-2'>${group}</div>"
                entries.each { entry ->
                    String selected = entry.id == topic.id ? "app-ui-navigation-selected" : ""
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

// The page can open at the main page's scroll position. Start at the top; on a phone, after picking a topic,
// at the article (the index sits above it there).
private String tipsScrollScript(boolean picked) {
    """
<script>
(function(){
  function go(){
    var art = document.querySelector('.app-tips-article');
    if (${picked} && art && window.innerWidth <= 1000) { art.scrollIntoView(); return; }
    var el = document.getElementById('formApp');
    for (; el; el = el.parentElement) if (el.scrollTop) el.scrollTop = 0;
    window.scrollTo(0, 0);
  }
  go(); setTimeout(go, 50); setTimeout(go, 300);
})();
</script>
"""
}

private String tipsArticleHtml(Map topic) {
    String rows = (topic.rows ?: []).collect { row ->
        "<div class='tip-row'><div>${row[0]}</div><div><div class='font-semibold'>${row[1]}</div><div class='tip-muted'>${row[2]}</div></div></div>"
    }.join("")
    def icons = [ok: "pi-check-circle", info: "pi-info-circle", warn: "pi-exclamation-triangle"]
    def tones = [ok: "green", info: "blue", warn: "amber"]
    String box = topic.note ? "<div class='tip-box tip-t-${tones[topic.note[0]]}'><i class='pi ${icons[topic.note[0]]}' aria-hidden='true'></i><div>${topic.note[1]}</div></div>" : ""
    String more = topic.more ? "<details class='tip-more'><summary>More detail</summary><div>${topic.more}</div></details>" : ""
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
  .app-tips-article { float: right; width: 73%; border-left: 1px solid var(--surface-border, rgba(0,0,0,.12)); padding-left: 8px; box-sizing: border-box; }
  .app-tips-index > .mdl-grid, .app-tips-article > .mdl-grid { padding: 4px 0 !important; }
  .app-tips-index .mdl-cell:has(> style) { display: none; }
  .app-tip-card { border: 1px solid var(--surface-border, rgba(0,0,0,.12)); border-radius: 4px; overflow: hidden; }
  .app-tip-card-header { padding: 16px; background: var(--surface-ground, #fafafa); border-bottom: 1px solid var(--surface-border, rgba(0,0,0,.12)); }
  .app-tip-copy { padding: 16px; line-height: 1.55; overflow-wrap: anywhere; }
  .app-tip-copy p { margin: 0 0 16px; }
  .app-tip-copy p:last-child { margin-bottom: 0; }
  .tip-t-red   { background: rgba(211,47,47,.14); color: var(--hubitat-validation-color, #b42318); }
  .tip-t-green { background: rgba(34,160,69,.15); color: var(--hubitat-success-color, #1e7b34); }
  .tip-t-amber { background: rgba(224,138,0,.16); color: var(--hubitat-warning-color, #9a5b00); }
  .tip-t-gray  { background: rgba(128,128,128,.15); color: var(--text-color-secondary, #4b5563); }
  .tip-t-blue  { background: rgba(26,115,232,.14); color: var(--hubitat-link-color, #1a56c4); }
  .tip-pill { display: inline-block; font-size: 12px; font-weight: 600; padding: 2px 10px; border-radius: 999px; }
  .tip-muted { color: var(--text-color-secondary, #6b7280); }
  .tip-row { display: grid; grid-template-columns: 180px minmax(0, 1fr); gap: 16px; align-items: center; padding: 12px 0; border-top: 1px solid var(--surface-border, #e4e7ec); }
  .app-tip-copy > .tip-row:first-child { border-top: 0; padding-top: 0; }
  .tip-lbl { font-weight: 600; color: var(--hubitat-link-color, #1565c0); }
  .tip-num { display: inline-block; width: 28px; height: 28px; line-height: 28px; border-radius: 50%; text-align: center; font-weight: 600; background: rgba(26,115,232,.14); color: var(--hubitat-link-color, #1565c0); }
  .tip-box { display: flex; gap: 10px; align-items: center; border-radius: 6px; padding: 10px 14px; margin-top: 12px; }
  .tip-more { margin-top: 14px; }
  .tip-more summary { cursor: pointer; font-weight: 600; color: var(--hubitat-link-color, #1565c0); }
  .tip-more > div { padding-top: 10px; color: var(--text-color-secondary, #6b7280); }
  @media (max-width: 600px) { .tip-row { grid-template-columns: minmax(0, 1fr); gap: 4px; } }
  .app-tips-article button.hrefElem { background: var(--surface-card, #fff); box-shadow: none; border: 1px solid var(--surface-border, rgba(0,0,0,.12)); border-radius: 4px; font-family: inherit; }
  .app-tips-article button.hrefElem::before { color: var(--hubitat-link-color, #1565c0); }
  .form:has(> .app-tips-index) + fieldset,
  #formApp:has(.app-tips-index) #fieldsetAppButtons { clear: both; }
  @media (max-width: 1000px) {
    .app-tips-index, .app-tips-article { float: none; width: 100%; padding: 0; border-left: 0; }
  }
</style>
"""
}

private String tipsCardCss() {
    """
  button.hrefElem[name^='_action_href_tips'] {
    position: relative; background: var(--surface-card, #fff); border: 1px solid var(--surface-border, rgba(0,0,0,.12));
    border-radius: 4px; box-shadow: none; color: var(--text-color, rgba(0,0,0,.87)); min-height: 56px;
    font-family: inherit; font-size: 16px; font-weight: 500; line-height: 1.4; padding: 8px 28px 8px 46px;
  }
  button.hrefElem[name^='_action_href_tips'] > span:first-child { color: var(--hubitat-link-color, #1565c0); font-weight: 600; font-size: 16px !important; }
  button.hrefElem[name^='_action_href_tips'] > span.state-incomplete-text { color: var(--text-color-secondary, rgba(0,0,0,.6)); font-size: 14px; font-weight: 500; line-height: 1.4; }
  button.hrefElem[name^='_action_href_tips'] i.pi {
    position: absolute; left: 14px; top: 50%; transform: translateY(-50%); color: var(--hubitat-link-color, #1565c0); font-size: 20px;
  }
  button.hrefElem[name^='_action_href_tips']::before { color: var(--hubitat-link-color, #1565c0); }
"""
}

// ---------- UI template (HubitatAppUiTemplate, from Pentair IntelliCenter) ----------

private String statusBannerHtml(boolean ok, String title, String summary) {
    String tone = ok ? "p-message p-message-success app-message" : "p-message p-message-warn app-message"
    String icon = ok ? "pi pi-check-circle hub-text-success" : "fa-solid fa-exclamation-triangle hub-text-warning"
    """
<style>
  ${appPageSpacingCss()}
  ${tipsCardCss()}
  .app-main-support button.hrefElem[name^='_action_href_tips'] { min-height: 61.5px; padding-bottom: 13.5px; box-sizing: border-box; }
  #formApp .form > div:has(> h3:empty):has(+ .app-main-overview) { display: none; }
  #formApp .form > .app-main-overview { margin-bottom: 0.429rem !important; }
  .app-main-overview > .mdl-grid { padding-top: 0.286rem !important; padding-bottom: 0.286rem !important; }
  .app-main-overview .mdl-cell { margin-top: 0.286rem !important; margin-bottom: 0.286rem !important; min-width: 0; }
  .app-main-summary { overflow-wrap: anywhere; }
  .app-main-content > .mdl-grid:first-child > .mdl-cell:first-child { margin-top: 0.286rem !important; }
  .app-main-content { float: left; width: calc(62% - 8px); }
  .app-main-settings { float: right; width: 38%; border-left: 1px solid var(--surface-border, rgba(0,0,0,.12)); padding-left: 8px; box-sizing: border-box; }
  .app-main-content > .mdl-grid, .app-main-settings > .mdl-grid { padding: 4px 0 !important; }
  .app-main-support { clear: both; }
  @media (max-width: 1000px) {
    .app-main-content, .app-main-settings { float: none; width: 100%; border-left: 0; padding-left: 0; }
  }
  @media (max-width: 37.5rem) {
    .app-main-summary { flex-direction: column; align-items: flex-start !important; }
  }
</style>
<div class='app-main-summary flex align-items-center justify-content-between gap-3 ${tone} border-round p-3'>
  <div class='flex align-items-center gap-3 min-w-0'>
    <div class='flex-shrink-0'><i class='fa-solid fa-robot text-xl' aria-hidden='true'></i></div>
    <div class='min-w-0'>
      <div class='app-heading font-semibold'><i class='${icon} mr-2' aria-hidden='true'></i>${title}</div>
      <div class='text-color-secondary mt-1' style='font-size:14px;'>${summary}</div>
    </div>
  </div>
  <a href='/logs?tab=past&amp;appId=${app.id}' target='_blank' class='hub-text-link font-semibold white-space-nowrap no-underline'>
    View logs <i class='fa-regular fa-external-link'></i>
  </a>
</div>
"""
}

private String columnHeader(String title) {
    "<div class='app-heading font-semibold'>${title}</div>"
}

private String supportLinkHtml(String url, String iconClass, String title, String subtitle) {
    """
<a href='${url}' target='_blank' rel='noopener noreferrer'
   class='flex align-items-center gap-3 border-1 surface-border border-round px-3 py-2 text-color no-underline'>
  <i class='${iconClass} hub-text-link text-xl flex-shrink-0'></i>
  <span class='min-w-0 flex-1'>
    <span class='block hub-text-link font-semibold'>${title}</span>
    <span class='block text-color-secondary mt-1' style='font-size:14px;'>${subtitle}</span>
  </span>
  <i class='fa-regular fa-external-link hub-text-link flex-shrink-0'></i>
</a>
"""
}

private void versionFooterSection() {
    section {
        paragraph "<div class='text-center text-color-secondary text-xs mt-2'>${APP_NAME} v${APP_VERSION}</div>"
    }
}




private String countText(int count, String singular, String plural = null) {
    "${count} ${count == 1 ? singular : (plural ?: singular + 's')}"
}

private String loggingDetailsPopupHtml() {
    String current = currentLogLevel()
    String details = """
<div class='ic-dialog text-left text-color' style='max-width:520px;line-height:1.45;'>
  <div class='text-xl font-bold mb-1'>Logging levels</div>
  <div class='text-color-secondary text-base mb-3'>One setting for the app and every vacuum.</div>
  ${logLevelDetailHtml("Errors Only", "Warnings and errors only, such as a vacuum going offline or a command being rejected.", current)}
  ${logLevelDetailHtml("Normal", "Errors, plus connections, commands, state changes (cleaning, returning, charged) and vacuums added or removed.", current)}
  ${logLevelDetailHtml("Full", "Everything, including every request to the vacuum. Use while troubleshooting. Turns off after 30 minutes.", current)}
</div>
"""
    String js = groovy.json.JsonOutput.toJson(details)
        .replace("&", "&amp;").replace("'", "&#39;").replace("<", "&lt;").replace(">", "&gt;")
    """
<a href='#' onclick='window.alertHubitat(${js}); return false;'
   class='flex align-items-center justify-content-between gap-3 surface-ground border-1 surface-border border-round px-3 py-2 h-full text-color no-underline'>
  <span>
    <span class='block font-semibold'>Logging details</span>
    <span class='block text-color-secondary mt-1' style='font-size:14px;'>What each level records</span>
  </span>
  <i class='pi pi-chevron-right hub-text-link'></i>
</a>
"""
}

private String logLevelDetailHtml(String name, String description, String current) {
    String badge = name == current ? "<span class='hub-text-success text-xs font-bold'>Current</span>" : ""
    String tone = name == "Errors Only" ? "p-tag p-tag-danger" :
        name == "Full" ? "p-tag p-tag-warning" : "p-tag p-tag-info"
    """
<div class='border-1 surface-border border-round px-3 py-2 mb-2'>
  <div class='flex align-items-center justify-content-between gap-3 mb-1'>
    <span class='${tone} border-round-xl px-2 py-1 text-xs font-bold'>${name}${name == "Errors Only" ? " (default)" : ""}</span>
    ${badge}
  </div>
  <div class='text-base text-color-secondary'>${description}</div>
</div>
"""
}

private String logLevelPill(String level) {
    def tones = ["Errors Only": "p-tag p-tag-danger", "Normal": "surface-ground text-color-secondary", "Full": "p-tag p-tag-warning"]
    "<span class='inline-block ${tones[level] ?: tones['Normal']} font-bold text-xs px-2 py-1 border-round-xl'>${level}</span>"
}

private String warningMessageHtml(String content, String extraClasses = "") {
    "<div class='p-message p-message-warn app-message flex align-items-center gap-2 ${extraClasses}'>" +
        "<div class='flex-shrink-0'><i class='fa-solid fa-exclamation-triangle text-xl' aria-hidden='true'></i></div>" +
        "<div class='min-w-0 flex-1'>${content}</div></div>"
}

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
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .hub-text-link { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .hub-text-success { color: var(--hubitat-success-color, #356700) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .hub-text-warning { color: var(--hubitat-warning-color, #8a5a00) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .hub-text-danger { color: var(--hubitat-validation-color, #b71c1c) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-links .hrefElem { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-links .hrefElem > .state-incomplete-text,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-links .hrefElem > .state-complete-text { color: var(--text-color-secondary, #616161); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button { background: var(--hubitat-control-background, rgba(158,158,158,.2)); color: var(--hubitat-control-text, #363636); border: 1px solid transparent; border-radius: 4px; box-shadow: 0 2px 2px rgba(0,0,0,.14); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button:enabled:hover { background: var(--hubitat-control-hover-background, #cacfdc); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button-primary,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button-primary:enabled:hover { background: var(--hubitat-brand-background, #81bc00); color: var(--hubitat-on-brand, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button-secondary { background: var(--surface-card, #fff); color: var(--hubitat-link-color, #1565c0); border-color: var(--hubitat-control-border, #b0bec5); box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button-danger,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button-danger:enabled:hover { background: var(--hubitat-danger-background, #d32f2f); color: var(--hubitat-on-danger, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button:enabled:active { box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button:disabled { background: var(--hubitat-control-background, #eee); color: var(--text-color-secondary, #616161); opacity: .6; cursor: not-allowed; box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-navigation .hrefElem { background: transparent; color: var(--hubitat-link-color, #1565c0) !important; border: 0; border-left: 3px solid transparent; border-radius: 0; box-shadow: none; padding: 12px; font-family: inherit; font-size: 16px; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-navigation .hrefElem::before { display: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-navigation .hrefElem:not(:disabled):not(:has(.app-ui-navigation-selected)):hover { background: var(--surface-hover, #f3f6fa); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-navigation .hrefElem:has(.app-ui-navigation-selected) { background: var(--hubitat-selection-background, #eaf2fc); border-left-color: var(--hubitat-link-color, #1565c0); font-weight: 600; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-navigation .hrefElem:disabled { opacity: .6; cursor: not-allowed; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) button.mdl-button.app-ui-button:focus-visible,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .ic-dialog) .app-ui-navigation .hrefElem:focus-visible { outline: 2px solid var(--hubitat-link-color, #1565c0); outline-offset: 2px; }
"""
}

private String tileSecondaryTextCss() {
    legacyLightThemeCss() + "#formApp .hrefElem > .state-incomplete-text, #formApp .hrefElem > .state-complete-text { font-size: 14px !important; }"
}
