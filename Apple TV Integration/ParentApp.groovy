/*
    Apple TV Integration - Parent App
    Copyright 2026 Jason Thomas. All Rights Reserved

    Credits: protocol knowledge from the pyatv project (Pierre Ståhl, MIT).

    Notes:
     -Setup only. The Companion session, pairing crypto, wake/standby and power state live in
      the Apple TV driver (raw sockets only work in drivers). One child device per Apple TV.
     -Discovery: Bonjour _companion-link._tcp, kept to rpMd AppleTV* (iPhones, iPads, Macs are
      filtered out). DNI = "ATV-" + rpMRtID (permanent), so renames, stale Bonjour entries and
      IP changes never create duplicates. Names come from AirPlay /info (binary plist), cached
      in state.atvNames. Refresh clears the cache and re-registers the Bonjour listener.
     -Also listens on _raop._tcp (AirPlay audio, TXT am=AppleTV*), since the hub's Companion list can
      go stale and drop Apple TVs while RAOP still has them. A RAOP-only Apple TV is keyed "IP"+hex and
      paired like Add by IP (Companion port 49153). Listeners can't be restarted from an app.
     -The listener is left registered on uninstall, so a reinstall doesn't start from an empty list.
     -Add by IP: fallback when Bonjour is slow or blocked. /info confirms it's an Apple TV (model
      AppleTV*). Kept in state.manualTvs under key "IP"+hex IP until paired; on pairing the device's
      DNI moves to the permanent "ATV-" + identity (the same key Bonjour uses), so it never duplicates.
     -A Bonjour entry missing its TXT details (rpMd/rpMRtID, seen right after the listener starts) is
      checked through /info like Add by IP (result cached per IP in state.ipModels, cleared by Refresh)
      and keyed "IP"+hex until paired.
     -Full logging lists every raw Bonjour entry and why it was kept or skipped, on each Refresh.
     -Pairing: Pair creates the child (only on an explicit click) and starts pair-setup; the TV
      shows a PIN; Submit PIN finishes it. The child hands the keys back via
      componentPairingComplete(); they live in state.creds and children load them into memory.
     -Device names default to "Apple TV - <name>" (just <name> if it already says Apple TV) and are editable
      before pairing. Names set in Hubitat are never overwritten.
     -Addresses follow the permanent ID from pairing (creds atvId), not the DNI, so a TV whose DNI is still
      "ATV-IP..." follows IP changes too. Lookup: an edited address, then Bonjour by that ID, then any other
      Apple TV whose /info pi/psi matches it. Edit address (card button) takes IPv4 only, no DNS names.
      The page only moves a TV's address while it isn't connected.
     -Track current app (off by default) is pushed to every Apple TV device, which adds or removes its three
      hidden helper devices. Pushed again from the main page whenever it changes.
     -Buttons pause 1.5s (Pair) or 3s (Submit PIN) so the page redraws after the TV replies.
     -The PIN box submits on change, and a saved PIN is sent as soon as the page redraws, since a
      text box isn't always saved when a button is clicked right after typing (seen over remote access).
      It's sent at the top of mainPage, before any list is built, so the redraw shows the paired TV.
     -While a paired TV is in its first "connecting" step (a few seconds after pairing or startup), the
      main page refreshes itself every 3s. "reconnecting"/"offline" don't, so typing is never interrupted.
     -Log level is the only logging control. It's pushed to every Apple TV device, and each
      device sends its lines back to childLog(), so all logging appears under this app,
      labeled by device. Full turns itself off after 30 minutes.
     -UI follows HubitatAppUiTemplate (Reolink, UI design by gopher.ny). Dark mode uses the hub's theme
      classes (hub-text-*, app-ui-button*, app-ui-links/navigation, surface-*, p-message/p-tag) and var() tokens
      with fallbacks; legacyLightThemeCss() covers pre-2.5.3 firmware (pattern by vurvantsev, Reolink 1.6.13).
*/

import groovy.transform.Field

@Field static final String APP_NAME = "Apple TV Integration"
@Field static final String APP_VERSION = "1.2.7"
@Field static final String COMMUNITY_URL = "https://community.hubitat.com/t/166801"
@Field static final String COFFEE_URL = "https://www.paypal.com/paypalme/jdthomas24?locale.x=en_US&country.x=US"
@Field static final String DEFAULT_TIP_TOPIC = "start"
@Field static final List LOG_LEVELS = ["Errors Only", "Normal", "Full"]
@Field static final String SERVICE = "_companion-link._tcp"
@Field static final String RAOP = "_raop._tcp"
@Field static final Map MODELS = ["AppleTV5,3": "Apple TV HD", "AppleTV6,2": "Apple TV 4K (1st gen)",
                                  "AppleTV11,1": "Apple TV 4K (2nd gen)", "AppleTV14,1": "Apple TV 4K (3rd gen)"]

@Field static final String HUBITAT_PILL = "<span style='background:#1976d2;color:#fff;border-radius:8px;padding:1px 9px;font-size:0.75em;font-weight:bold'>HUBITAT</span>"
@Field static final String APPLETV_PILL = "<span style='background:#424242;color:#fff;border-radius:8px;padding:1px 9px;font-size:0.75em;font-weight:bold'>APPLE TV</span>"

definition(
    name: "Apple TV Integration",
    namespace: "jdthomas24",
    author: "Jason Thomas",
    description: "Local on/off and live power state for Apple TVs. No bridge, no extra hardware.",
    category: "Convenience",
    menu: "Integrations",
    singleInstance: true,
    installOnOpen: true,
    iconUrl: "",
    iconX2Url: "",
    importUrl: "https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Apple%20TV%20Integration/ParentApp.groovy"
)

preferences {
    page(name: "mainPage")
    page(name: "tipsPage")
}

def installed() { initialize() }

def updated() { initialize() }

def uninstalled() {
    getChildDevices().each {
        try { deleteChildDevice(it.deviceNetworkId) } catch (e) { logErr "failed to remove ${it.displayName} on uninstall: ${e.message}" }
    }
    // Listener stays registered: unregistering can leave a reinstall with an empty list until the TVs re-announce.
}

def initialize() {
    unsubscribe()
    subscribe(location, "systemStart", "systemStartHandler")
    startListener(true)
    pushLogLevel()
    pushTracking()
}

def systemStartHandler(evt) {
    startListener(true)
    runIn(60, "checkAfterRestart")   // boot connects can stall or lose their status; check each TV a minute in
}

def checkAfterRestart() {
    Map creds = state.creds ?: [:]
    getChildDevices().findAll { creds[it.deviceNetworkId] }.each {
        try { it.healthCheck() } catch (e) { }
        try { it.componentHelpersCheck() } catch (e) { }
    }
}

private void startListener(boolean force) {
    if (!force && state.listening && state.listeningRaop) return
    try {
        registerMDNSListener(SERVICE)
        state.listening = true
    } catch (e) {
        logErr "could not start Bonjour discovery: ${e.message}"
    }
    try {
        registerMDNSListener(RAOP)
        state.listeningRaop = true
    } catch (e) {
        logDbg "could not start AirPlay discovery: ${e.message}"
    }
}

private void pushTracking() {
    boolean on = settings.trackApps == true
    Map creds = state.creds ?: [:]
    getChildDevices().findAll { creds[it.deviceNetworkId] }.each { d ->
        try { d.componentSetTracking(on) } catch (e) { logErr "couldn't ${on ? 'start' : 'stop'} app tracking on ${d.displayName}: ${e.message}" }
    }
    state.pushedTracking = on
}

private String defaultLabel(String tvName) { tvName?.toLowerCase()?.contains("apple tv") ? tvName : "Apple TV - ${tvName}" }

private void pushLogLevel() {
    String level = currentLogLevel()
    getChildDevices().each { try { it.setLogLevel(level) } catch (e) { } }
    state.pushedLogLevel = level
}

// ============================================================================
// Logging
// ============================================================================

private String currentLogLevel() {
    return LOG_LEVELS.contains(logLevel) ? logLevel : "Errors Only"
}

private void logErr(String msg) { log.error "${APP_NAME}: ${msg}" }
private void logWarn(String msg) { log.warn "${APP_NAME}: ${msg}" }
private void logInfo(String msg) { if (currentLogLevel() != "Errors Only") log.info "${APP_NAME}: ${msg}" }
private void logDbg(String msg) { if (currentLogLevel() == "Full") log.debug "${APP_NAME}: ${msg}" }

