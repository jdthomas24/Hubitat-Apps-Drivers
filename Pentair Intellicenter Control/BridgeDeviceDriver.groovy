/*
    Pentair IntelliCenter - Bridge Driver
    Copyright 2026 JDThomas. All Rights Reserved

    Notes:
     -Created by the app. Holds the WebSocket to the controller (ws://IP:6680, IC2 may use 6681) and
      creates the equipment devices under itself: Body (pool/spa), Pump, Chlorinator, Generic Component
      Switch (circuits, features, groups) and Generic Component Temperature Sensor (air, solar).
     -Startup reads each type with GetParamList (circuits, bodies, heaters, pumps, sensors, chlorinator),
      then RequestParamList subscribes to live NotifyList pushes. A light poll (default 30s) re-reads
      state in case a push is missed.
     -The controller answers a key it doesn't have with "": "<KEY>" (no WATTS on some pumps, no HTRLST),
      so numbers are parsed safely and blank keys dropped. CIRCGRP queries return junk; groups already
      arrive in the CIRCUIT list as GRPxx. Internal circuits (X00xx, _xxxx) are skipped.
     -Body circuits (pool, spa) are plain on/off copies of the Body switch, for Hubitat's Google Home app, which
      doesn't accept the Body devices. Named "X Switch", excluded until turned on in the Equipment page.
     -"X with heat" (kind "start", key heat_<body objnam>): optional switch, listed when a heater serves the body,
      excluded until turned on. While it exists, a plain On (Body or its Google switch) starts with heat source Off,
      written together with STATUS=ON so a rejected write starts nothing. Without it, On works as it always has.
      It's on when the body runs with a heat source selected. Updated only from a full body read: HEATER and MODE
      aren't in the live pushes, so a push or command triggers a read (rereadSoon). Off turns the body off.
     -1.9.1 devices ("X without heat", and "X Switch" under key heat_) keep working until turned off.
     -Catalog (objnam -> kind, name, subtype, type) lives in state, written only when it changes. It feeds
      the app's Equipment page and supplies OBJTYP for pushes that omit it.
     -Excluded objnams are never created. A device created once and later deleted from the Devices page
      is excluded automatically. On the first run after updating from 1.6.x, equipment with no device
      counts as deleted, so devices users removed before stay removed.
     -After a hub reboot (uptime under 5 min) the connect waits 3 min, so live pushes don't arrive while the hub is
      still starting up (1.7.1: a boot backlog dropped a parse at ~95s). Otherwise it connects right away.
     -Health: every message stamps lastRx in memory. An open socket with no data for max(3 polls, 3 min)
      reconnects (a half-open socket looks connected). Reconnect check every 2 min.
     -1.8.2 drop levels: back within 5 min is info (Normal) with the day's count, warn once at 5 min, error once
      at 30 min, back online after a warn or error logs at info. Wi-Fi/wireless bridges drop for seconds often.
     -Commands return true only when sent. Devices update only then, so a dropped command never shows a
      state that didn't happen; the controller's push confirms it within about a second.
     -Heat (method from the Home Assistant integration): a body's heat source is selected by writing HEATER
      (the heater's objnam) and MODE, never HTSRC (status only; newer IC2 firmware rejects it with 404). Solar Only /
      Solar Preferred are MODE 3/4 when the body has a solar heater; UltraTemp ETi (HCOMBO) is MODE 7-10 with
      HEATER=00000; Off is HEATER=00000 + MODE=1. Sources are built from the panel's own heater list (HEATER BODY
      lists the bodies it serves, but can be wrong, so what a body has selected counts too). HTMODE is activity (0 idle, >0 heating), shown as heaterMode Heating/Idle/Off.
      Set point and source go in one SetParamList; turning heat on from Off restores the last active set point
      (some firmware resets LOTMP while heat is off). Non-200 replies to a command are logged with what was sent.
     -Temperature units follow the hub's scale; values pass through as the controller reports them.
     -Log level comes from the app (setLogLevel) and is passed to the Body, Pump and Chlorinator.
      All log lines go up to the app's childLog().
*/

metadata {
    definition(name: "Pentair IntelliCenter Bridge", namespace: "intellicenter", author: "jdthomas24") {
        capability "Initialize"
        capability "Refresh"

        attribute "connectionStatus", "string"

        command "connect"
        command "disconnect"
        command "circuitOn",  [[name: "DNI*", type: "STRING", description: "Child device DNI"]]
        command "circuitOff", [[name: "DNI*", type: "STRING", description: "Child device DNI"]]
    }

    preferences {
        input "ipAddress",    "text",   title: "IntelliCenter IP address", description: "Set by the Pentair IntelliCenter app", required: true
        input "portNumber",   "number", title: "Port", description: "Set by the app. 6680, or 6681 on some IntelliCenter 2 systems", defaultValue: 6680
        input "pollInterval", "number", title: "Poll interval (seconds)", description: "Backup re-read of all equipment. Live changes arrive instantly either way.", defaultValue: 30
        input name: "helpInfo", type: "hidden", title: fmtHelpInfo()
    }
}

import groovy.transform.Field

@Field static final String VERSION     = "1.9.3"
@Field static final String COMM_LINK   = "https://community.hubitat.com/t/release-pentair-intellicenter-controller-beta/162876/31"
@Field static final String DONATE_LINK = "https://paypal.me/jdthomas24?locale.x=en_US&country.x=US"
@Field static final List LOG_LEVELS    = ["Errors Only", "Normal", "Full"]
@Field static final Map PREFIX = [body: "intellicenter-body-", pump: "intellicenter-pump-", circuit: "intellicenter-circuit-",
                                  sensor: "intellicenter-sensor-", chem: "intellicenter-chem-", start: "intellicenter-start-"]
@Field static final String NULL_OBJ = "00000"
@Field static final Map SOLAR_MODES = ["Solar Only": "3", "Solar Preferred": "4"]
@Field static final Map HCOMBO_MODES = ["Gas Only": "7", "Heat Pump Only": "8", "Hybrid": "9", "Dual": "10"]
// Per-device working data (last message time, expected close). Lost on a driver save, which is safe.
@Field static final long WARN_MS  = 300000L    // 5 min offline: warn
@Field static final long ERROR_MS = 1800000L   // 30 min offline: error
@Field static final java.util.concurrent.ConcurrentHashMap RUNTIME = new java.util.concurrent.ConcurrentHashMap()

String fmtHelpInfo() {
    String info     = "Pentair IntelliCenter v${VERSION}"
    String btnStyle = "style='font-size:14px;padding:4px 12px;border:2px solid Crimson;border-radius:6px;text-decoration:none;display:inline-block;margin:4px;'"
    String commLink = "<a ${btnStyle} href='${COMM_LINK}' target='_blank'>💬 Community<br><div style='font-size:11px;'>${info}</div></a>"
    String payLink  = "<a ${btnStyle} href='${DONATE_LINK}' target='_blank'>☕ Buy Me a Coffee<br><div style='font-size:11px;'>Support Development</div></a>"
    return "<div style='text-align:center;padding:8px 0;'>${commLink}${payLink}</div>"
}

private Map mem() {
    String k = device.id.toString()
    Map m = RUNTIME.get(k) as Map
    if (m == null) { m = new java.util.concurrent.ConcurrentHashMap(); RUNTIME.put(k, m) }
    return m
}

// ============================================================
// Lifecycle
// ============================================================

def installed() { initialize() }

def updated() {
    ["debugMode", "endpointBase"].each { device.removeSetting(it) }
    initialize()
}

def initialize() {
    ["msgBuffer", "objectMap", "pendingCmds", "lastPollTime", "htsrcIds", "srcIds", "coldStart"].each { state.remove(it) }
    migrate()
    unschedule()
    schedule("0 0/2 * * * ?", "reconnectIfNeeded")
    schedule("30 * * * * ?", "healthCheck")
    long up = hubUptime()
    if (up >= 0 && up < 300) {
        mem().waitUntil = now() + 180000L
        state.connected = false
        setStatus("Waiting for hub startup")
        logN "hub just started, connecting in 3 minutes"
        runIn(180, "bootConnect")
    } else connect()
}

def bootConnect() { mem().remove("waitUntil"); if (!state.connected) connect() }   // Refresh may have connected already

private boolean bootWait() { Long w = mem().waitUntil as Long; return w != null && now() < w }

private long hubUptime() {
    try { return (location.hub.uptime ?: -1) as long } catch (e) { return -1L }
}

// First run of 1.7.0. On an existing install, equipment with no device was deleted by the user.
private void migrate() {
    if (state.known != null) return
    List kids = getChildDevices()*.deviceNetworkId
    state.known = kids.collect { objnamFromDni(it) }.findAll { it }
    if (kids) state.seeding = true
    if (state.excluded == null) state.excluded = []
}

// Jobs scheduled by 1.6.x run until the next Done or reboot; these hand them to 1.7.0.
def pollWatchdog() { initialize() }
def requestGroups() { requestBodies() }
def disableDebugLogging() { }

def refresh() {
    if (state.connected) requestEquipment() else connect()
}

// ============================================================
// Connection
// ============================================================

def connect() {
    if (!ipAddress) {
        logE "No IP address. Open the Pentair IntelliCenter app, enter it and tap Done."
        setStatus("Not Configured")
        return
    }
    String uri = "ws://${ipAddress}:${portNumber ?: 6680}"
    logF "connecting to ${uri}"
    mem().closing = true   // the previous socket's close is expected
    try { interfaces.webSocket.close() } catch (e) { }
    try {
        interfaces.webSocket.connect(uri)
    } catch (e) {
        markDown("connect failed: ${e.message}")
    }
}

def disconnect() {
    mem().closing = true
    unschedule("pollState")
    try { interfaces.webSocket.close() } catch (e) { }
    state.connected = false
    setStatus("Disconnected")
    logN "disconnected (Disconnect command)"
}

def webSocketStatus(String message) {
    logF "WebSocket ${message}"
    Map m = mem()
    if (message.startsWith("status: open")) {
        m.closing = false
        m.lastRx = now()
        state.connected = true
        setStatus("Connected")
        if (state.downSince != null) {
            int mins = ((now() - (state.downSince as long)) / 60000) as int
            if (state.downWarned) slog("info", "IntelliCenter back online after ${mins} min")
            else logN "IntelliCenter reconnected after a short drop (${m.downWhy ?: 'connection lost'}), ${ordinal(dropsToday())} today"
            state.remove("downSince")
            state.remove("downWarned")
            m.remove("downWhy")
        } else {
            logN "connected to ${ipAddress}"
        }
        runIn(1, "requestEquipment")
    } else if (message.contains("clos") || message.contains("failure") || message.contains("error")) {
        if (m.closing && message.contains("clos")) { m.closing = false; return }
        markDown(message)
    }
}

private void markDown(String why) {
    state.connected = false
    unschedule("pollState")
    setStatus("Disconnected")
    if (state.downSince == null) {
        state.downSince = now()
        mem().downWhy = shortWhy(why)
        countDrop()
        logF "connection lost (${why}), reconnecting"
    } else {
        logF "still offline: ${why}"
    }
}

def reconnectIfNeeded() {
    if (!state.connected && !bootWait()) {
        escalate()
        logF "reconnecting"
        connect()
    }
}

// Warn once at 5 minutes offline, error once at 30.
private void escalate() {
    if (state.downSince == null) return
    long down = now() - (state.downSince as long)
    int w = (state.downWarned ?: 0) as int
    String why = mem().downWhy ?: "connection lost"
    if (down >= ERROR_MS && w < 2) {
        state.downWarned = 2
        slog("error", "Can't reach the IntelliCenter for ${(down / 60000) as int} minutes (${why}). Check it has power and network. Still retrying every 2 minutes.")
    } else if (down >= WARN_MS && w < 1) {
        state.downWarned = 1
        logE "IntelliCenter offline for ${(down / 60000) as int} minutes (${why}). Still retrying every 2 minutes."
    }
}

private String shortWhy(String why) {
    String w = (why ?: "").toLowerCase()
    if (w.contains("pong")) return "no reply to ping"
    if (w.contains("timeout")) return "timeout"
    if (w.startsWith("no data")) return why
    return (why ?: "connection lost").replaceFirst(/^failure:\s*/, "").take(80)
}

// Drops today, in memory only (a driver save resets it).
private void countDrop() {
    Map m = mem()
    String day = new Date().format("yyyyMMdd", location.timeZone)
    if (m.dropDay != day) { m.dropDay = day; m.drops = 0 }
    m.drops = ((m.drops ?: 0) as int) + 1
}

private int dropsToday() {
    Map m = mem()
    return m.dropDay == new Date().format("yyyyMMdd", location.timeZone) ? ((m.drops ?: 1) as int) : 1
}