// Called by every Apple TV device. Devices already filter by level.
void childLog(String level, String source, String msg) {
    String line = "${APP_NAME} [${source}]: ${msg}"
    switch (level) {
        case "error": log.error line; break
        case "warn": log.warn line; break
        case "info": log.info line; break
        default: log.debug line
    }
}

// Full logging reverts to Errors Only after 30 minutes.
private void armLogRevert() {
    if (currentLogLevel() == "Full") {
        if (!state.fullLogArmed) {
            runIn(1800, "revertLogLevel")
            state.fullLogArmed = true
        }
    } else {
        state.remove("fullLogArmed")
    }
}

void revertLogLevel() {
    state.remove("fullLogArmed")
    if (currentLogLevel() == "Full") {
        app.updateSetting("logLevel", [value: "Errors Only", type: "enum"])
        pushLogLevel()
        log.warn "${APP_NAME}: Full logging turned off after 30 minutes"
    }
}

// ============================================================================
// Discovery
// ============================================================================

private List discovered() {
    List raw
    try {
        def e = getMDNSEntries(SERVICE)
        raw = e == null ? [] : (e instanceof Map ? [e] : e as List)
    } catch (ex) {
        logDbg "Bonjour lookup failed: ${ex.message}"
        return []
    }
    boolean detail = state.logBonjourDetail
    state.remove("logBonjourDetail")
    Map byKey = [:]
    List probed = []
    raw.each { e ->
        String md = e?.rpMd?.toString()
        String id = e?.rpMRtID?.toString()
        String ip = e?.ip4Addresses?.toString()?.split(",")?.collect { it.trim() }?.find { it }
        Integer port = e?.port ? (e.port.toString() as Integer) : 49153
        String verdict
        if (!ip) {
            verdict = "skipped, no IPv4 address"
        } else if (md && !md.startsWith("AppleTV")) {
            verdict = "skipped, not an Apple TV"
        } else if (md && id) {
            String key = id.replaceAll("[^A-Za-z0-9]", "").toUpperCase()
            Map rec = byKey[key] ?: [key: key, model: md, host: hostName(e?.server?.toString()), addresses: []]
            if (!rec.addresses.any { it.ip == ip && it.port == port }) rec.addresses << [ip: ip, port: port]
            byKey[key] = rec
            verdict = "Apple TV"
        } else {
            String model = probeModel(ip)
            if (model?.startsWith("AppleTV")) {
                probed << [key: ipKey(ip), model: model, host: hostName(e?.server?.toString()), addresses: [[ip: ip, port: port]]]
                verdict = "Apple TV (no Bonjour details, confirmed by /info)"
            } else {
                verdict = "skipped, no Bonjour details and /info says ${model ?: 'no answer'}"
            }
        }
        if (detail) logDbg "Bonjour entry: ${e?.server ?: '?'} ${ip ?: ''}:${port} model=${md ?: 'none'} id=${id ? 'yes' : 'none'} -> ${verdict}"
    }
    List txtIps = byKey.values().collectMany { it.addresses*.ip }
    List recs = (byKey.values() as List) + probed.findAll { !(it.addresses[0].ip in txtIps) }.unique { it.key }
    List raop = raopRecords(detail == true).findAll { r -> !recs.any { it.addresses.any { a -> a.ip == r.addresses[0].ip } } }
    recs += raop
    String count = "${raw.size()}/${recs.size()}/${raop.size()}"
    if (detail || state.lastBonjourCount != count) {
        state.lastBonjourCount = count
        logDbg "Bonjour: ${raw.size()} Companion entr${raw.size() == 1 ? 'y' : 'ies'}, ${countText(recs.size(), 'Apple TV')}" +
            (raop ? " (${raop.size()} found only through AirPlay)" : "")
    }
    return recs
}

// Apple TVs from _raop._tcp (model in TXT "am"), keyed by IP like Add by IP.
private List raopRecords(boolean detail) {
    List raw
    try {
        def e = getMDNSEntries(RAOP)
        raw = e == null ? [] : (e instanceof Map ? [e] : e as List)
    } catch (ex) {
        logDbg "AirPlay lookup failed: ${ex.message}"
        return []
    }
    List out = []
    raw.each { e ->
        String md = e?.am?.toString()
        String ip = e?.ip4Addresses?.toString()?.split(",")?.collect { it.trim() }?.find { it }
        boolean atv = ip && md?.startsWith("AppleTV")
        if (detail) logDbg "AirPlay entry: ${e?.server ?: '?'} ${ip ?: ''} model=${md ?: 'none'} -> ${atv ? 'Apple TV' : 'skipped'}"
        if (atv && !out.any { it.addresses[0].ip == ip }) {
            out << [key: ipKey(ip), model: md, host: hostName(e?.server?.toString()), addresses: [[ip: ip, port: 49153]]]
        }
    }
    return out
}

private String ipKey(String ip) {
    "IP" + ip.split("\\.").collect { Integer.toHexString(it as int).padLeft(2, "0") }.join().toUpperCase()
}

// /info model for a Bonjour entry without TXT details, cached per IP until Refresh.
private String probeModel(String ip) {
    Map cache = state.ipModels ?: [:]
    if (cache.containsKey(ip)) return cache[ip] ?: null
    Map info = fetchInfo(ip)
    cache[ip] = info?.model ?: ""
    state.ipModels = cache
    if (info?.name && info.model?.startsWith("AppleTV")) {
        Map names = state.atvNames ?: [:]
        names[ipKey(ip)] = info.name
        state.atvNames = names
    }
    return info?.model
}

// Bonjour records plus Add by IP records, without showing the same Apple TV twice.
private List allRecords() {
    List found = discovered()
    List manual = manualRecords()
    List ipsInProgress = manual.findAll { getChildDevice("ATV-${it.key}") }.collect { it.addresses[0].ip }
    found = found.findAll { r -> !r.addresses.any { it.ip in ipsInProgress } }
    List foundIps = found.collectMany { it.addresses*.ip }
    return found + manual.findAll { !(it.addresses[0].ip in foundIps) }
}

private List manualRecords() {
    (state.manualTvs ?: [:]).values().collect { m ->
        [key: m.key, model: m.model, host: m.name, addresses: [[ip: m.ip, port: m.port as Integer]], manual: true]
    }
}

private Map findRecord(String key) { allRecords().find { it.key == key } }

private String hostName(String s) {
    String h = (s ?: "Apple TV").replaceAll(/\.local\.?$/, "").replaceAll(/-[0-9A-Fa-f]{12}$/, "")
    return h.replace("-", " ")
}

private String atvName(Map rec) {
    Map names = state.atvNames ?: [:]
    if (names[rec.key]) return names[rec.key]
    String n = fetchInfoName((rec.addresses.last() as Map).ip as String)
    if (n) { names[rec.key] = n; state.atvNames = names }
    return n ?: rec.host
}

private String modelName(String md) { MODELS[md] ?: md ?: "Apple TV" }

private String fetchInfoName(String ip) { fetchInfo(ip)?.name }

private Map fetchInfo(String ip) {
    Map out = null
    try {
        httpGet([uri: "http://${ip}:7000", path: "/info", contentType: "application/octet-stream",
                 headers: ["Accept": "*/*", "User-Agent": "AirPlay/550.10"], timeout: 4]) { resp ->
            byte[] body = toBytes(resp.data)
            if (body && body.length > 8 && new String(slice(body, 0, 8), "US-ASCII") == "bplist00") {
                def info = bplistParse(body)
                if (info instanceof Map) out = [name: info.name?.toString(), model: info.model?.toString(),
                                                ids: [info.psi, info.pi].findAll { it }.collect { it.toString().toUpperCase() }]
            }
        }
    } catch (e) {
        logDbg "could not read /info from ${ip}: ${e.message}"
    }
    return out
}