private String ordinal(int n) {
    int t = n % 100
    String suf = (t >= 11 && t <= 13) ? "th" : ["th", "st", "nd", "rd", "th", "th", "th", "th", "th", "th"][n % 10]
    return "${n}${suf}"
}

// Every minute: reconnect a silent socket, and restart the poll chain if it stopped.
def healthCheck() {
    if (!state.connected) return
    Map m = mem()
    if (m.lastRx == null) { m.lastRx = now(); return }   // memory cleared by a driver save
    long quietMs = now() - (m.lastRx as long)
    if (quietMs > Math.max(3 * pollSec(), 180) * 1000L) {
        markDown("no data for ${(quietMs / 1000) as int}s")
        connect()
        return
    }
    if (now() - ((m.lastPoll ?: 0L) as long) > 2 * pollSec() * 1000L) {
        logF "poll restarted"
        runIn(1, "pollState")
    }
}

private int pollSec() {
    Integer s = toInt(pollInterval)
    return (s && s >= 10) ? s : 30
}

private void setStatus(String v) {
    if (device.currentValue("connectionStatus") != v) sendEvent(name: "connectionStatus", value: v)
}

// ============================================================
// Poll
// ============================================================

def pollState() {
    if (!state.connected) return
    mem().lastPoll = now()
    logF "poll"
    sendCommand(query("CIRCUIT", ["OBJTYP", "SUBTYP", "SNAME", "STATUS", "FEATR"]))
    runIn(2, "pollBodies")
    runIn(pollSec(), "pollState")
}

def pollBodies() {
    if (!state.connected) return
    sendCommand(query("BODY", ["OBJTYP", "SUBTYP", "SNAME", "STATUS", "TEMP", "LOTMP", "HITMP", "HTMODE", "HTSRC", "HEATER", "MODE"]))
    runIn(2, "pollPumps")
}

def pollPumps() {
    if (!state.connected) return
    sendCommand(query("PUMP", ["OBJTYP", "SNAME", "STATUS", "RPM", "GPM", "WATTS"]))
    runIn(2, "pollSensors")
}

def pollSensors() {
    if (!state.connected) return
    sendCommand(query("SENSE", ["OBJTYP", "SUBTYP", "SNAME", "SOURCE"]))
    if (state.catalog?.any { k, v -> v.k == "chem" }) runIn(2, "pollChem")
}

def pollChem() {
    if (!state.connected) return
    sendCommand(query("CHEM", ["OBJTYP", "SUBTYP", "SNAME", "SALT", "PRIM", "SEC", "SUPER"]))
}

private Map query(String type, List keys, String objnam = "ALL") {
    Map q = [command: "GetParamList", objectList: [[objnam: objnam, keys: keys]]]
    if (type) q.condition = "OBJTYP=${type}"
    return q
}

// ============================================================
// Equipment scan
// ============================================================

def requestEquipment() {
    logF "reading equipment"
    sendCommand(query("CIRCUIT", ["OBJTYP", "SUBTYP", "SNAME", "STATUS", "FEATR"]))
    runIn(2, "requestHeaters")
}

def requestHeaters() {
    sendCommand(query("HEATER", ["OBJTYP", "SUBTYP", "SNAME", "BODY", "LISTORD"]))
    runIn(2, "requestBodies")
}

def requestBodies() {
    sendCommand(query("BODY", ["OBJTYP", "SUBTYP", "SNAME", "STATUS", "TEMP", "LOTMP", "HITMP", "HTMODE", "HTSRC", "HEATER", "MODE"]))
    runIn(2, "requestPumps")
}

def requestPumps() {
    sendCommand(query("PUMP", ["OBJTYP", "SNAME", "STATUS", "RPM", "GPM", "WATTS"]))
    runIn(2, "requestSensors")
}

def requestSensors() {
    sendCommand(query("SENSE", ["OBJTYP", "SUBTYP", "SNAME", "SOURCE"]))
    runIn(2, "requestChem")
}

def requestChem() {
    sendCommand(query("CHEM", ["OBJTYP", "SUBTYP", "SNAME", "SALT", "PRIM", "SEC", "SUPER"]))
    runIn(3, "subscribeToUpdates")
}

def subscribeToUpdates() {
    sendCommand([command: "RequestParamList", condition: "OBJTYP=CIRCUIT,BODY,PUMP,SENSE,CHEM",
                 objectList: [[objnam: "ALL", keys: ["STATUS", "TEMP", "RPM", "WATTS", "GPM", "SALT", "SOURCE",
                                                     "LOTMP", "HITMP", "HTMODE", "HTSRC", "PRIM", "SEC", "SUPER"]]]])
    if (state.seeding) {
        state.remove("seeding")
        logF "first equipment scan after update finished"
    }
    mem().lastPoll = now()
    runIn(pollSec(), "pollState")
    logN "equipment read, live updates on, backup poll every ${pollSec()}s"
}

// ============================================================
// Incoming data
// ============================================================

def parse(String message) {
    mem().lastRx = now()
    message = message?.trim()
    boolean full = lvl() >= 2
    if (!message?.startsWith("{")) { if (full) logF "non-JSON message: ${message.take(100)}"; return }
    if (full) logF "RX: ${message}"
    def json
    try {
        json = new groovy.json.JsonSlurper().parseText(message)
    } catch (e) {
        logE "unreadable message from IntelliCenter: ${message.take(100)}"
        return
    }
    switch (json?.command) {
        case "SendParamList":
        case "NotifyList":
            json.objectList?.each { obj -> apply(obj.objnam as String, obj.params as Map) }
            break
        case "WriteParamList":
            // Some IC2 firmware sends a single object instead of a list.
            json.objectList?.each { obj ->
                def changes = obj.changes
                if (changes == null) return
                (changes instanceof List ? changes : [changes]).each { c -> apply(obj.objnam as String, c?.params as Map) }
            }
            break
        case "SetParamList":
            String what = mem().sent?.remove(json.messageID) as String
            if (json.response?.toString() == "200") logF "command accepted${what ? ': ' + what : ''}"
            else logE "IntelliCenter rejected ${what ?: 'a command'} (response ${json.response}${json.description ? ', ' + json.description : ''})"
            break
        case "Error":
            logE "IntelliCenter error ${json.response}: ${json.description}"
            break
        default:
            logF "unhandled message: ${json?.command}"
    }
}

private void apply(String objnam, Map params) {
    if (!objnam || !params) return
    Map p = params.findAll { k, v -> k && !(v instanceof String && v == k) }   // drop unknown-key echoes
    if (!p) return
    String type = p.OBJTYP ?: state.catalog?.get(objnam)?.t
    try {
        switch (type) {
            case "CIRCUIT": processCircuit(objnam, p); break
            case "BODY":    processBody(objnam, p);    break
            case "PUMP":    processPump(objnam, p);    break
            case "SENSE":   processSensor(objnam, p);  break
            case "CHEM":    processChem(objnam, p);    break
            case "HEATER":  processHeater(objnam, p);  break
        }
    } catch (e) {
        logE "could not process ${objnam}: ${e.message}"
    }
}

// ============================================================
// Equipment
// ============================================================

private void processCircuit(String objnam, Map p) {
    if (!(objnam ==~ /C\d+|GRP\d+|CIRCGRP\d+|FTR\d+/)) return   // internal (X00xx, _xxxx, lowercase)
    String sub = p.SUBTYP ?: cat(objnam)?.s ?: ""
    String label = ((p.SNAME ?: cat(objnam)?.n ?: objnam) as String).trim()
    if (sub in ["POOL", "SPA"]) {   // for Google Home, not created until turned on
        label = label.replaceAll(/ (Switch|without heat)$/, "") + " Switch"
        def old = getChildDevice(PREFIX.circuit + objnam)
        if (!old && !cat(objnam)) exclude(objnam)
        if (old && old.displayName == cat(objnam)?.n && old.displayName != label) old.setLabel(label)
    }
    catalogPut(objnam, "circuit", label, sub, "CIRCUIT")
    if (p.STATUS == null) return
    def child = childFor("Generic Component Switch", "circuit", objnam, label, false)
    if (!child) return
    String sw = p.STATUS == "ON" ? "on" : "off"
    if (sendIf(child, "switch", sw)) logN "${label} turned ${sw}"
}

private void processBody(String objnam, Map p) {
    String sub = p.SUBTYP ?: cat(objnam)?.s ?: ""
    String label = ((p.SNAME ?: cat(objnam)?.n ?: objnam) as String).trim()
    catalogPut(objnam, "body", label, sub, "BODY")
    Map h = bodyHeat(objnam)
    boolean hChanged = false
    [st: p.STATUS, h: p.HEATER, m: p.MODE, a: p.HTMODE, x: p.HTSRC].each { k, v ->
        if (v != null && h[k] != v.toString()) { h[k] = v.toString(); hChanged = true }
    }
    if (hChanged) { Map all = (state.bodyHeat ?: [:]) as Map; all[objnam] = h; state.bodyHeat = all }
    noteHeaterUse(objnam, h)
    String src = currentSource(objnam, h)
    if (p.SNAME != null) startSwitches(objnam, label, sub, h, src)   // full read
    else if (hChanged) rereadSoon()
    def body = childFor("Pentair IntelliCenter Body", "body", objnam, label, false)
    if (!body) return
    String u = tempUnit()
    if (p.STATUS != null) {
        boolean on = p.STATUS == "ON"
        if (sendIf(body, "switch", on ? "on" : "off")) logN "${label} turned ${on ? 'on' : 'off'}"
        sendIf(body, "bodyStatus", on ? "On" : "Off")
    }
    Integer temp = toInt(p.TEMP)
    if (temp != null) sendIf(body, "temperature", temp, u)
    Integer lo = toInt(p.LOTMP)
    if (lo != null && sendIf(body, "heatingSetpoint", lo, u)) logN "${label} set point ${lo}${u}"
    Integer hi = toInt(p.HITMP)
    if (hi != null) sendIf(body, "maxSetTemp", hi, u)
    if (sendIf(body, "heatSource", src)) logN "${label} heat source ${src}"
    if (lo != null && src != "Off") rememberSetPoint(objnam, lo)
    sendIf(body, "heaterMode", heatingStatus(h, src))
    pushSources(body, objnam)
    // Pool and spa share the pump, so the pump shows the running body's water temperature.
    String status = p.STATUS ?: (body.currentValue("switch") == "on" ? "ON" : "OFF")
    if (temp != null && status == "ON") {
        getChildDevices().findAll { it.deviceNetworkId.startsWith(PREFIX.pump) }.each { pump ->
            if (sendIf(pump, "temperature", temp, u)) pump.debounceTile()
        }
    }
    logF "body ${label}: status=${p.STATUS} temp=${p.TEMP} setpoint=${p.LOTMP} heater=${p.HEATER} mode=${p.MODE} htmode=${p.HTMODE} htsrc=${p.HTSRC}"
    body.debounceTile()
}

private void processPump(String objnam, Map p) {
    String label = ((p.SNAME ?: cat(objnam)?.n ?: objnam) as String).trim()
    catalogPut(objnam, "pump", label, "", "PUMP")
    def pump = childFor("Pentair IntelliCenter Pump", "pump", objnam, label, false)
    if (!pump) return
    Integer rpm = toInt(p.RPM), watts = toInt(p.WATTS), gpm = toInt(p.GPM)
    boolean changed = false
    if (pump.currentValue("temperature") == null) {   // new pump: bodies were read before it existed
        def running = getChildDevices().find { it.deviceNetworkId.startsWith(PREFIX.body) && it.currentValue("switch") == "on" }
        Integer t = toInt(running?.currentValue("temperature"))
        if (t != null) changed |= sendIf(pump, "temperature", t, tempUnit())
    }
    if (rpm != null) changed |= sendIf(pump, "rpm", rpm, "RPM")
    if (watts != null) { changed |= sendIf(pump, "watts", watts, "W"); sendIf(pump, "power", watts, "W") }
    if (gpm != null && gpm > 0) changed |= sendIf(pump, "gpm", gpm, "GPM")
    logF "pump ${label}: rpm=${p.RPM} watts=${p.WATTS} gpm=${p.GPM}"
    if (changed) pump.debounceTile()
}

private void processSensor(String objnam, Map p) {
    String sub = p.SUBTYP ?: cat(objnam)?.s ?: ""
    if (sub in ["POOL", "SPA"]) return   // water temperature is on the Body device
    String label = ((p.SNAME ?: cat(objnam)?.n ?: objnam) as String).trim()
    catalogPut(objnam, "sensor", label, sub, "SENSE")
    Integer t = toInt(p.SOURCE)
    if (t == null) return
    def c = childFor("Generic Component Temperature Sensor", "sensor", objnam, label, true)
    if (c) sendIf(c, "temperature", t, tempUnit())
}