private void addByIp() {
    String raw = (settings.manualIp ?: "").toString().trim()
    def m = raw =~ /^(\d{1,3}(?:\.\d{1,3}){3})(?::(\d{1,5}))?$/
    if (!m.matches() || m.group(1).split("\\.").any { (it as int) > 255 }) {
        state.pageNote = "Enter the Apple TV's IP address, e.g. 192.168.1.120."
        return
    }
    String ip = m.group(1)
    Integer port = m.group(2) ? (m.group(2) as Integer) : 49153
    Map info = fetchInfo(ip)
    if (!info?.model?.startsWith("AppleTV")) {
        state.pageNote = info ? "${ip} answered, but it isn't an Apple TV (${info.model ?: 'unknown model'})." :
            "No Apple TV answered at ${ip} on port 7000. Check the address, that it's awake, its AirPlay access (Settings, AirPlay and HomeKit, Allow Access) and that no firewall blocks port 7000. See Tips, Apple TV not found."
        logInfo "Add by IP: ${state.pageNote}"
        return
    }
    String key = ipKey(ip)
    Map all = state.manualTvs ?: [:]
    all[key] = [key: key, ip: ip, port: port, model: info.model, name: info.name ?: ip]
    state.manualTvs = all
    Map names = state.atvNames ?: [:]
    names[key] = info.name ?: ip
    state.atvNames = names
    app.removeSetting("manualIp")
    logInfo "Add by IP: found '${info.name}' (${modelName(info.model)}) at ${ip}"
}

// ============================================================================
// Child interface
// ============================================================================

Map componentGetCredentials(String dni) { (state.creds ?: [:])[dni] as Map }

void componentPairingComplete(String dni, Map c) {
    def d = getChildDevice(dni)
    String target = dni
    if (dni.startsWith("ATV-IP")) {
        String permanent = "ATV-" + (c.atvId as String).replaceAll("[^A-Za-z0-9]", "").toUpperCase()
        Map manual = state.manualTvs ?: [:]
        manual.remove(dni - "ATV-")
        state.manualTvs = manual
        if (getChildDevice(permanent)) {
            logWarn "${d?.displayName ?: dni} is already paired as ${getChildDevice(permanent).displayName}. Keeping both; remove one."
        } else {
            try { d?.setDeviceNetworkId(permanent); target = permanent }
            catch (e) { logDbg "could not move ${dni} to ${permanent}: ${e.message}" }
        }
    }
    Map all = state.creds ?: [:]
    all[target] = c
    state.creds = all
    logInfo "${d?.displayName ?: target} paired with '${c.name}' (${modelName(c.model as String)})"
    if (settings.trackApps) try { d?.componentSetTracking(true) } catch (e) { logErr "couldn't start app tracking on ${d?.displayName}: ${e.message}" }
}

// Addresses to try for a paired TV, by its permanent ID from pairing (not the DNI): an edited address first,
// then Bonjour, then any other Apple TV whose /info identity matches (Companion list gone stale, RAOP-only).
List componentLookupAddress(String dni) {
    List out = []
    String edited = editedIp(dni)
    if (edited) out << [ip: edited, port: 49153]
    List found = allRecords()
    String pk = permKey(dni)
    Map rec = found.find { it.key == pk } ?: found.find { "ATV-${it.key}" == dni }
    if (rec) (rec.addresses as List).reverse().each { a -> if (!out.any { it.ip == a.ip }) out << a }
    if (!rec) {
        String id = ((state.creds ?: [:])[dni] as Map)?.atvId?.toString()?.toUpperCase()
        String current = getChildDevice(dni)?.getDataValue("ip")
        if (id) for (Map r in found) {
            String ip = (r.addresses.last() as Map).ip
            if (ip == current || out.any { it.ip == ip }) continue
            if (fetchInfo(ip)?.ids?.contains(id)) {
                logInfo "${getChildDevice(dni)?.displayName ?: dni} found at ${ip} by its pairing ID"
                out << [ip: ip, port: 49153]
                break
            }
        }
    }
    return out
}

// Bonjour key for a paired TV: its pairing ID, the same key Bonjour (rpMRtID) uses.
private String permKey(String dni) {
    String id = ((state.creds ?: [:])[dni] as Map)?.atvId?.toString()
    return id ? id.replaceAll("[^A-Za-z0-9]", "").toUpperCase() : dni - "ATV-"
}

private String editedIp(String dni) { ((state.editedIps ?: [:]) as Map)[dni] as String }

private void saveAddress(String key) {
    String dni = "ATV-${key}"
    def d = getChildDevice(dni)
    String ip = (settings["newIp_${key}"] ?: "").toString().trim()
    if (!d) { state.remove("editAddr"); return }
    if (!(ip ==~ /\d{1,3}(\.\d{1,3}){3}/) || ip.split("\\.").any { (it as int) > 255 }) {
        state.pageNote = "Enter the Apple TV's IP address, e.g. 192.168.1.120."
        return
    }
    Map info = fetchInfo(ip)
    if (!info?.model?.startsWith("AppleTV")) {
        state.pageNote = info ? "${ip} answered, but it isn't an Apple TV (${info.model ?: 'unknown model'})." :
            "No Apple TV answered at ${ip} on port 7000. Check the address, that it's awake, its AirPlay access (Settings, AirPlay and HomeKit, Allow Access) and that no firewall blocks port 7000. See Tips, Apple TV not found."
        return
    }
    // Not enforced: pair-verify on connect is the real identity check. Logged to confirm /info carries the pairing ID.
    String id = ((state.creds ?: [:])[dni] as Map)?.atvId?.toString()?.toUpperCase()
    logDbg "Edit address: /info ids ${info.ids} ${id && info.ids?.contains(id) ? 'include' : 'do not include'} the pairing ID"
    Map all = (state.editedIps ?: [:]) as Map
    all[dni] = ip
    state.editedIps = all
    app.removeSetting("newIp_${key}")
    state.remove("editAddr")
    d.componentSetAddress(ip, 49153)
    d.initialize()
    logInfo "${d.displayName} address set to ${ip}"
    pauseExecution(1500)
}

// ============================================================================
// Main page
// ============================================================================