private void processChem(String objnam, Map p) {
    String sub = p.SUBTYP ?: cat(objnam)?.s ?: ""
    String label = ((p.SNAME ?: cat(objnam)?.n ?: "Chlorinator") as String).trim()
    catalogPut(objnam, "chem", label, sub, "CHEM")
    def c = childFor("Pentair IntelliCenter Chlorinator", "chem", objnam, label, false)
    if (!c) return
    Integer salt = toInt(p.SALT), prim = toInt(p.PRIM), sec = toInt(p.SEC)
    if (salt != null) sendIf(c, "saltLevel", salt, "ppm")
    if (prim != null) sendIf(c, "poolOutput", prim, "%")
    if (sec != null) sendIf(c, "spaOutput", sec, "%")
    if (p.SUPER != null) sendIf(c, "superChlorinate", p.SUPER == "ON" ? "on" : "off")
    logF "chlorinator ${label}: salt=${p.SALT} pool=${p.PRIM}% spa=${p.SEC}% super=${p.SUPER}"
}

// Heater catalog: objnam -> [n: name, s: subtype, b: bodies served, o: list order]. Read at each equipment scan.
private void processHeater(String objnam, Map p) {
    Map all = (state.heaters ?: [:]) as Map
    Map old = (all[objnam] ?: [:]) as Map
    Map e = [n: (p.SNAME ?: old.n ?: objnam).toString().trim(), s: (p.SUBTYP ?: old.s ?: "").toString().toUpperCase(),
             b: p.BODY != null ? p.BODY.toString().trim().split(/\s+/).findAll { it }.join(" ") : (old.b ?: ""),
             o: toInt(p.LISTORD) ?: old.o ?: 999]
    if (old.b != null && old.b != e.b && state.heaterUsers) {   // rewired on the panel: learn who uses it again
        Map u = state.heaterUsers as Map
        u.remove(objnam)
        state.heaterUsers = u
    }
    if (old != e) { all[objnam] = e; state.heaters = all }
    logF "heater ${objnam} = ${e.n} (${e.s}) serves ${e.b ?: 'no body'}"
    runIn(1, "refreshBodySources")
}

def refreshBodySources() {
    getChildDevices().findAll { it.deviceNetworkId.startsWith(PREFIX.body) }.each { body ->
        String objnam = objnamFromDni(body.deviceNetworkId)
        Map h = bodyHeat(objnam)
        String src = currentSource(objnam, h)
        sendIf(body, "heatSource", src)
        sendIf(body, "heaterMode", heatingStatus(h, src))
        pushSources(body, objnam)
    }
}

// ============================================================
// Heat sources
// ============================================================

private Map bodyHeat(String objnam) { new LinkedHashMap((state.bodyHeat?.get(objnam) ?: [:]) as Map) }

// Heaters a body uses, in the panel's list order: the ones whose BODY list names it, or that it has had selected.
// Some panels list the wrong body (one listed only the pool for a heater selected on the spa). When a body selects a
// heater that isn't listed for it, that heater's list isn't trusted, and only bodies that have selected it count.
// If the panel reports no BODY on any heater (older firmware), every heater counts for every body.
private List heatersFor(String bodyObj) {
    Map all = (state.heaters ?: [:]) as Map
    boolean noBodies = all && all.values().every { !it.b }
    sortHeaters(all.findAll { k, v ->
        List users = heaterUsers(k as String)
        if (noBodies || users.contains(bodyObj)) return true
        List listed = listedBodies(v as Map)
        return listed.contains(bodyObj) && listed.containsAll(users)
    })
}

// Every heater this body could be given. Commands use this, so a name that worked before still works.
private List heatersAllowed(String bodyObj) {
    Map all = (state.heaters ?: [:]) as Map
    Set ids = heatersFor(bodyObj).collect { it.id as String } as Set
    sortHeaters(all.findAll { k, v -> ids.contains(k as String) || listedBodies(v as Map).contains(bodyObj) })
}

private List sortHeaters(Map heaters) { heaters.collect { k, v -> [id: k] + (v as Map) }.sort { it.o as int } }
private List listedBodies(Map heater) { ((heater.b ?: "") as String).split(" ").findAll { it } as List }
private List heaterUsers(String heaterId) { (state.heaterUsers?.get(heaterId) ?: []) as List }

// Remembers that a body had this heater selected, so it still counts while the heat source is Off.
private void noteHeaterUse(String bodyObj, Map h) {
    [h.h, h.x].findAll { it && state.heaters?.containsKey(it) }.unique().each { id ->
        List users = heaterUsers(id as String)
        if (users.contains(bodyObj)) return
        Map all = (state.heaterUsers ?: [:]) as Map
        all[id as String] = users + bodyObj
        state.heaterUsers = all
    }
}

private boolean hasSolar(List hs) { hs.any { it.s == "SOLAR" } }
private boolean hasCombo(List hs) { hs.any { it.s == "HCOMBO" } }

// The choices this body really has, for the device page and the setHeatSource command.
List heatSourcesFor(String bodyObj) {
    List hs = heatersFor(bodyObj)
    List out = ["Off"]
    if (hasSolar(hs)) out += SOLAR_MODES.keySet() as List
    if (hasCombo(hs)) out += HCOMBO_MODES.keySet() as List
    hs.findAll { it.s != "HCOMBO" && !(it.n in out) }.each { out << it.n }
    return out
}

private void pushSources(body, String objnam) {
    if (!state.heaters) return
    String v = heatSourcesFor(objnam).join(", ")
    if (sendIf(body, "heatSources", v)) logN "${body.displayName} heat sources: ${v}"
}

// Same precedence as Home Assistant: a solar MODE, then the assigned standard heater, then an HCOMBO MODE, else Off.
private String currentSource(String bodyObj, Map h) {
    List hs = heatersFor(bodyObj)
    if (!state.heaters || h.h == null) {   // no heater list yet, or firmware without HEATER: show HTSRC as before
        if (h.x == null || h.x == NULL_OBJ) return "Off"
        return state.heaters?.get(h.x)?.n ?: state.heaterNames?.get(h.x) ?: h.x
    }
    if (hasSolar(hs)) { String sm = SOLAR_MODES.find { k, v -> v == h.m }?.key; if (sm) return sm }
    Map std = hs.find { it.id == h.h && it.s != "HCOMBO" }
    if (std) return std.n
    if (hasCombo(hs)) { String cm = HCOMBO_MODES.find { k, v -> v == h.m }?.key; if (cm) return cm }
    return "Off"
}