def mainPage(params = null) {
    autoSubmitPins()
    startListener(false)
    armLogRevert()
    if (state.pushedLogLevel != currentLogLevel()) pushLogLevel()
    if (state.pushedTracking != (settings.trackApps == true)) pushTracking()
    List found = allRecords()
    Map creds = state.creds ?: [:]
    List paired = getChildDevices().findAll { creds[it.deviceNetworkId] }.sort { it.displayName }
    paired.each { d ->
        if (d.currentValue("connection") == "connected") return
        String pk = permKey(d.deviceNetworkId)
        Map rec = found.find { it.key == pk || "ATV-${it.key}" == d.deviceNetworkId }
        if (rec && !rec.addresses.any { it.ip == d.getDataValue("ip") } && !editedIp(d.deviceNetworkId)) {
            Map a = rec.addresses.last() as Map
            d.componentSetAddress(a.ip as String, a.port as Integer)
        }
    }
    List pairedIps = paired.collect { it.getDataValue("ip") }.findAll { it }
    // IP-keyed records (Add by IP, or Bonjour without details) for a TV already paired under its permanent ID
    List unpaired = found.findAll { r -> !creds["ATV-${r.key}"] && !(r.key.startsWith("IP") && r.addresses.any { it.ip in pairedIps }) }
        .sort { atvName(it) }
    Map banner = bannerState(paired, found, unpaired)
    boolean settling = paired.any { it.currentValue("connection") == "connecting" }

    Map pageOpts = [name: "mainPage", install: true, uninstall: true]
    if (settling) pageOpts.refreshInterval = 3

    dynamicPage(pageOpts) {
        section(sectionClass: "app-main-overview") {
            paragraph rawHtml: true, statusBannerHtml(banner.ok, banner.title, banner.summary)
            if (state.pageNote) {
                paragraph rawHtml: true, warningMessageHtml(state.pageNote)
                state.remove("pageNote")
            }
        }
        section(sectionClass: "app-ui-links app-main-content") {
            paragraph rawHtml: true, columnHeader("Apple TVs")
            if (!paired) {
                paragraph "<span class='text-color-secondary'>No Apple TVs paired yet. Pair one from the list below.</span>"
            }
            paired.each { d ->
                String key = d.deviceNetworkId - "ATV-"
                paragraph rawHtml: true, atvCardHtml(d)
                if (state.confirmRemove == key) {
                    paragraph rawHtml: true, warningMessageHtml("Remove <b>${d.displayName}</b>? Rules and dashboards that use it will stop working.")
                    input name: "confirmRemove_${key}", type: "button", title: "Yes, remove", width: 3,
                        inputClass: "app-ui-button app-ui-button-danger"
                    input name: "keepTv_${key}", type: "button", title: "Keep it", width: 3, inputClass: "app-ui-button"
                } else if (state.editAddr == key) {
                    input name: "newIp_${key}", type: "text", title: "New IP address", description: "e.g. 192.168.1.120",
                        defaultValue: d.getDataValue("ip") ?: "", required: false, width: 4
                    input name: "saveAddr_${key}", type: "button", title: "Save", width: 2, inputClass: "app-ui-button app-ui-button-primary"
                    input name: "cancelAddr_${key}", type: "button", title: "Cancel", width: 2, inputClass: "app-ui-button"
                } else {
                    input name: "editAddr_${key}", type: "button", title: "Edit address", width: 3, inputClass: "app-ui-button"
                    input name: "removeTv_${key}", type: "button", title: "Remove", width: 3, inputClass: "app-ui-button"
                }
                paragraph rawHtml: true, "<div class='atv-end'></div>"
            }
            paragraph rawHtml: true, columnHeader("Found on your network")
            if (!unpaired) {
                paragraph "<span class='text-color-secondary'>" + (found ? "Every Apple TV on your network is paired." :
                    "Searching. Waking an Apple TV with its remote makes it announce itself. Tap Refresh, or add it by IP below.") + "</span>"
            }
            unpaired.each { rec -> pairRow(rec) }
            input name: "refreshTvs", type: "button", title: "Refresh", width: 3, inputClass: "app-ui-button"
            input name: "manualIp", type: "text", title: "Not listed? Add by IP", description: "e.g. 192.168.1.120",
                required: false, width: 5
            input name: "addByIp", type: "button", title: "Add", width: 2, inputClass: "app-ui-button"
            if (paired) {
                paragraph "<span class='text-color-secondary' style='font-size:14px;'>Tap <b>Done</b> when finished. That's what finalizes the install.</span>"
            }
        }
        section(sectionClass: "app-ui-links app-main-settings") {
            paragraph rawHtml: true, columnHeader("Quick Settings")
            input "logLevel", "enum", title: "Log level", options: LOG_LEVELS,
                defaultValue: "Errors Only", submitOnChange: true, width: 12,
                style: "margin-left: 0.5em; margin-right: 0.5em; margin-top: 0; padding-right:0;"
            paragraph rawHtml: true, loggingDetailsPopupHtml()
            input "trackApps", "bool", title: "Track current app", defaultValue: false, submitOnChange: true, width: 12,
                description: "Shows which app is playing on each Apple TV (currentApp, playbackState, title). Adds three hidden helper devices per TV."
        }
        helpAndSupportSection()
        versionFooterSection()
    }
}

private void pairRow(Map rec) {
    String key = rec.key
    def child = getChildDevice("ATV-${key}")
    String tvName = atvName(rec)
    String stage = child?.componentPairingStage()
    String status = child?.componentPairingStatus()
    paragraph rawHtml: true, foundCardHtml(rec, tvName)
    if (stage == "PIN") {
        input name: "pin_${key}", type: "text", title: "PIN shown on the TV", required: false, width: 4, submitOnChange: true
        input name: "submitPin_${key}", type: "button", title: "Submit PIN", width: 3, inputClass: "app-ui-button app-ui-button-primary"
        input name: "cancelPair_${key}", type: "button", title: "Cancel", width: 3, inputClass: "app-ui-button"
    } else {
        input name: "tvName_${key}", type: "text", title: "Device name in Hubitat", defaultValue: child?.label ?: defaultLabel(tvName),
            required: false, width: 6
        input name: "pairTv_${key}", type: "button", title: stage == "FAILED" ? "Try Again" : "Pair", width: 3, inputClass: "app-ui-button app-ui-button-primary"
        if (child) input name: "cancelPair_${key}", type: "button", title: "Cancel", width: 3, inputClass: "app-ui-button"
        else if (rec.manual) input name: "forgetIp_${key}", type: "button", title: "Forget", width: 3, inputClass: "app-ui-button"
    }
    if (status && stage != "DONE") {
        paragraph rawHtml: true, stage == "FAILED" ? warningMessageHtml(status) :
            "<div class='hub-text-link' style='font-size:14px'><i class='pi pi-info-circle' style='margin-right:6px'></i>${status}</div>"
    }
    paragraph rawHtml: true, "<div class='atv-end'></div>"
}

// Green only when every paired Apple TV is connected.
private Map bannerState(List paired, List found, List unpaired) {
    if (!paired) {
        if (!found) return [ok: false, title: "Looking for Apple TVs", summary: "Nothing found yet. Give it a minute and tap Refresh. Tips &amp; Troubleshooting has the full walkthrough."]
        return [ok: false, title: "Ready to pair", summary: "${countText(found.size(), 'Apple TV')} found &middot; Pair one below to get started."]
    }
    int up = paired.count { it.currentValue("connection") == "connected" } as int
    int awake = paired.count { it.currentValue("switch") == "on" } as int
    String counts = "${countText(paired.size(), 'Apple TV')} &middot; ${up} connected &middot; ${awake} on" +
        (unpaired ? " &middot; ${unpaired.size()} not paired" : "")
    def offline = paired.findAll { it.currentValue("connection") in ["offline", "not paired"] }
    if (offline) {
        return [ok: false, title: "Apple TV offline", summary: "${counts} &middot; ${offline.collect { it.displayName }.join(', ')}. Check power and network (Tips, Offline or reconnecting)."]
    }
    if (up < paired.size()) {
        boolean settling = paired.any { it.currentValue("connection") == "connecting" }
        return [ok: false, title: "Connecting", summary: "${counts} &middot; " +
            (settling ? "This page updates on its own in a few seconds." : "Reload this page in a few seconds.")]
    }
    return [ok: true, title: "Integration ready", summary: counts]
}

private String atvCardHtml(d) {
    String conn = d.currentValue("connection") ?: "unknown"
    String power = d.currentValue("power") ?: "unknown"
    String cc = conn == "connected" ? "#2e9e5b" : conn in ["offline", "not paired"] ? "#c62828" : "#b26a00"
    String dot = "<span style='display:inline-block;width:8px;height:8px;border-radius:50%;margin-right:6px;background:${d.currentValue('switch') == 'on' ? 'var(--hubitat-success-color, #2e9e5b)' : 'var(--text-color-secondary, #bbb)'}'></span>"
    String sub = [d.getDataValue("appleTvName"), modelName(d.getDataValue("model")), d.getDataValue("ip")].findAll { it }.join(" &middot; ")
    StringBuilder card = new StringBuilder()
    card << "<div style='border:1px solid var(--surface-border, rgba(0,0,0,.12));border-radius:10px;padding:12px 14px;margin:4px 0 0;background:var(--surface-card, #fff)'>"
    card << "<div><a href='/device/edit/${d.id}' target='_blank' class='atv-link'>${dot}${d.displayName}" +
        "<i class='fa-regular fa-external-link' style='margin-left:5px;font-size:0.8em'></i></a>"
    card << "<span style='margin-left:8px;background:${cc};color:#fff;border-radius:10px;padding:1px 8px;font-size:0.8em;font-weight:bold'>${conn}</span>"
    card << "<span style='margin-left:6px;background:#455a64;color:#fff;border-radius:10px;padding:1px 8px;font-size:0.8em'>${power}</span></div>"
    card << "<div class='text-color-secondary' style='margin-top:6px;font-size:0.8em'>${sub}</div>"
    String np = d.currentValue("currentApp")
    if (settings.trackApps && np) {
        String st = d.currentValue("playbackState")
        card << "<div class='text-color-secondary' style='margin-top:4px;font-size:0.8em'>Current app: ${np == 'none' ? 'none' : np + (st ? ', ' + st : '')}</div>"
    }
    card << "</div>"
    return card.toString()
}

private String foundCardHtml(Map rec, String tvName) {
    String sub = [modelName(rec.model as String), (rec.addresses.last() as Map).ip].join(" &middot; ")
    String tag = rec.manual ? "<span style='margin-left:8px;background:#90a4ae;color:#fff;border-radius:10px;padding:1px 8px;font-size:0.8em'>Added by IP</span>" : ""
    return "<div style='border:1px dashed var(--surface-border, rgba(0,0,0,.12));border-radius:10px;padding:10px 14px;margin:4px 0 0'>" +
        "<b>${tvName}</b><span class='text-color-secondary' style='font-size:0.8em;margin-left:8px'>${sub}</span>${tag}</div>"
}

// ============================================================================
// Buttons
// ============================================================================

def appButtonHandler(String btn) {
    logDbg "button: ${btn}"
    if (btn == "refreshTvs") {
        state.atvNames = [:]
        state.remove("ipModels")
        state.logBonjourDetail = true
        try { registerMDNSListener(SERVICE); registerMDNSListener(RAOP) } catch (e) { logDbg "re-registering Bonjour: ${e.message}" }
        pauseExecution(1500)   // give announcements a moment before the page redraws
        return
    }
    if (btn == "addByIp") { addByIp(); return }
    if (btn.startsWith("forgetIp_")) {
        Map all = state.manualTvs ?: [:]
        all.remove(btn - "forgetIp_")
        state.manualTvs = all
        return
    }
    if (btn.startsWith("pairTv_")) { startPair(btn - "pairTv_"); return }
    if (btn.startsWith("submitPin_")) { submitPin(btn - "submitPin_"); return }
    if (btn.startsWith("cancelPair_")) { cancelPair(btn - "cancelPair_"); return }
    if (btn.startsWith("removeTv_")) { state.confirmRemove = btn - "removeTv_"; return }
    if (btn.startsWith("confirmRemove_")) { removeTv(btn - "confirmRemove_"); return }
    if (btn.startsWith("keepTv_")) { state.remove("confirmRemove"); return }
    if (btn.startsWith("editAddr_")) { state.editAddr = btn - "editAddr_"; state.remove("confirmRemove"); return }
    if (btn.startsWith("cancelAddr_")) { String k = btn - "cancelAddr_"; app.removeSetting("newIp_${k}"); state.remove("editAddr"); return }
    if (btn.startsWith("saveAddr_")) { saveAddress(btn - "saveAddr_"); return }
}

private void startPair(String key) {
    Map rec = findRecord(key)
    if (!rec) { state.pageNote = "That Apple TV isn't announcing itself right now. Tap Refresh, or add it by IP."; return }
    String dni = "ATV-${key}"
    String tvName = atvName(rec)
    String label = (settings["tvName_${key}"] ?: defaultLabel(tvName)).toString().trim()
    def child = getChildDevice(dni)
    if (!child) {
        try {
            child = addChildDevice("jdthomas24", "Apple TV", dni, [name: "Apple TV", label: label, isComponent: false])
        } catch (e) {
            String why = "${e}".contains("UnknownDeviceType") ?
                "The Apple TV driver isn't installed. Install it with HPM or add it in Drivers Code." : e.message
            state.pageNote = "Could not create ${label}: ${why}"
            logErr "could not create ${label}: ${why}"
            return
        }
    } else if (child.label != label) child.setLabel(label)
    child.setLogLevel(currentLogLevel())
    Map a = rec.addresses.last() as Map
    child.componentSetAddress(a.ip as String, a.port as Integer, rec.model as String, tvName)
    child.componentStartPairing()
    pauseExecution(1500)   // let the PIN request land before the page redraws
}

// A PIN saved by the box's submitOnChange is sent before the page builds its lists.
private void autoSubmitPins() {
    (settings.keySet().findAll { it.startsWith("pin_") } as List).each { String k ->
        String key = k - "pin_"
        if (pinDigits(key).length() >= 4 && getChildDevice("ATV-${key}")?.componentPairingStage() == "PIN") submitPin(key)
    }
}

private String pinDigits(String key) { (settings["pin_${key}"]?.toString() ?: "").replaceAll("[^0-9]", "") }

private void submitPin(String key) {
    def child = getChildDevice("ATV-${key}")
    if (!child) return
    String pin = pinDigits(key)
    if (!pin) {
        state.pageNote = "Type the PIN shown on the TV, then tap Submit PIN."
        logInfo "Submit PIN tapped with no PIN entered"
        return
    }
    app.removeSetting("pin_${key}")
    logDbg "submitting a ${pin.length()}-digit PIN"
    child.componentSubmitPin(pin)
    pauseExecution(3000)   // pairing finishes in about a second
}

private void cancelPair(String key) {
    String dni = "ATV-${key}"
    def child = getChildDevice(dni)
    if (!child) return
    child.componentCancelPairing()
    if (!componentGetCredentials(dni)) deleteChildDevice(dni)
}

private void removeTv(String key) {
    String dni = "ATV-${key}"
    def child = getChildDevice(dni)
    String label = child?.displayName ?: dni
    if (child) deleteChildDevice(dni)
    Map all = state.creds ?: [:]
    all.remove(dni)
    state.creds = all
    Map ed = (state.editedIps ?: [:]) as Map
    if (ed.remove(dni) != null) state.editedIps = ed
    app.removeSetting("tvName_${key}")
    state.remove("confirmRemove")
    logInfo "removed ${label}"
}

// ============================================================================
// Tips & Troubleshooting content. The README links here.
// ============================================================================

/**
 * intro: one line. rows: [left cell, heading, text]. note: [tone, text], the one takeaway.
 * more: fine print, folded.
 */