// HTMODE is what the body is doing right now, not what was picked.
private String heatingStatus(Map h, String src) {
    if (h.st == "OFF" || src == "Off") return "Off"
    if (h.a == null) return "Unknown"
    return (h.a ==~ /0+/) ? "Idle" : "Heating"
}

private void rememberSetPoint(String objnam, Integer t) {
    Map m = (state.lastSetPoint ?: [:]) as Map
    if (m[objnam] != t) { m[objnam] = t; state.lastSetPoint = m }
}

// Resolves a source name to the body params that select it. Also takes the 1.7.x names (Heater, Heat Pump,
// Heat Pump Preferred) so existing rules keep working.
private Map sourceParams(String bodyObj, String source) {
    List hs = heatersAllowed(bodyObj)
    if (source == "Off") return [HEATER: NULL_OBJ, MODE: "1"]
    if (SOLAR_MODES[source] && hasSolar(hs)) return [MODE: SOLAR_MODES[source]]
    if (HCOMBO_MODES[source] && hasCombo(hs)) return [MODE: HCOMBO_MODES[source], HEATER: NULL_OBJ]
    Map hit = hs.find { it.s != "HCOMBO" && it.n?.equalsIgnoreCase(source) }
    if (!hit && source in ["Heater"]) hit = hs.find { !(it.s in ["SOLAR", "HCOMBO", "ULTRA", "HTPMP"]) } ?: hs.find { !(it.s in ["SOLAR", "HCOMBO"]) }
    if (!hit && source in ["Heat Pump", "Heat Pump Preferred"]) hit = hs.find { it.s in ["ULTRA", "HTPMP"] }
    if (!hit && source in ["Heater", "Heat Pump", "Heat Pump Preferred"] && hasCombo(hs))
        return [MODE: source == "Heater" ? HCOMBO_MODES["Gas Only"] : HCOMBO_MODES["Heat Pump Only"], HEATER: NULL_OBJ]
    if (!hit) return null
    Map out = [HEATER: hit.id as String]
    if (hasSolar(hs)) out.MODE = "2"   // clears a solar MODE so it doesn't stay in charge
    return out
}

// ============================================================
// "Spa with heat"
// ============================================================

// Lists a body's switch for the Equipment page and sets it to what the body is doing.
private void startSwitches(String bodyObj, String name, String sub, Map h, String src) {
    boolean heaters = heatersFor(bodyObj) as boolean
    if (src != "Off") rememberHeater(bodyObj, src)
    boolean running = h.st == "ON"
    boolean hot = src != "Off"
    String heat = "heat_" + bodyObj, cold = "cold_" + bodyObj
    if (heaters) startSwitch(heat, name + " with heat", sub, h.st != null, running && hot)
    else if (getChildDevice(PREFIX.start + heat)) startSwitch(heat, name + " Switch", sub, h.st != null, running)   // from 1.9.1
    else catalogDrop(heat)
    if (getChildDevice(PREFIX.start + cold)) startSwitch(cold, name + " without heat", sub, h.st != null, running && !hot)   // from 1.9.1
    else catalogDrop(cold)
}

private void startSwitch(String id, String label, String sub, boolean known, boolean on) {
    String old = cat(id)?.n
    if (old == null && !getChildDevice(PREFIX.start + id)) exclude(id)   // off until someone turns it on
    catalogPut(id, "start", label, sub, "START")
    def child = childFor("Generic Component Switch", "start", id, label, false)
    if (!child) return
    if (old && old != label && child.displayName == old) child.setLabel(label)   // keeps a name the user gave it
    if (known && sendIf(child, "switch", on ? "on" : "off")) logN "${label} turned ${on ? 'on' : 'off'}"
}

private void rememberHeater(String bodyObj, String src) {
    Map m = (state.lastHeater ?: [:]) as Map
    if (m[bodyObj] != src) { m[bodyObj] = src; state.lastHeater = m }
}

private boolean setStart(String childDni, String status) {
    String id = objnamFromDni(childDni)
    String bodyObj = id.substring(5)
    String bodyDni = PREFIX.body + bodyObj
    if (status != "ON") return setBodyStatus(bodyDni, "OFF")
    if (id.startsWith("cold_")) { saveSource(bodyDni); return startCold(bodyObj) }
    return pickHeater(bodyObj, bodyDni) && setBodyStatus(bodyDni, "ON", true)
}

// A plain On means no heat while the body has its "with heat" switch. Already running: its heat is left alone.
private boolean startsCold(String bodyObj) {
    getChildDevice(PREFIX.start + "heat_" + bodyObj) && heatersFor(bodyObj) && bodyHeat(bodyObj).st != "ON"
}

private boolean startCold(String bodyObj) {
    String bodyDni = PREFIX.body + bodyObj
    boolean ok = setParam(bodyDni, [HEATER: NULL_OBJ, MODE: "1", STATUS: "ON"], "on, no heat")
    if (ok) {
        noteBody(bodyObj, bodyHeat(bodyObj).h == null ? [st: "ON"] : [st: "ON", h: NULL_OBJ, m: "1"])
        def body = getChildDevice(bodyDni)
        if (body) sendIf(body, "heatSource", "Off")
        rereadSoon()
    }
    return ok
}

// So Heat And Start can pick the same heater again.
private void saveSource(String bodyDni) {
    try { getChildDevice(bodyDni)?.rememberSource() } catch (e) { logF "could not save the heat source: ${e.message}" }
}

// What was just sent, so a quick second command doesn't act on the old state. The next read confirms it.
private void noteBody(String bodyObj, Map changes) {
    Map all = (state.bodyHeat ?: [:]) as Map
    all[bodyObj] = bodyHeat(bodyObj) + changes
    state.bodyHeat = all
}

// The body a pool/spa circuit runs: same subtype, then same name. Null when it isn't one or there's no clear match.
private String bodyOf(String objnam) {
    Map c = cat(objnam)
    if (c?.k != "circuit" || !(c.s in ["POOL", "SPA"])) return null
    Map same = getCatalog().findAll { k, v -> v.k == "body" && v.s == c.s }
    if (same.size() > 1) {
        String name = c.n.toString().replaceAll(/ Switch$/, "")
        same = same.findAll { k, v -> v.n == name }
    }
    return same.size() == 1 ? same.keySet().first().toString() : null
}