private List tipsTopics() {
    def lbl  = { String t -> "<span class='tip-lbl'>${t}</span>" }
    def num  = { n -> "<span class='tip-num'>${n}</span>" }
    def he   = { n -> "<span class='tip-num'>${n}</span> ${HUBITAT_PILL}" }
    def atv  = { n -> "<span class='tip-num'>${n}</span> ${APPLETV_PILL}" }
    def n4   = { List n -> n.collect { "<span class='tip-num'>${it}</span>" }.join(" ") }
    def pill = { String t, String tone -> "<span class='tip-pill tip-t-${tone}'>${t}</span>" }
    [
        // ---------- Getting started ----------
        [id: "start", label: "Before you begin", title: "Before you begin", group: "Getting started", icon: "pi-sitemap",
            intro: "Turn the Apple TV on or off, control playback, press Siri Remote buttons and open apps, all from Hubitat.",
            rows: [
                [lbl("Apple TV HD or 4K"), "On a current tvOS", "The 3rd generation and older won't work."],
                [lbl("Same network"), "As your Hubitat hub", "If yours is split into VLANs, you need an mDNS repeater."],
                [lbl("The TV turned on"), "You'll need to see a PIN", "It shows on the screen when you pair."],
                [HUBITAT_PILL, "Do this step in Hubitat", "This app, or a device page."],
                [APPLETV_PILL, "Do this step on the Apple TV", "In its Settings, on the TV."]
            ],
            note: ["info", "<b>HomePods and announcements</b> stay with Hubitat's built-in AirPlay integration."]],

        // ---------- Setup ----------
        [id: "pair", label: "1. Pair an Apple TV", title: "Pair an Apple TV", group: "Setup", icon: "pi-link",
            rows: [
                [he(1), "Look under Found on your network", "Nothing there? Give it a minute and tap <b>Refresh</b>."],
                [he(2), "Tap Pair", "You can change the <b>Device name in Hubitat</b> first."],
                [atv(3), "Read the 4-digit PIN on the TV", "It shows up within a few seconds."],
                [he(4), "Type it in and tap Submit PIN", "The Apple TV moves up to <b>Apple TVs</b> and connects."],
                [he(5), "Tap Done", "After you've paired all of them."]
            ],
            note: ["ok", "You only pair once. It survives hub reboots, Apple TV reboots and IP changes."],
            more: "<b>Why \"Apple TV - Living Room\"?</b> Lights and speakers are often named after the room too. The prefix keeps \"turn off Living Room\" from catching the Apple TV, and groups your Apple TVs together in device lists. " +
                "It's skipped when the name already says Apple TV, like \"Loft Apple TV\"."],
        [id: "cec", label: "2. Turn the TV on too", title: "Turn the TV on too (optional)", group: "Setup", icon: "pi-desktop",
            intro: "Waking the Apple TV can also wake the TV and switch it to the right input.",
            rows: [
                [atv(1), "Turn on Control TVs and Receivers", "Settings &rarr; Remotes and Devices."],
                [lbl("On your TV"), "Turn on HDMI-CEC, if it has the setting", "It's often under a brand name, like SimpLink (LG) or Anynet+ (Samsung)."]
            ]],

        // ---------- Using it ----------
        [id: "using", label: "Scenes and rules", title: "Use it in scenes and rules", group: "Using it", icon: "pi-play",
            intro: "Each Apple TV is a normal <b>Switch</b>, so it works in scenes, Rule Machine, dashboards and voice assistants.",
            rows: [
                [lbl("on"), "Wakes the Apple TV", "The TV too, if you did setup step 2."],
                [lbl("off"), "Puts it to sleep", "Does nothing if it's already asleep."],
                [lbl("switch"), "On or off", "On when it's awake or on the screensaver. Off when it's asleep."],
                [lbl("power"), "A little more detail", "asleep, screensaver or awake."],
                [lbl("connection"), "Whether Hubitat can reach it", "See Offline or reconnecting."],
                [lbl("launchApp"), "Opens an app", "Like Netflix or Plex. Pick <b>Other</b> to type in one that isn't listed."],
                [lbl("playback"), "Play, pause and skip", "Play/Pause, next, previous, or skip 10 seconds."]
            ],
            note: ["ok", "Someone uses the Siri Remote? Hubitat sees it right away, so your rules can react."],
            more: "<b>In a rule</b>, launchApp and playback are custom actions on the Apple TV device.<br><br>" +
                "<b>Other apps:</b> type the app's name, its bundle ID or an app link. The apps you have installed are listed in the device's State Variables. Links only open in apps that support them, and the Apple TV may ask you to confirm.<br><br>" +
                "<b>refresh</b> checks the power state now."],
        [id: "buttons", label: "Buttons and dashboards", title: "Dashboard buttons and Button Controller", group: "Using it", icon: "pi-th-large",
            intro: "Each Apple TV is also a 12-button device. Push a number and it presses that button on the Siri Remote.",
            rows: [
                [n4([1, 2, 3, 4]), "up, down, left, right", "Move around the screen."],
                [n4([5, 6]), "select, back", "Pick something, or go back."],
                [n4([7, 8]), "homeScreen, tvButton", "See Remote buttons for the difference."],
                [n4([9, 10]), "controlCenter, closeApp", "closeApp needs Track current app turned on."],
                [n4([11, 12]), "volumeUp, volumeDown", "Turn it up or down."]
            ],
            note: ["info", "<b>For a dashboard:</b> add the Apple TV as a <b>Button</b> tile and pick the button number."],
            more: "<b>In Button Controller or Rule Machine:</b> use a <b>custom action</b> on the Apple TV device. Pick <b>remoteButton</b> with a name, like <b>down</b>, or <b>push</b> with the number or the name.<br><br>" +
                "<b>push(down) fails?</b> The action is probably on a separate virtual button. Those only take numbers. Point it at the Apple TV device.<br><br>" +
                "<b>No double presses:</b> pressing a button here doesn't fire a pushed event on the Apple TV, so a rule can't set itself off."],
        [id: "track", label: "Track current app", title: "Track the current app", group: "Using it", icon: "pi-eye",
            intro: "Start movie night when Plex plays, or something else for Netflix. Turn on <b>Track current app</b> under Quick Settings. No new PIN needed.",
            rows: [
                [lbl("currentApp"), "The app's name", "Or none."],
                [lbl("playbackState"), "What it's doing", "playing, paused, stopped or idle."],
                [lbl("title, artist, duration"), "What's on", "When the app shares it. Some, like Netflix, don't."],
                [lbl("currentAppId"), "The app's ID", "Like com.plexapp.plex."]
            ],
            note: ["warn", "<b>In rules, check that playbackState is playing</b>, not just currentApp. Leaving an app only shows it as paused."],
            more: "<b>Why paused?</b> The Apple TV never says when it's on the Home Screen.<br><br>" +
                "<b>When it sleeps</b>, it clears to none and stopped. After it wakes or reconnects, it stays none until an app plays.<br><br>" +
                "<b>Three extra devices?</b> Each Apple TV gets three hidden helpers, like <b>Living Room control</b>, <b>event</b> and <b>data</b>. They hold the extra connections. Leave them out of dashboards and rules. Turning the setting off removes them."],
        [id: "remote", label: "Remote buttons", title: "Remote buttons and text", group: "Using it", icon: "pi-mobile",
            rows: [
                [lbl("homeScreen"), "Always goes to the Home Screen", "No matter what's on."],
                [lbl("tvButton"), "Presses the TV button", "Goes to the Home Screen or the Apple TV app, whichever your Apple TV is set to."],
                [lbl("controlCenter"), "Opens Control Center", "Same as holding the TV button."],
                [lbl("closeApp"), "Closes the app and goes home", "Needs <b>Track current app</b> turned on."],
                [lbl("Send Text"), "Types into a search box", "It has to be open on the TV already. <b>replace</b> clears it first, <b>add</b> adds to it."]
            ],
            note: ["ok", "<b>Not sure which to use in a rule?</b> <b>homeScreen</b> is the safe choice."],
            more: "<b>Change what the TV button does:</b> on the Apple TV, <b>Settings &rarr; Remotes and Devices &rarr; TV Button</b>.<br><br>" +
                "<b>App Switcher:</b> tvButton with <b>times</b> set to 2.<br><br>" +
                "<b>Short names:</b> home works for homeScreen, and tv for tvButton, if you type button names in a rule."],

        // ---------- Troubleshooting ----------
        [id: "notfound", label: "Apple TV not found", title: "Apple TV not found", group: "Troubleshooting", icon: "pi-search",
            intro: "A sleeping Apple TV can take a while to show up.",
            rows: [
                [atv(1), "Wake it with its remote", "Then tap <b>Refresh</b> in Hubitat."],
                [atv(2), "Still not there? Get its IP address", "Settings &rarr; Network."],
                [he(3), "Type it under Not listed? Add by IP", "Tap <b>Add</b>, then pair it the same way."]
            ],
            note: ["warn", "<b>Says \"No Apple TV answered\"?</b> On the Apple TV, open <b>Settings &rarr; AirPlay and HomeKit &rarr; Allow Access</b>. Pick <b>Everyone on the Same Network</b>, and turn <b>Require Password</b> off."],
            more: "<b>Still no answer?</b> Compare these with an Apple TV that works:<br>" +
                "&bull; AirPlay is on, and the Apple TV is up to date (<b>Settings &rarr; System &rarr; Software Updates</b>).<br>" +
                "&bull; The hub and the Apple TV are on the same subnet, or your router allows ports 7000 and 49153 between them. Firewalls and VLAN rules often allow ping but block these, so ping working doesn't prove it.<br>" +
                "&bull; Unplug the Apple TV for 30 seconds, then try again.<br><br>" +
                "<b>Quick test:</b> on a computer on the hub's network, open <b>http://&lt;Apple TV IP&gt;:7000/info</b> in a browser. A working Apple TV downloads a small file. If it times out, something is blocking it.<br><br>" +
                "<b>VLANs:</b> Bonjour has to reach the hub's network. Most routers call this an mDNS repeater or reflector.<br><br>" +
                "<b>Reserve its IP</b> in your router to keep it from changing."],
        [id: "pairing", label: "Pairing problems", title: "Pairing problems", group: "Troubleshooting", icon: "pi-exclamation-triangle",
            rows: [
                [lbl("No PIN on the TV"), "Wake it, then tap Pair again", "Also check that <b>Allow Access</b>, in its AirPlay settings, lets your network connect."],
                [lbl("Wrong PIN"), "Tap Try Again", "The TV shows a new PIN each time."],
                [lbl("Back off, try later"), "Wait a minute", "Too many tries in a row."],
                [lbl("No reply"), "Tap Try Again", "The PIN screen timed out. Enter it a little sooner."],
                [lbl("Pairs, but won't connect"), "Remove Hubitat on the Apple TV, then pair again", "The steps are under More detail."]
            ],
            more: "<b>Pairs, then won't connect, or keeps asking to pair</b><br>" +
                "&bull; On the Apple TV, open <b>Settings &rarr; Remotes and Devices &rarr; Remote App and Devices</b>.<br>" +
                "&bull; Hubitat should be listed. If there's an old Hubitat entry, remove it.<br>" +
                "&bull; In Hubitat, tap <b>Remove</b> on the main page, then pair it again.<br><br>" +
                "<b>Restrictions</b> can block pairing on some setups. On the Apple TV, turn them off while you pair: <b>Settings &rarr; General &rarr; Restrictions</b>."],
        [id: "offline", label: "Offline or reconnecting", title: "Offline or reconnecting", group: "Troubleshooting", icon: "pi-wifi",
            intro: "It reconnects by itself after reboots, network drops and IP changes.",
            rows: [
                [pill("connected", "green"), "Working", "Commands go through right away."],
                [pill("connecting", "gray") + " " + pill("reconnecting", "gray"), "Trying again", "Normal for a few seconds."],
                [pill("offline", "red"), "Several tries failed", "It keeps trying every 5 minutes, and the log says <b>back online</b> when it's back."],
                [pill("not paired", "red"), "The pairing is gone", "Tap <b>Remove</b> on the main page, then pair it again."]
            ],
            note: ["info", "<b>New IP and it won't come back?</b> Tap <b>Edit address</b> on its card, enter the new IP and tap <b>Save</b>. No new pairing needed."],
            more: "<b>IP changes:</b> it looks for the Apple TV by the ID saved when you paired, so it usually finds it without you.<br><br>" +
                "<b>Log says to pair again?</b> The pairing was removed on the Apple TV.<br><br>" +
                "<b>Apple TV 4K (1st gen) on Ethernet:</b> some of these drop off the network when they sleep. If yours does, try Wi-Fi, or wake it with an IR blaster or HDMI-CEC from the TV."],
        [id: "faq", label: "Common questions", title: "Common questions", group: "Troubleshooting", icon: "pi-question-circle",
            rows: [
                [lbl("The name in the Found list"), "Comes from the Apple TV", "Settings &rarr; General &rarr; About &rarr; Name. Your Hubitat name is separate and never overwritten."],
                [lbl("\"Hubitat\" on my Apple TV"), "That's the pairing", "It's under Settings &rarr; Remotes and Devices &rarr; Remote App and Devices. Removing it there unpairs the hub."],
                [lbl("iPads and Macs"), "Not listed on purpose", "Only Apple TVs show up."],
                [lbl("HomePods"), "Use Hubitat's AirPlay integration", "For audio and announcements."],
                [lbl("Which app is on?"), "Turn on Track current app", "<b>Last Launch From Hubitat</b>, in State Variables, shows the last app Hubitat opened either way."]
            ]],

        // ---------- Devices ----------
        [id: "removal", label: "Removing Apple TVs", title: "Remove Apple TVs safely", group: "Devices", icon: "pi-trash",
            rows: [
                [he(1), "Tap Remove on the main page", "This clears the saved pairing too."],
                [atv(2), "Remove Hubitat (optional)", "Settings &rarr; Remotes and Devices &rarr; Remote App and Devices."]
            ],
            note: ["warn", "Don't delete it from Hubitat's Devices page. That leaves the saved pairing behind."]],

        // ---------- Logging ----------
        [id: "logging", label: "Log levels", title: "Log levels", group: "Logging", icon: "pi-file",
            intro: "One setting on the main page covers the app and every Apple TV.",
            rows: [
                [logLevelPill("Errors Only"), "Only when something's wrong", "The default. Like an Apple TV going offline."],
                [logLevelPill("Normal"), "Errors, plus things worth knowing", "Connections, commands, power changes, and Apple TVs paired or removed."],
                [logLevelPill("Full"), "Everything", "Turns itself off after 30 minutes."]
            ],
            note: ["info", "It's all under <b>Apple TV Integration</b> on the Logs page. <b>View logs</b> in the banner takes you there."],
            more: "Each line is labeled by device, like <code>[Apple TV - Living Room]</code>."]
    ]
}