// For the app's Equipment page: body objnam -> off, run (no heater), cold or hot.
Map getBodyStates() {
    Map out = [:]
    getCatalog().findAll { k, v -> v.k == "body" }.each { k, v ->
        Map h = bodyHeat(k as String)
        if (h.st == null) return
        out[k] = h.st != "ON" ? "off" : currentSource(k as String, h) != "Off" ? "hot" : heatersFor(k as String) ? "cold" : "run"
    }
    return out
}

// Makes sure a heat source is selected: the current one, else the last one used, else the first on the panel.
private boolean pickHeater(String bodyObj, String bodyDni) {
    if (!heatersFor(bodyObj) || currentSource(bodyObj, bodyHeat(bodyObj)) != "Off") return true
    def body = getChildDevice(bodyDni)
    if (body?.currentValue("heatLock") == "locked") {
        logE "${body.displayName}: Heat Lock is on and its heat source is Off, so it wasn't started with heat"
        return false
    }
    List choices = heatSourcesFor(bodyObj) - "Off"
    String last = state.lastHeater?.get(bodyObj)
    String source = choices.contains(last) ? last : (choices.find { !it.startsWith("Solar") } ?: choices[0])
    return setBodyHeat(bodyDni, source, null)
}

// Reads the bodies again shortly, so the switches show the real state. Only when someone uses them.
private void rereadSoon() {
    if (getChildDevices().any { it.deviceNetworkId.startsWith(PREFIX.start) }) runIn(2, "rereadBodies")
}

def rereadBodies() {
    if (!state.connected) return
    sendCommand(query("BODY", ["OBJTYP", "SUBTYP", "SNAME", "STATUS", "TEMP", "LOTMP", "HITMP", "HTMODE", "HTSRC", "HEATER", "MODE"]))
}

// ============================================================
// Devices, catalog and exclusions
// ============================================================

private Map cat(String objnam) { state.catalog?.get(objnam) as Map }

private void catalogPut(String objnam, String kind, String name, String sub, String type) {
    Map c = (state.catalog ?: [:]) as Map
    Map e = [k: kind, n: name, s: sub ?: "", t: type]
    if (c[objnam] != e) { c[objnam] = e; state.catalog = c }
}

private void catalogDrop(String objnam) {
    Map c = (state.catalog ?: [:]) as Map
    if (c.containsKey(objnam)) { c.remove(objnam); state.catalog = c }
}

// Existing device, a new one, or null when excluded (by the user, or deleted from the Devices page).
private childFor(String driver, String kind, String objnam, String label, boolean isComponent) {
    migrate()   // first, so devices found below don't look like an already-migrated install
    String dni = PREFIX[kind] + objnam
    def child = getChildDevice(dni)
    if (child) { addKnown(objnam); return child }
    if ((state.excluded ?: []).contains(objnam)) return null
    if (state.seeding || (state.known ?: []).contains(objnam)) {
        exclude(objnam)
        logN "${label} was deleted from the Devices page, so it won't be recreated. Turn it back on in the app's Equipment page."
        return null
    }
    Map m = mem()
    Set failed = (m.failed ?: (m.failed = java.util.concurrent.ConcurrentHashMap.newKeySet())) as Set
    if (failed.contains(dni)) return null
    try {
        String ns = driver.startsWith("Pentair") ? "intellicenter" : "hubitat"
        child = addChildDevice(ns, driver, dni, [label: label, isComponent: isComponent])
        addKnown(objnam)
        logN "created ${label}"
        try { child.setLogLevel(state.logLevel ?: "Errors Only") } catch (e) { }
    } catch (e) {
        failed.add(dni)
        String why = "${e}".contains("UnknownDeviceType") ? "the ${driver} driver isn't installed (update with HPM)" : e.message
        logE "could not create ${label}: ${why}"
    }
    return child
}

private void addKnown(String objnam) {
    List k = (state.known ?: []) as List
    if (!k.contains(objnam)) state.known = k + objnam
}

private void exclude(String objnam) {
    List x = (state.excluded ?: []) as List
    if (!x.contains(objnam)) state.excluded = x + objnam
    state.known = ((state.known ?: []) as List) - objnam
}

// For the app's Equipment page.
Map getCatalog() { (state.catalog ?: [:]) as Map }
List getExcluded() { (state.excluded ?: []) as List }

// From the app's Equipment page: removes newly excluded devices, re-reads equipment to create re-included ones.
void setExcluded(List list) {
    List old = (state.excluded ?: []) as List
    List want = (list ?: []).collect { it.toString() }.unique()
    state.excluded = want
    state.known = ((state.known ?: []) as List) - (old - want) - (want - old)
    (want - old).each { objnam ->
        def child = getChildDevices().find { objnamFromDni(it.deviceNetworkId) == objnam }
        if (child) {
            String label = child.displayName
            try { deleteChildDevice(child.deviceNetworkId); logN "removed ${label} (turned off in Equipment)" }
            catch (e) { logE "could not remove ${label}: ${e.message}" }
        }
    }
    if ((old - want) && state.connected) runIn(1, "requestEquipment")
}

// ============================================================
// Commands (return true when sent)
// ============================================================

// keepHeat: heat was asked for (Heat And Start, or the "with heat" switch).
boolean setBodyStatus(String childDni, String status, Boolean keepHeat = false) {
    String bodyObj = objnamFromDni(childDni)
    if (status == "ON" && !keepHeat && startsCold(bodyObj)) return startCold(bodyObj)
    boolean ok = setParam(childDni, [STATUS: status], "status ${status}")
    if (ok) { noteBody(bodyObj, [st: status]); rereadSoon() }
    return ok
}

boolean setBodySetPoint(String childDni, Integer temp) {
    setParam(childDni, [LOTMP: temp.toString()], "set point ${temp}")
}

boolean setBodyHeatSource(String childDni, String source) { setBodyHeat(childDni, source, null) }