// ============================================================================
// UI template (HubitatAppUiTemplate, from Reolink v1.6.1)
// ============================================================================

private void helpAndSupportSection() {
    section(title: "<b>Help & Support</b>", sectionClass: "app-ui-links app-main-support") {
        href name: "tips", title: "<i class='pi pi-info-circle' aria-hidden='true'></i>Tips & Troubleshooting",
            page: "tipsPage", description: "Setup, scenes and troubleshooting", width: 4, style: "margin:8px;"
        paragraph rawHtml: true, supportLinkHtml(COMMUNITY_URL, "pi pi-comments",
            "Hubitat Community Thread", "Questions, feedback, and release notes"), width: 4
        paragraph rawHtml: true, supportLinkHtml(COFFEE_URL, "fa-solid fa-mug-hot",
            "Buy Me a Coffee", "Support development"), width: 4
    }
}

private void versionFooterSection() {
    section {
        paragraph "<div class='text-center text-color-secondary text-xs mt-2'>${APP_NAME} v${APP_VERSION}</div>"
    }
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

private String statusBannerHtml(boolean ok, String title, String summary) {
    String tone = ok ? "p-message p-message-success app-message" : "p-message p-message-warn app-message"
    String icon = ok ? "pi pi-check-circle hub-text-success" : "fa-solid fa-exclamation-triangle hub-text-warning"
    """
<style>
  ${appPageSpacingCss()}
  ${tipsCardCss()}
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
  a.atv-link { color: var(--hubitat-link-color, #1565c0); text-decoration: none; font-weight: 600; }
  a.atv-link:hover { text-decoration: underline; }
  .app-main-content :is([name*='removeTv_'],[name*='confirmRemove_'],[name*='keepTv_'],[name*='pairTv_'],[name*='submitPin_'],[name*='cancelPair_'],[name='refreshTvs'],
    [name*='editAddr_'],[name*='saveAddr_'],[name*='cancelAddr_'],[id*='editAddr_'],[id*='saveAddr_'],[id*='cancelAddr_'],
    [id*='removeTv_'],[id*='confirmRemove_'],[id*='keepTv_'],[id*='pairTv_'],[id*='submitPin_'],[id*='cancelPair_'],[id='refreshTvs']) {
    font-size: 13px !important; padding: 3px 12px !important; min-height: 0 !important; height: auto !important;
    line-height: 1.5 !important; margin: 2px 0 !important; box-shadow: none !important; border: 1px solid var(--hubitat-control-border, #d0d7de) !important;
    white-space: nowrap; }
  .atv-end { border-bottom: 1px solid var(--surface-border, rgba(0,0,0,.12)); margin: 4px 0 18px; }
  .app-main-support button.hrefElem[name^='_action_href_tips'] { height: 61.5px; padding-bottom: 13.5px; box-sizing: border-box; }
  @media (max-width: 1000px) {
    .app-main-content, .app-main-settings { float: none; width: 100%; border-left: 0; padding-left: 0; }
  }
  @media (max-width: 37.5rem) {
    .app-main-summary { flex-direction: column; align-items: flex-start !important; }
  }
</style>
<div class='app-main-summary flex align-items-center justify-content-between gap-3 ${tone} border-round p-3'>
  <div class='flex align-items-center gap-3 min-w-0'>
    <div class='flex-shrink-0'><i class='${icon} text-xl' aria-hidden='true'></i></div>
    <div class='min-w-0'>
      <div class='app-heading font-semibold'>${title}</div>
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

private String countText(int count, String singular, String plural = null) {
    "${count} ${count == 1 ? singular : (plural ?: singular + 's')}"
}

private String loggingDetailsPopupHtml() {
    String current = currentLogLevel()
    String details = """
<div class='atv-dialog text-left text-color' style='max-width:520px;line-height:1.45;'>
  <div class='text-xl font-bold mb-1'>Logging levels</div>
  <div class='text-color-secondary text-base mb-3'>One setting for the app and every Apple TV device.</div>
  ${logLevelDetailHtml("Errors Only", "Warnings and errors only, such as an Apple TV going offline.", current)}
  ${logLevelDetailHtml("Normal", "Errors, plus connections, commands, power changes, and Apple TVs paired or removed.", current)}
  ${logLevelDetailHtml("Full", "Everything, including protocol detail. Use while troubleshooting. Turns off after 30 minutes.", current)}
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

def tipsPage(params = null) {
    def topics = tipsTopics()
    def topic = topics.find { it.id == params?.topic } ?: topics.find { it.id == DEFAULT_TIP_TOPIC } ?: topics[0]
    int i = topics.indexOf(topic)
    def next = i + 1 < topics.size() ? topics[i + 1] : null
    dynamicPage(name: "tipsPage", title: "Tips & Troubleshooting") {
        section(sectionClass: "app-ui-links app-tips-index app-ui-navigation") {
            paragraph rawHtml: true, tipsStylesHtml()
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
            if (next) {
                href name: "nextTip", title: "<span class='hub-text-link'>${next.label}</span>",
                    description: "Next topic", page: "tipsPage", params: [topic: next.id], width: 12, style: "margin:8px;"
            }
        }
    }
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
  .app-tip-card { border: 1px solid var(--surface-border, rgba(0,0,0,.12)); border-radius: 4px; overflow: hidden; margin-bottom: 12px; }
  .app-tip-card-header { padding: 16px; background: var(--surface-ground, #f5f7fa); border-bottom: 1px solid var(--surface-border, rgba(0,0,0,.12)); }
  .app-tip-copy { padding: 16px; line-height: 1.55; overflow-wrap: anywhere; }
  .app-tip-copy p { margin: 0 0 16px; }
  .app-tip-copy p:last-child { margin-bottom: 0; }
  .app-tip-copy .app-message { margin-top: 12px; }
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
  #formApp:has(.app-tips-index) #fieldsetAppButtons { clear: both; }
  @media (max-width: 1000px) {
    .app-tips-index, .app-tips-article { float: none; width: 100%; padding: 0; border-left: 0; }
  }
</style>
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
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .hub-text-link { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .hub-text-success { color: var(--hubitat-success-color, #356700) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .hub-text-warning { color: var(--hubitat-warning-color, #8a5a00) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .hub-text-danger { color: var(--hubitat-validation-color, #b71c1c) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-links .hrefElem { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-links .hrefElem > .state-incomplete-text,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-links .hrefElem > .state-complete-text { color: var(--text-color-secondary, #616161); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button { background: var(--hubitat-control-background, rgba(158,158,158,.2)); color: var(--hubitat-control-text, #363636); border: 1px solid transparent; border-radius: 4px; box-shadow: 0 2px 2px rgba(0,0,0,.14); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button:enabled:hover { background: var(--hubitat-control-hover-background, #cacfdc); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button-primary,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button-primary:enabled:hover { background: var(--hubitat-brand-background, #81bc00); color: var(--hubitat-on-brand, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button-secondary { background: var(--surface-card, #fff); color: var(--hubitat-link-color, #1565c0); border-color: var(--hubitat-control-border, #b0bec5); box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button-danger,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button-danger:enabled:hover { background: var(--hubitat-danger-background, #d32f2f); color: var(--hubitat-on-danger, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button:enabled:active { box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button:disabled { background: var(--hubitat-control-background, #eee); color: var(--text-color-secondary, #616161); opacity: .6; cursor: not-allowed; box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-navigation .hrefElem { background: transparent; color: var(--hubitat-link-color, #1565c0) !important; border: 0; border-left: 3px solid transparent; border-radius: 0; box-shadow: none; padding: 12px; font-family: inherit; font-size: 16px; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-navigation .hrefElem::before { display: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-navigation .hrefElem:not(:disabled):not(:has(.app-ui-navigation-selected)):hover { background: var(--surface-hover, #f3f6fa); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-navigation .hrefElem:has(.app-ui-navigation-selected) { background: var(--hubitat-selection-background, #eaf2fc); border-left-color: var(--hubitat-link-color, #1565c0); font-weight: 600; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-navigation .hrefElem:disabled { opacity: .6; cursor: not-allowed; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) button.mdl-button.app-ui-button:focus-visible,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) :is(#formApp, .atv-dialog) .app-ui-navigation .hrefElem:focus-visible { outline: 2px solid var(--hubitat-link-color, #1565c0); outline-offset: 2px; }
"""
}

private String tileSecondaryTextCss() {
    legacyLightThemeCss() + "#formApp .hrefElem > .state-incomplete-text, #formApp .hrefElem > .state-complete-text { font-size: 14px !important; }"
}

private String tipsCardCss() {
    """
  button.hrefElem[name^='_action_href_tips'] {
    position: relative; background: var(--surface-card, #fff); border: 1px solid var(--surface-border, rgba(0,0,0,.12)); border-radius: 4px; box-shadow: none;
    color: var(--text-color, #333); height: 56px; font-family: inherit; font-size: 16px; font-weight: 500; line-height: 1.4;
    padding: 8px 28px 8px 46px;
  }
  button.hrefElem[name^='_action_href_tips'] > span:first-child { color: var(--hubitat-link-color, #1565c0); font-weight: 600; font-size: 16px !important; }
  button.hrefElem[name^='_action_href_tips'] > span.state-incomplete-text { color: var(--text-color-secondary, #757575); font-size: 14px; font-weight: 500; line-height: 1.4; }
  button.hrefElem[name^='_action_href_tips'] i.pi {
    position: absolute; left: 14px; top: 50%; transform: translateY(-50%); color: var(--hubitat-link-color, #1565c0); font-size: 20px;
  }
  button.hrefElem[name^='_action_href_tips']::before { color: var(--hubitat-link-color, #1565c0); }
"""
}

// ============================================================================
// AirPlay /info (binary plist), for Apple TV names before pairing
// ============================================================================

private byte[] toBytes(data) {
    if (data == null) return new byte[0]
    if (data instanceof byte[]) return (byte[]) data
    if (data instanceof String) return ((String) data).getBytes("ISO-8859-1")
    def out = new java.io.ByteArrayOutputStream()
    byte[] buf = new byte[4096]
    int n
    while ((n = data.read(buf)) > 0) out.write(buf, 0, n)
    return out.toByteArray()
}

private byte[] slice(byte[] b, int from, int to) {
    byte[] out = new byte[to - from]
    for (int i = from; i < to; i++) out[i - from] = b[i]
    return out
}

def bplistParse(byte[] d) {
    int n = d.length
    int offSize = d[n - 26] & 0xFF
    int refSize = d[n - 25] & 0xFF
    long count = bpUInt(d, n - 24, 8)
    long top = bpUInt(d, n - 16, 8)
    long tableOff = bpUInt(d, n - 8, 8)
    long[] offsets = new long[(int) count]
    for (int i = 0; i < count; i++) offsets[i] = bpUInt(d, (int) (tableOff + i * offSize), offSize)
    return bpObj(d, offsets, refSize, (int) top, 0)
}

private bpObj(byte[] d, long[] offsets, int refSize, int idx, int depth) {
    if (depth > 64) throw new IllegalStateException("plist nested too deeply")
    int p = (int) offsets[idx]
    int marker = d[p] & 0xFF
    int hi = marker >> 4, lo = marker & 0xF
    switch (hi) {
        case 0x0: return lo == 0x8 ? false : lo == 0x9 ? true : null
        case 0x1: return bpUInt(d, p + 1, 1 << lo)
        case 0x2: return lo == 2 ? (double) Float.intBitsToFloat((int) bpUInt(d, p + 1, 4)) : Double.longBitsToDouble(bpUInt(d, p + 1, 8))
        case 0x3: return Double.longBitsToDouble(bpUInt(d, p + 1, 8))
    }
    def (int len, int start) = bpLen(d, p, lo)
    switch (hi) {
        case 0x4: return slice(d, start, start + len)
        case 0x5: return new String(slice(d, start, start + len), "US-ASCII")
        case 0x6: return new String(slice(d, start, start + len * 2), "UTF-16BE")
        case 0x8: return bpUInt(d, p + 1, lo + 1)
        case 0xA:
            List l = []
            for (int i = 0; i < len; i++) l << bpObj(d, offsets, refSize, (int) bpUInt(d, start + i * refSize, refSize), depth + 1)
            return l
        case 0xD:
            Map m = [:]
            for (int i = 0; i < len; i++) {
                def k = bpObj(d, offsets, refSize, (int) bpUInt(d, start + i * refSize, refSize), depth + 1)
                m[k] = bpObj(d, offsets, refSize, (int) bpUInt(d, start + (len + i) * refSize, refSize), depth + 1)
            }
            return m
        default: return null
    }
}

private List bpLen(byte[] d, int p, int lo) {
    if (lo != 0xF) return [lo, p + 1]
    int size = 1 << ((d[p + 1] & 0xFF) & 0xF)
    return [(int) bpUInt(d, p + 2, size), p + 2 + size]
}

private long bpUInt(byte[] d, int p, int size) {
    long v = 0
    for (int i = 0; i < size; i++) v = (v << 8) | (d[p + i] & 0xFF)
    return v
}