// Source and set point in one write. Turning heat on from Off with no set point restores the last active one.
boolean setBodyHeat(String childDni, String source, Integer temp) {
    String objnam = objnamFromDni(childDni)
    if (!state.heaters) { logE "heater list not read yet, try again in a minute (or Refresh the Bridge)"; return false }
    Map params = sourceParams(objnam, source)
    if (params == null) {
        logE "'${source}' isn't a heat source for ${getChildDevice(childDni)?.displayName ?: objnam}. Choices: ${heatSourcesFor(objnam).join(', ')}"
        return false
    }
    if (temp == null && source != "Off" && currentSource(objnam, bodyHeat(objnam)) == "Off") {
        Integer last = state.lastSetPoint?.get(objnam) as Integer
        if (last != null) temp = last
    }
    if (temp != null && source != "Off") params.LOTMP = temp.toString()
    String desc = params.collect { k, v -> "${k}=${v}" }.join(" ")
    boolean ok = setParam(childDni, params, "heat ${source}${params.LOTMP ? ' at ' + params.LOTMP : ''} (${desc})")
    if (ok) rereadSoon()
    return ok
}

boolean setPumpSpeed(String childDni, Integer rpm) {
    setParam(childDni, [RPM: rpm.toString()], "speed ${rpm} RPM")
}

boolean circuitOn(String childDni) { setCircuit(childDni, "ON") }
boolean circuitOff(String childDni) { setCircuit(childDni, "OFF") }

private boolean setCircuit(String childDni, String status) {
    if (childDni?.startsWith(PREFIX.chem)) {
        logE "turning the chlorinator on or off from Hubitat isn't supported"
        return false
    }
    if (childDni?.startsWith(PREFIX.start)) return setStart(childDni, status)
    String bodyObj = bodyOf(objnamFromDni(childDni))
    boolean cold = status == "ON" && bodyObj && startsCold(bodyObj)
    if (cold) saveSource(PREFIX.body + bodyObj)
    boolean ok = cold ? startCold(bodyObj) : setParam(childDni, [STATUS: status], status)
    if (ok && bodyObj && !cold) { noteBody(bodyObj, [st: status]); rereadSoon() }
    if (ok) getChildDevice(childDni)?.sendEvent(name: "switch", value: status == "ON" ? "on" : "off")
    return ok
}

private boolean setParam(String childDni, Map params, String what) {
    String objnam = objnamFromDni(childDni)
    if (!objnam) { logE "no equipment for ${childDni}"; return false }
    String name = getChildDevice(childDni)?.displayName ?: objnam
    boolean ok = sendCommand([command: "SetParamList", objectList: [[objnam: objnam, params: params]]], "${name}: ${what}")
    if (ok) logN "${name}: ${what}"
    return ok
}

def componentOn(child)  { circuitOn(child.deviceNetworkId) }
def componentOff(child) { circuitOff(child.deviceNetworkId) }

def componentRefresh(child) {
    String dni = child?.deviceNetworkId
    String objnam = dni ? objnamFromDni(dni) : null
    if (!objnam) return
    if (dni.startsWith(PREFIX.start)) { rereadBodies(); return }
    Map keys = [(PREFIX.sensor): ["SENSE", ["OBJTYP", "SUBTYP", "SNAME", "SOURCE"]],
                (PREFIX.body): ["BODY", ["OBJTYP", "SUBTYP", "SNAME", "STATUS", "TEMP", "LOTMP", "HITMP", "HTMODE", "HTSRC", "HEATER", "MODE"]],
                (PREFIX.pump): ["PUMP", ["OBJTYP", "SNAME", "STATUS", "RPM", "GPM", "WATTS"]],
                (PREFIX.circuit): ["CIRCUIT", ["OBJTYP", "SUBTYP", "SNAME", "STATUS", "FEATR"]],
                (PREFIX.chem): ["CHEM", ["OBJTYP", "SUBTYP", "SNAME", "SALT", "PRIM", "SEC", "SUPER"]]]
    def k = keys.find { pre, v -> dni.startsWith(pre) }?.value
    if (k) sendCommand(query(k[0] as String, k[1] as List, objnam))
}

private boolean sendCommand(Map payload, String what = null) {
    if (!state.connected) {
        logE "not connected to IntelliCenter, command not sent"
        return false
    }
    payload.messageID = UUID.randomUUID().toString()
    if (what) {   // remembered so a rejected reply can say what it was for
        Map sent = (mem().sent ?: new java.util.concurrent.ConcurrentHashMap()) as Map
        if (sent.size() > 20) sent.clear()
        sent[payload.messageID] = what
        mem().sent = sent
    }
    String json = groovy.json.JsonOutput.toJson(payload)
    logF "TX: ${json}"
    try {
        interfaces.webSocket.sendMessage(json)
        return true
    } catch (e) {
        markDown("send failed: ${e.message}")
        return false
    }
}

// ============================================================
// Helpers
// ============================================================

String objnamFromDni(String dni) {
    String pre = PREFIX.values().find { dni?.startsWith(it) }
    if (pre) return dni.substring(pre.length())
    int i = dni?.lastIndexOf("-") ?: -1
    return i > 0 ? dni.substring(i + 1) : null
}

private Integer toInt(v) {
    if (v == null) return null
    try { return new BigDecimal(v.toString().trim()).setScale(0, java.math.RoundingMode.HALF_UP).intValue() } catch (e) { return null }
}

private String tempUnit() { "°${location?.temperatureScale ?: 'F'}" }

// Sends only real changes; returns true when the value changed.
private boolean sendIf(dev, String name, value, String unit = null) {
    if (dev.currentValue(name)?.toString() == value?.toString()) return false
    Map e = [name: name, value: value]
    if (unit) e.unit = unit
    dev.sendEvent(e)
    return true
}

// ============================================================
// Logging (level comes from the app)
// ============================================================

void setLogLevel(String level) {
    state.logLevel = LOG_LEVELS.contains(level) ? level : "Errors Only"
    getChildDevices().each { try { it.setLogLevel(state.logLevel) } catch (e) { } }
}

// Body, Pump and Chlorinator log through here up to the app.
void childLog(String level, String source, String msg) {
    try { parent.childLog(level, source, msg) } catch (e) { localLog(level, "${source}: ${msg}") }
}

private int lvl() { LOG_LEVELS.indexOf(state.logLevel ?: "Errors Only") }
private void logE(String s) { slog("warn", s) }
private void logN(String s) { if (lvl() >= 1) slog("info", s) }
private void logF(String s) { if (lvl() >= 2) slog("debug", s) }

private void slog(String level, String msg) {
    try { parent.childLog(level, device.displayName, msg) } catch (e) { localLog(level, "${device.displayName}: ${msg}") }
}

private void localLog(String level, String line) {
    switch (level) {
        case "error": log.error line; break
        case "warn": log.warn line; break
        case "info": log.info line; break
        default: log.debug line
    }
}
