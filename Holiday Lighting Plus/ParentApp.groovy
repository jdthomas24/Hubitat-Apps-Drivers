/*
    Holiday Lighting Plus  v1.1.2
    Based on Holiday Lighting by Mike Bishop (https://github.com/MikeBishop/hubitat-holiday)
    Copyright (c) 2022 Mike Bishop. MIT License, see LICENSE in this folder.
    Changes copyright (c) 2026 jdthomas24, same license.

    Changes from the original:
    - Self-contained: color-tools library and color picker script are built in
    - Pick all RGB lights in one list
    - Optional restore of each light's prior state when the app releases it
    - Optional holiday switch (existing or created) that must be on for holiday lights to show
    - Holidays live inside the app, each on its own page, with its own times, lights and switches
*/
import groovy.transform.Field
import java.util.GregorianCalendar;
import java.time.*;
import java.time.format.DateTimeFormatter;
import static java.time.temporal.TemporalAdjusters.*;
import java.text.*;

definition (
    name: "Holiday Lighting Plus", namespace: "jdthomas24", author: "jdthomas24 (based on Holiday Lighting by Mike Bishop)",
    description: "Themed light shows on RGB lights on holidays, with light restore and an optional holiday switch",
    importUrl: "https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Holiday%20Lighting%20Plus/ParentApp.groovy",
    category: "Lighting",
    singleInstance: true,
    iconUrl: "",
    iconX2Url: ""
)

preferences {
    page(name: "mainPage")
    page(name: "holidayDefinitions")
    page(name: "pageImport")
    page(name: "holidayPage")
    page(name: "illuminationConfig")
    page(name: "advancedOptions")
    page(name: "tipsPage")
}

private void getIlluminationConfig(String prefix, Boolean allowOff) {
    def devices = lightDevices();
    def areLightsCT = devices*.hasCapability("ColorTemperature");
    def anyCT = areLightsCT.any{ a -> a };
    def anyNonCT = areLightsCT.any{ a -> !a };
    def options = [];
    def mode;
    if( allowOff ) {
        options.add(OFF);
    }
    if( anyCT ) {
        options.add(CT);
    }
    options.add(RGB);

    if( options.size() == 1 ) {
        mode = options[0];
        app.updateSetting("${prefix}IlluminationMode", options[0]);
    }
    else if (options.size() == 2 ) {
        def proxyKey = "${prefix}IlluminationModeProxy";
        mode = settings[proxyKey] ? options[1] : options[0];
        app.updateSetting("${prefix}IlluminationMode", mode);
        input proxyKey, "bool", defaultValue: false, submitOnChange: true,
            title: maybeBold(options[0], mode == options[0]) +
                " or " +
                maybeBold(options[1], mode == options[1])
    }
    else {
        mode = settings["${prefix}IlluminationMode"];
        input "${prefix}IlluminationMode", "enum", title: "Illumination Mode",
            options: options, submitOnChange: true, defaultValue: options[0],
            required: true
    }

    if( mode == CT ) {
        input "${prefix}ColorTemperature", "number", title: "Color temperature", width: 6, required: true, defaultValue: "2700"
        input "${prefix}Level", "number", title: "Brightness", width: 6, range: "1..100", required: true, defaultValue: "100"
        if( anyNonCT ) {
            paragraph "Note: Some lights do not support color temperature, so they will be turned off."
        }
    }
    else if( mode == RGB ) {
        input "${prefix}IlluminationColorName", "enum", title: "Color", options: colorOptions(WARM_COLORS + COOL_COLORS),
            submitOnChange: true, width: 6
        input "${prefix}IlluminationHex", "text", title: "Or a custom color (like #FFB070)", submitOnChange: true, width: 6
        paragraph rawHtml: true, swatchesHtml([illuminationColorMap(prefix)])
    }

}

// #region Pages

Map mainPage() {
    initialize();
    def installed = app.getInstallationState() == "COMPLETE";
    hIds().findAll{ hBlank(it) }.each{ hRemove(it) };
    state.remove("hEdit");
    state.remove("colorsOpen");
    def holidays = installed ? holidayList() : [];
    dynamicPage(name: "mainPage", title: "", install: true, uninstall: true) {
        section(sectionClass: "hlp-overview") {
            paragraph rawHtml: true, pageCss() + tipsCardCss() + overviewHtml(installed, holidays)
        }
        section(title: "<b>Lights</b>") {
            input "holidayLights", "capability.colorControl", title: "RGB lights", multiple: true,
                submitOnChange: true, width: 6
            input "switchesForHoliday", "capability.switch", title: "Also turn on during holidays",
                multiple: true, width: 6, submitOnChange: true
            input "powerUpDelay", "enum", title: "Wait after turning switches on, before setting colors", width: 6,
                options: POWER_DELAYS, defaultValue: DEFAULT_POWER_DELAY
            if( switchesForHoliday ) {
                input "powerEveryday", "bool", title: "These switches power the lights (keep them on for everyday lighting too)",
                    defaultValue: false, submitOnChange: true, width: 6
            }
            paragraph rawHtml: true, hintHtml("Use the wait when a switch powers the lights, so they're on before colors are sent. " +
                "Each holiday can use only some of the lights or other switches."), width: 6
            syncLightSlots();
        }
        section(title: "<b>Holidays</b>", sectionClass: "app-ui-links") {
            if( installed ) {
                def byId = holidays.collectEntries{ [(it.id): it] };
                (holidays*.id + (hIds().findAll{ hOn(it) } - holidays*.id)).each { id -> holidayHref(id, byId[id]) }
                href name: "addHoliday", page: "holidayPage", params: [id: "new", token: ((state.hNext ?: 1) as Integer).toString()], width: 4,
                    title: "<i class='fa-regular fa-plus mr-2' aria-hidden='true'></i>Add a holiday", description: "Built-in or your own"
            }
            else {
                paragraph rawHtml: true, messageHtml("info", "pi pi-info-circle",
                    "Tap <b>Done</b> once to save, then open the app again to add holidays.")
            }
            href name: "scheduleHref", page: "holidayDefinitions",
                title: "<i class='pi pi-clock mr-2' aria-hidden='true'></i>Holiday schedule",
                description: holidayScheduleSummary(), width: 12
        }
        def offIds = installed ? hIds().findAll{ !hOn(it) } : [];
        if( offIds ) {
            section(title: "<b>Turned off (${offIds.size()})</b>", sectionClass: "app-ui-links", hideable: true, hidden: true) {
                offIds.sort{ hName(it) ?: "" }.each { id -> holidayHref(id, null) }
            }
        }
        section(title: "<b>More</b>", sectionClass: "app-ui-links") {
            href name: "illuminationConfigHref", page: "illuminationConfig",
                title: "<i class='pi pi-sun mr-2' aria-hidden='true'></i>Everyday lighting",
                description: illuminationSummary(), width: 6
            href name: "advancedHref", page: "advancedOptions",
                title: "<i class='pi pi-sliders-h mr-2' aria-hidden='true'></i>Advanced",
                description: advancedSummary(), width: 6
        }
        section(title: "<b>Help & Support</b>", sectionClass: "app-ui-links hlp-support") {
            href name: "tips", title: "<i class='pi pi-info-circle' aria-hidden='true'></i>Tips & Troubleshooting",
                page: "tipsPage", description: "How it works and what to check", width: 4, style: "margin:8px;"
            href name: "tipsSetup", title: "<i class='pi pi-book' aria-hidden='true'></i>Setup guide",
                page: "tipsPage", params: [topic: "setup"], description: "Step by step, right here", width: 4, style: "margin:8px;"
            paragraph rawHtml: true, supportLinkHtml(PAYPAL_URL, "fa-solid fa-mug-hot", "Buy Me a Coffee", "Support development"), width: 4
        }
        section {
            paragraph rawHtml: true, "<div class='text-center text-color-secondary text-xs mt-2'>Holiday Lighting Plus v${APP_VERSION}</div>"
        }
    }
}

Map holidayDefinitions() {
    dynamicPage(name: "holidayDefinitions", title: "Holiday schedule") {
        section(title: "<b>Default times</b>") {
            paragraph rawHtml: true, pageCss() + hintHtml("New holidays start with these times (Sunset to 11:00 PM if not set). " +
                "Each holiday can change its own in step 2. If two holidays overlap, the shorter one wins.")
            timeRow("holiday", "Start", "From");
            timeRow("holiday", "Stop", "Until");
            modesToggle("holiday", "Also show during certain modes, any time of day");
        }
        section(title: "<b>Colors</b>") {
            input "frequency", "enum", title: "Default color change speed", options: FREQ_OPTIONS,
                defaultValue: DEFAULT_FREQ, width: 6
            paragraph rawHtml: true, hintHtml("How long each color stays for holidays that shuffle or step through colors. Each holiday can set its own in step 3."), width: 6
        }
        if( app.getInstallationState() == "COMPLETE" ) {
            section(title: "<b>Add holidays from a list</b>", sectionClass: "app-ui-links") {
                input "importSelected", "enum", title: "Lists", options: HOLIDAY_LISTS.keySet().toList(),
                    multiple: true, submitOnChange: true, width: 6
                if( importSelected ) {
                    href name: "importHref", page: "pageImport", width: 6,
                        title: "<i class='fa-regular fa-plus mr-2' aria-hidden='true'></i>Add them",
                        description: "They start turned off. Turn on the ones you want"
                }
            }
            if( hIds() ) {
                section(title: "<b>Turn holidays off or on</b>") {
                    paragraph rawHtml: true, hintHtml("Turned-off holidays stay in the app with their settings but don't show. " +
                        "They're grouped under Turned off on the main page.")
                    input "allOff", "button", width: 3, inputClass: "app-ui-button", title: "<i class='pi pi-power-off mr-2' aria-hidden='true'></i>Turn all off"
                    input "allOn", "button", width: 3, inputClass: "app-ui-button", title: "<i class='pi pi-check mr-2' aria-hidden='true'></i>Turn all on"
                    paragraph "", width: 6
                    def onOpts = hIds().findAll{ hOn(it) }.collectEntries{ [(it.toString()): hName(it) ?: "New holiday"] };
                    def offOpts = hIds().findAll{ !hOn(it) }.collectEntries{ [(it.toString()): hName(it) ?: "New holiday"] };
                    if( onOpts ) {
                        input "turnOffHolidays", "enum", title: "Turn off", options: onOpts, multiple: true, submitOnChange: true, width: 6
                        if( settings["turnOffHolidays"] ) {
                            input "turnOffSelected", "button", width: 6, inputClass: "app-ui-button",
                                title: "<i class='pi pi-power-off mr-2' aria-hidden='true'></i>Turn off ${countText(hList(settings["turnOffHolidays"]).size(), 'holiday')}"
                        }
                        else paragraph "", width: 6
                    }
                    if( offOpts ) {
                        input "turnOnHolidays", "enum", title: "Turn back on", options: offOpts, multiple: true, submitOnChange: true, width: 6
                        if( settings["turnOnHolidays"] ) {
                            input "turnOnSelected", "button", width: 6, inputClass: "app-ui-button",
                                title: "<i class='pi pi-check mr-2' aria-hidden='true'></i>Turn on ${countText(hList(settings["turnOnHolidays"]).size(), 'holiday')}"
                        }
                    }
                }
                section(title: "<b>Remove holidays</b>") {
                    input "removeHolidays", "enum", title: "Holidays to remove", multiple: true, submitOnChange: true, width: 6,
                        options: hIds().collectEntries{ [(it.toString()): hName(it) ?: "New holiday"] }
                    if( settings["removeHolidays"] ) {
                        input "removeSelected", "button", width: 6, inputClass: "app-ui-button",
                            title: "<i class='pi pi-trash mr-2' aria-hidden='true'></i>Remove ${countText(hList(settings["removeHolidays"]).size(), 'holiday')}"
                    }
                }
            }
        }
    }
}

// One holiday's settings. Opened from the main page; "new" adds one.
Map holidayPage(params) {
    if( params?.id == "new" ) {
        if( params.token?.toString() == ((state.hNext ?: 1) as Integer).toString() ) state.hEdit = hAdd();
    }
    else if( params?.id != null ) {
        if( state.hEdit?.toString() != params.id.toString() ) state.remove("colorsOpen");
        state.hEdit = params.id.toString() as Integer;
    }
    def id = holidayChild(state.hEdit);
    if( id == null ) {
        return dynamicPage(name: "holidayPage", title: "Holiday removed", nextPage: "mainPage") {
            section() {
                paragraph rawHtml: true, pageCss() + messageHtml("info", "pi pi-info-circle", "This holiday was removed. Tap Next to go back.")
            }
        }
    }
    def k = { String key -> hk(id, key) };
    def colors = hColorMaps(id);
    dynamicPage(name: "holidayPage", title: hName(id) ?: "New holiday", nextPage: "mainPage") {
        section() {
            paragraph rawHtml: true, pageCss() + hStatusHtml(id)
            input k("holidayUse"), "bool", title: "Use this holiday (off: it doesn't show and moves to Turned off)",
                defaultValue: true, submitOnChange: true
        }
        section(title: stepTitle(1, "Which holiday", "Pick the holiday or set a date")) {
            input k("holidayMode"), "enum", title: "Type", width: 3, submitOnChange: true, defaultValue: MODE_PRESET,
                options: [(MODE_PRESET): "Built-in holiday", (MODE_CUSTOM): "My own date"]
            if( hMode(id) == MODE_PRESET ) {
                input k("holidayPresetKey"), "enum", title: "Holiday (dates worked out every year)", options: presetOptions(), submitOnChange: true, width: 6
            }
            else {
                input k("holidayName"), "text", title: "Name", required: true, submitOnChange: true, width: 4
                input k("holidaySpan"), "bool", title: "Runs more than one day", defaultValue: false, submitOnChange: true, width: 4
                def span = hs(id, "holidaySpan") == true;
                (span ? ["Start", "End"] : ["End"]).each { date ->
                    paragraph rawHtml: true, "<div class='font-semibold mt-2'>${span ? "${date}s on" : "Falls on"}</div>"
                    hDateInputs(id, date);
                }
            }
            if( !hIsSpan(id) ) {
                input k("holidayDayBefore"), "bool", title: "Also show the evening before (like Christmas Eve)",
                    defaultValue: false, submitOnChange: true
            }
        }
        section(title: stepTitle(2, "When it shows", "The hours the lights are on")) {
            hTimeRow(id, "Start", "From");
            hTimeRow(id, "Stop", "Until");
        }
        section(title: stepTitle(3, "Colors", "Which colors, and how they change")) {
            def picked = (WARM_COLORS + COOL_COLORS).findAll{ hs(id, colorKey(it)) == true };
            def custom = hexList(hs(id, "holidayCustomColors"));
            if( !colors ) state.colorsOpen = true;     // stays open after the first pick, until Done
            def open = state.colorsOpen == true;
            if( colors ) {
                input "toggleColors", "button", width: 2, inputClass: "app-ui-button",
                    title: open ? "<i class='pi pi-check mr-2' aria-hidden='true'></i>Done" :
                        "<i class='pi pi-palette mr-2' aria-hidden='true'></i>Change colors"
            }
            paragraph rawHtml: true, pickedColorsHtml(picked, custom), width: colors ? 10 : 12
            if( open ) {
                (WARM_COLORS + COOL_COLORS).each { n ->
                    input k(colorKey(n)), "bool", title: colorTitleHtml(n, n in picked), width: 3, defaultValue: false, submitOnChange: true
                }
                input k("holidayCustomColors"), "text", title: "Custom colors (optional, like #FF8800, #00AAFF)",
                    submitOnChange: true, width: 6
            }
            def moving = (hs(id, "holidayRotation") ?: STATIC) != STATIC;
            input k("holidayRotation"), "enum", title: "Colors", width: 3, submitOnChange: true, defaultValue: STATIC,
                options: [(STATIC): "Stay the same", (RANDOM): "Shuffle", (SEQUENTIAL): "Step through in order"]
            if( moving ) {
                input k("holidayFrequency"), "enum", title: "Next color every", width: 3, submitOnChange: true,
                    options: [(FREQ_DEFAULT): "Default (${defaultFrequencyText()})"] + FREQ_OPTIONS.collectEntries{ [(it.key.toString()): it.value] },
                    defaultValue: FREQ_DEFAULT
                input k("holidayFade"), "enum", title: "Blend over", width: 3, submitOnChange: true,
                    options: FADE_OPTIONS, defaultValue: DEFAULT_FADE
            }
            input k("holidayAlignment"), "bool", title: "Different colors on different lights",
                width: 4, defaultValue: true, submitOnChange: true
            if( moving ) {
                input k("holidayStagger"), "bool", title: "Change one light at a time",
                    width: 4, defaultValue: false, submitOnChange: true
                paragraph rawHtml: true, hintHtml("Each color stays for <b>Next color every</b>, then blends into the next over <b>Blend over</b>. " +
                    "Bulbs that can't blend switch instantly.")
            }
        }
        section(title: stepTitle(4, "Lights & switches", "Which lights, and switches that power them")) {
            def choices = lightChoices();
            def some = hs(id, "holidayLightsMode") == "some";
            def ownSw = hs(id, "holidaySwitchMode") == "own";
            def appSwitches = appSwitchNames();
            input k("holidayLightsMode"), "enum", title: "Lights", width: 3, submitOnChange: true, defaultValue: "all",
                options: ["all": "All lights (${choices.size()})", "some": "Some lights"]
            if( some ) {
                input k("holidayLightIds"), "enum", title: "Which lights", options: choices, multiple: true,
                    submitOnChange: true, width: 3
            }
            input k("holidaySwitchMode"), "enum", title: "Also turn on", width: 5, submitOnChange: true, defaultValue: "app",
                options: ["app": appSwitches ? "App's switches (${appSwitches})" : "App's switches (none)",
                          "own": "Other switches", "none": "No switches"]
            if( ownSw ) {
                input k("holidaySwitches"), "capability.switch", title: "Which switches", multiple: true,
                    submitOnChange: true, width: 3
            }
            paragraph rawHtml: true, hintHtml("Lights it doesn't use are left alone. Switches turn on first so the lights have power.")
        }
        section(title: stepTitle(5, "Try it", "See it on your lights for a minute")) {
            input "hTest", "button", width: 4, title: "<i class='pi pi-play mr-2' aria-hidden='true'></i>Test for 60 seconds",
                inputClass: "app-ui-button app-ui-button-primary"
            paragraph rawHtml: true, state.testNote ?: hintHtml("Shows this holiday for a minute, then puts the lights and switches back the way they were, even with Restore lights off."), width: 8
            state.remove("testNote");
        }
        section(title: "<div style='${sectionRule()}'><b>${hMode(id) == MODE_PRESET ? "Rename or remove" : "Remove"}</b></div>") {
            if( hMode(id) == MODE_PRESET ) {
                input k("holidayName"), "text", title: "Name shown in the list (optional)", submitOnChange: true, width: 8
            }
            input "hRemove", "button", width: 4, title: "<i class='pi pi-trash mr-2' aria-hidden='true'></i>Remove this holiday",
                inputClass: "app-ui-button"
        }
    }
}

void appButtonHandler(String btn) {
    def id = holidayChild(state.hEdit);
    switch( btn ) {
        case "hTest":
            if( id != null && hColorMaps(id) ) {
                state.testNote = messageHtml("info", "pi pi-play", "Testing on the lights for 60 seconds" +
                    (hDisplay(id).rotation != STATIC && hColorMaps(id).size() > 1 ? ". Colors change every 10 seconds so you can see the blend." : "."));
                testHoliday(id);
            }
            else {
                state.testNote = messageHtml("warn", "fa-solid fa-exclamation-triangle", "Pick a color first.");
            }
            break;
        case "toggleColors":
            state.colorsOpen = !(state.colorsOpen == true);
            break;
        case "hRemove":
            if( id != null ) {
                hRemove(id);
                state.remove("hEdit");
                runIn(2, "beginStateMachine");
            }
            break;
        case "allOff":
        case "allOn":
            hIds().each{ app.updateSetting(hk(it, "holidayUse"), [type: "bool", value: btn == "allOn"]) };
            runIn(2, "beginStateMachine");
            break;
        case "turnOffSelected":
        case "turnOnSelected":
            def on = btn == "turnOnSelected";
            def key = on ? "turnOnHolidays" : "turnOffHolidays";
            hList(settings[key]).each{ def h = holidayChild(it); if( h != null ) app.updateSetting(hk(h, "holidayUse"), [type: "bool", value: on]) };
            app.removeSetting(key);
            runIn(2, "beginStateMachine");
            break;
        case "removeSelected":
            hList(settings["removeHolidays"]).each{ hRemove(it.toString() as Integer) };
            app.removeSetting("removeHolidays");
            runIn(2, "beginStateMachine");
            break;
    }
}

// Section title with a numbered step pill, so it's clear which step you're on.
// Divider line above each section: a dimmed accent color (gray where the browser can't mix colors).
private String sectionRule() {
    "border-top:3px solid rgba(128,128,128,.5);border-top:3px solid color-mix(in srgb, var(--primary-color, #1565c0) 60%, transparent);" +
    "padding-top:16px;margin-top:8px;"
}

private String stepTitle(Integer n, String text, String sub = null) {
    "<div style='${sectionRule()}'><span style='display:inline-block;padding:2px 10px;margin-right:8px;border-radius:999px;font-size:12px;font-weight:600;" +
    "letter-spacing:.03em;vertical-align:middle;background:var(--primary-color, #1565c0);color:var(--primary-color-text, #fff);'>STEP ${n}</span>" +
    "<b style='vertical-align:middle;'>${text}</b>" +
    (sub ? "<span class='text-color-secondary' style='vertical-align:middle;font-size:14px;font-weight:400;margin-left:10px;'>${sub}</span>" : "") +
    "</div>"
}

private void hDateInputs(id, String date) {
    def formatter = DateTimeFormatter.ofPattern("MMMM");
    def monthOptions = Month.values().collectEntries { [it.toString(), LocalDate.now().with(it).format(formatter)] }
    formatter = DateTimeFormatter.ofPattern("EEEE");
    def dayOptions = DayOfWeek.values().collectEntries { [it.toString(), LocalDate.now().with(it).format(formatter)] }
    def key = hk(id, "holiday${date}");

    input "${key}Type", "enum", title: "How the date is set", required: true, submitOnChange: true, width: 6, options: [
        (FIXED): "Same date every year (Dec 25)",
        (ORDINAL): "A weekday of a month (4th Thursday of November)",
        (SPECIAL): "Based on Easter, Passover or Rosh Hashanah"
    ]
    def type = settings["${key}Type"];
    if( type == FIXED ) {
        input "${key}Month", "enum", title: "Month", options: monthOptions, width: 3, required: true, submitOnChange: true
        def m = unarray(settings["${key}Month"]);
        input "${key}Day", "number", title: "Day", range: "1..${m ? Month.valueOf(m).length(true) : 31}", width: 3, required: true, submitOnChange: true
    }
    else if( type == ORDINAL ) {
        input "${key}Ordinal", "enum", title: "Which", options: ORDINALS, width: 2, required: true, submitOnChange: true
        input "${key}Weekday", "enum", title: "Day", options: dayOptions, width: 2, required: true, submitOnChange: true
        input "${key}Month", "enum", title: "Month", options: monthOptions, width: 2, required: true, submitOnChange: true
    }
    else if( type == SPECIAL ) {
        input "${key}Special", "enum", title: "Based on", options: SPECIALS, width: 6, required: true, submitOnChange: true
    }
    if( type ) {
        input "${key}Offset", "number", title: "Move it by days (- before, + after)", range: "-60..60", width: 6, submitOnChange: true,
            defaultValue: 0
    }
}

// From/Until for one holiday. Until it's changed, it shows the default times (Holiday schedule).
private void hTimeRow(id, String which, String label) {
    def base = "holiday${which}Time";
    def key = hk(id, base);
    def own = hs(id, base) != null;
    def cur = own ? hs(id, base) : tval(base, -1);
    input key, "enum", title: label, options: TIME_OPTIONS, submitOnChange: true, width: 2, defaultValue: tval(base, -1)
    if( cur == CUSTOM ) {
        input "${key}Custom", "time", title: "Time", width: 2, submitOnChange: true, defaultValue: own ? null : tval("${base}Custom", -1)
    }
    else {
        input "${key}Offset", "number", title: "Minutes (- before)", range: "-240..240", width: 2, submitOnChange: true,
            defaultValue: own ? 0 : (tval("${base}Offset", -1) ?: 0)
    }
}

private String hStatusHtml(id) {
    if( !hOn(id) ) return messageHtml("info", "pi pi-power-off", "Turned off. It won't show until you turn it back on.");
    if( !hValid(id) ) return messageHtml("warn", "fa-solid fa-exclamation-triangle", "Pick a holiday or set a date in step 1.");
    if( !hColorMaps(id) ) return messageHtml("warn", "fa-solid fa-exclamation-triangle", "Pick at least one color in step 3.");
    def iso = hDatesIso(id);
    def fmt = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    def when = iso ? (iso[0] == iso[1] ? LocalDate.parse(iso[0]).format(fmt) :
        "${LocalDate.parse(iso[0]).format(fmt)} to ${LocalDate.parse(iso[1]).format(fmt)}") : "";
    def times = holidayTimesText(id);
    def unfinished = ["holidayStart", "holidayStop"].findAll{ hs(id, "${it}Time") && !hTimeComplete(id, it) };
    if( unfinished ) {
        return messageHtml("warn", "fa-solid fa-exclamation-triangle", "<b>${hDescribe(id)}</b>" +
            "<div class='mt-1' style='font-size:14px;'>Pick the time for ${unfinished.collect{ it == "holidayStart" ? "From" : "Until" }.join(" and ")} in step 2. " +
            "Until then it uses ${times}.</div>");
    }
    return messageHtml("success", "pi pi-calendar", "<b>${hDescribe(id)}</b>" +
        (when ? "<div class='mt-1' style='font-size:14px;'>Next: ${when} &middot; ${times}</div>" : ""));
}

Map pageImport() {
    dynamicPage(name: "pageImport", title: "Adding holidays", nextPage: "mainPage") {
        def existing = hPresetKeys();
        importSelected.each { list ->
            section(title: "<b>${list}</b>") {
                def lines = HOLIDAY_LISTS[list].collect { key ->
                    if( key in existing ) return "<div class='text-color-secondary'><i class='pi pi-minus-circle mr-2'></i>${PRESETS[key].name}: already added</div>";
                    try {
                        hImportPreset(hAdd(), key);
                        existing << key;
                        return "<div class='hub-text-success'><i class='pi pi-check-circle mr-2'></i>${PRESETS[key].name}: added</div>";
                    }
                    catch( Exception ex ) {
                        error(ex);
                        return "<div class='hub-text-danger'><i class='fa-solid fa-exclamation-triangle mr-2'></i>${PRESETS[key].name}: failed (${ex.message})</div>";
                    }
                };
                paragraph rawHtml: true, pageCss() + lines.join("") +
                    "<div class='text-color-secondary mt-2' style='font-size:14px;'>New ones start turned off. Open one and turn on <b>Use this holiday</b>, or use Turn holidays off or on in Holiday schedule.</div>"
            }
        }
        app.removeSetting("importSelected");
        runIn(2, "beginStateMachine");
    }
}

// Keys match the built-in holiday catalog (PRESETS).
@Field static final Map HOLIDAY_LISTS = [
    "United States": ["newYearsDay", "mlkDay", "valentines", "presidentsDay", "stPatricks", "mothersDay", "memorialDay",
                      "fathersDay", "juneteenth", "independenceDay", "laborDay", "halloween", "veteransDay", "thanksgiving",
                      "christmasEve", "christmas", "newYearsEve"],
    "Seasons": ["christmasSeason", "prideMonth"],
    "Christian": ["epiphany", "ashWednesday", "palmSunday", "holyWeek", "goodFriday", "easter", "pentecost", "christmas"],
    "Jewish": ["passover", "roshHashanah", "yomKippur"]
]

Map illuminationConfig() {
    dynamicPage(name: "illuminationConfig", title: "Everyday lighting") {
        section() {
            paragraph rawHtml: true, pageCss() + hintHtml("Optional lighting outside holidays, always on during its schedule or only with activity. " +
                "Holiday colors win when schedules overlap, unless there's activity.")
        }
        section(title: "<b>Schedule</b>") {
            timeRow("illumination", "Start", "From");
            timeRow("illumination", "Stop", "Until");
            modesToggle("illumination", "Also on during certain modes, any time of day");
        }
        section(title: "<b>Control switch</b>") {
            input "illuminationSwitch", "capability.switch", title: "Switch that turns everyday lighting on and shows its state",
                submitOnChange: true
        }

        def anySensors = motionTriggers || contactTriggers || lockTriggers;
        def anyTriggers = anySensors || illuminationSwitch;
        section(title: "<b>Activity</b>") {
            input "motionTriggers", "capability.motionSensor", title: "Motion (active)", multiple: true, submitOnChange: true, width: 4
            input "contactTriggers", "capability.contactSensor", title: "Contacts (open)", multiple: true, submitOnChange: true, width: 4
            input "lockTriggers", "capability.lock", title: "Locks (unlocked)", multiple: true, submitOnChange: true, width: 4
            if( anySensors ) {
                input "duration", "number", title: "Stay on this many minutes after activity stops", width: 6
            }
        }
        def untriggeredMode = settings["untriggeredIlluminationMode"];
        if( anyTriggers ) {
            section(title: "<b>Lights " + (anySensors ? "with activity" : "when switched on") + "</b>") {
                getIlluminationConfig("triggered", false);
                input "otherIlluminationSwitches", "capability.switch", title: "Also turn on", multiple: true
            }
        }
        else if( untriggeredMode == null || untriggeredMode == OFF ) {
            app.updateSetting("untriggeredIlluminationMode",
                lightDevices()*.hasCapability("ColorTemperature").any{ a -> a } ? CT : RGB);
        }
        section(title: "<b>Lights " + (anyTriggers ? "when idle" : "during the schedule") + "</b>") {
            getIlluminationConfig("untriggered", anyTriggers);
        }
    }
}

Map advancedOptions() {
    dynamicPage(name: "advancedOptions", title: "Advanced") {
        def booleanVars = getGlobalVarsByType("boolean").collect{ it.key }.sort();
        def stringVars = getGlobalVarsByType("string").collect{ it.key }.sort();

        section(title: "<b>Restore lights</b>") {
            paragraph rawHtml: true, pageCss()
            input "restoreLights", "bool", title: "Put lights back the way they were when holiday or everyday lighting ends",
                defaultValue: false, submitOnChange: true
            paragraph rawHtml: true, hintHtml("Saves each light's on/off, level and color before changing it. With this off, the lights just turn off.")
        }
        section(title: "<b>Holiday switch</b>") {
            paragraph rawHtml: true, hintHtml("Holiday lights only show while this switch is on <b>and</b> it's inside the holiday schedule.")
            input "holidayGateType", "enum", title: "Holiday switch", width: 6, submitOnChange: true, defaultValue: GATE_NONE,
                options: [(GATE_NONE): "None", (GATE_EXISTING): "Use a switch I pick", (GATE_VIRTUAL): "Create a switch for rules"]
            if( holidayGateType == GATE_EXISTING ) {
                input "holidayGateSwitch", "capability.switch", title: "Switch", submitOnChange: true, width: 6
            }
            else if( holidayGateType == GATE_VIRTUAL ) {
                def gate = getChildDevice(gateDni());
                paragraph rawHtml: true, gate ? messageHtml("success", "pi pi-check-circle", "<b>${gate.displayName}</b> is ready to use in Rule Machine or any app.") :
                    messageHtml("info", "pi pi-info-circle", "The switch is created when you tap Done."), width: 6
            }
        }
        section(title: "<b>Pause</b>") {
            paragraph rawHtml: true, hintHtml("Stops all changes to the lights while paused. The lights stay as they are.")
            input "suspendSwitch", "capability.switch", title: "Pause switch", submitOnChange: true, width: 6
            if( suspendSwitch ) {
                input "suspendSwitchOrientation", "bool", width: 6, defaultValue: true, submitOnChange: true,
                    title: "Pause when the switch is " + maybeBold("on", suspendSwitchOrientation != false) + " or " + maybeBold("off", suspendSwitchOrientation == false)
            }
            if( booleanVars ) {
                input "suspendVar", "enum", options: booleanVars, title: "Pause variable", submitOnChange: true, width: 6
                if( suspendVar ) {
                    input "suspendVarOrientation", "bool", width: 6, defaultValue: true, submitOnChange: true,
                        title: "Pause when the variable is " + maybeBold("true", suspendVarOrientation != false) + " or " + maybeBold("false", suspendVarOrientation == false)
                }
            }
        }
        section(title: "<b>Status switch</b>") {
            paragraph rawHtml: true, hintHtml("A switch that's on while holiday lights are showing and off when they stop. " +
                "Use it to pause your own rules for the same lights during a holiday and run them again when it turns off " +
                "(see Tips: Your own rules). Tests don't change it.")
            input "statusSwitchOn", "bool", title: "Create a Holiday Lights Active switch", defaultValue: false, submitOnChange: true, width: 6
            if( statusSwitchOn ) {
                def sd = getChildDevice(statusDni());
                paragraph rawHtml: true, sd ? messageHtml("success", "pi pi-check-circle", "<b>${sd.displayName}</b> is ready to use in your rules.") :
                    messageHtml("info", "pi pi-info-circle", "The switch is created when you tap Done."), width: 6
            }
        }
        if( stringVars || booleanVars ) {
            section(title: "<b>Hub variables</b>") {
                paragraph rawHtml: true, hintHtml("For rules that use hub variables. The status switch above does the same job without setting up variables.")
                if( stringVars ) input "holidayNameVar", "enum", options: stringVars, title: "Current holiday name (string)", width: 6
                if( booleanVars ) {
                    input "holidayVar", "enum", options: booleanVars, title: "Holiday lights showing (boolean)", width: 6
                    input "illuminationTriggeredVar", "enum", options: booleanVars, title: "Everyday lighting triggered (boolean)", width: 6
                }
            }
        }
        section(title: "<b>Logging</b>") {
            input "debugSpew", "bool", title: "Debug logging", defaultValue: false, submitOnChange: true
        }
    }
}

private void timeRow(String prefix, String which, String label) {
    def key = "${prefix}${which}Time";
    input key, "enum", title: label, options: TIME_OPTIONS, submitOnChange: true, width: 6
    if( settings[key] == CUSTOM ) {
        input "${key}Custom", "time", title: "Time", width: 6, submitOnChange: true
    }
    else if( settings[key] ) {
        input "${key}Offset", "number", title: "Offset in minutes (- for before)", range: "-240..240", width: 6
    }
}

private void modesToggle(String prefix, String title) {
    def useModesKey = "${prefix}UseModes";
    def useModes = settings[useModesKey] != null ? settings[useModesKey] : (settings["${prefix}Modes"] as Boolean);
    input useModesKey, "bool", title: title, defaultValue: useModes, submitOnChange: true
    if( useModes ) {
        input "${prefix}Modes", "enum", title: "Modes", options: location.getModes()*.toString(), multiple: true
    }
    else if( settings["${prefix}Modes"] ) {
        app.removeSetting("${prefix}Modes");
    }
}

// #endregion

// #region Page text and status

private String overviewHtml(Boolean installed, List holidays) {
    def lights = lightDevices().size();
    def active = holidays.find{ it.active };
    def next = holidays.find{ !it.active };
    def tone, icon, title, summary;
    if( !lights ) {
        (tone, icon, title, summary) = ["warn", "fa-solid fa-exclamation-triangle", "Setup required", "Pick your RGB lights below to begin"];
    }
    else if( !installed || !holidays ) {
        (tone, icon, title, summary) = ["warn", "fa-solid fa-exclamation-triangle", "Add a holiday",
            installed ? "Add one below, or add a whole list from Holiday schedule" : "Tap Done once, then add holidays"];
    }
    else if( appIsSuspended() ) {
        (tone, icon, title, summary) = ["warn", "pi pi-pause-circle", "Paused", "The pause switch or variable is on, so the lights aren't changed"];
    }
    else if( active ) {
        def showing = state.lightsActive && duringHolidayPeriod() && holidayGateOpen() && state.currentHoliday == active.id;
        def why = !duringHolidayPeriod() ? "Shows ${holidayTimesText(active.id)}" : (!holidayGateOpen() ? "Waiting for the holiday switch" : "Starting");
        (tone, icon, title, summary) = ["success", showing ? "pi pi-check-circle" : "pi pi-calendar",
            showing ? "Showing ${active.name}" : "${active.name} today",
            (showing ? "Through ${active.end}" : why) + " &middot; ${countText(lights, 'light')}"];
    }
    else {
        (tone, icon, title, summary) = ["success", "pi pi-check-circle", "Ready",
            "${countText(holidays.size(), 'holiday')} &middot; ${countText(lights, 'light')}" + (next ? " &middot; Next: ${next.name}, ${next.start}" : "")];
    }
    def iconColor = tone == "warn" ? "hub-text-warning" : "hub-text-success";
    return """
<div class='hlp-summary flex align-items-center justify-content-between gap-3 p-message p-message-${tone} hlp-message border-round p-3'>
  <div class='flex align-items-center gap-3 min-w-0'>
    <div class='flex-shrink-0'><i class='${icon} ${iconColor} text-xl' aria-hidden='true'></i></div>
    <div class='min-w-0'>
      <div class='hlp-heading font-semibold'>${title}</div>
      <div class='text-color-secondary mt-1' style='font-size:14px;'>${summary}</div>
    </div>
  </div>
  <a href='/logs?tab=past&amp;appId=${app.id}' target='_blank' class='hub-text-link font-semibold white-space-nowrap no-underline'>
    View logs <i class='fa-regular fa-external-link'></i>
  </a>
</div>
"""
}

private String timeText(String pre) {
    def v = settings["${pre}Time"];
    if( !v ) return null;
    if( v == CUSTOM ) {
        if( !settings["${pre}TimeCustom"] ) return null;
        def f = new SimpleDateFormat("h:mm a");
        f.setTimeZone(location.timeZone);
        return f.format(timeToday(settings["${pre}TimeCustom"], location.timeZone));
    }
    def off = (settings["${pre}TimeOffset"] ?: 0) as Integer;
    return TIME_OPTIONS[v] + (off ? " ${off > 0 ? "+" : ""}${off} min" : "");
}

private String holidayScheduleTimes() { holidayTimesText(-1) }

private String holidayScheduleSummary() {
    def times = holidayScheduleTimes();
    def freq = FREQ_OPTIONS.find{ it.key.toString() == holidayFrequency() }?.value ?: "5 minutes";
    return times ? "${times}, colors change every ${freq}" : "Set when holiday lights show";
}

private String illuminationSummary() {
    def a = timeText("illuminationStart"), b = timeText("illuminationStop");
    if( a && b ) return "${a} to ${b}" + ((motionTriggers || contactTriggers || lockTriggers) ? ", with activity" : "");
    if( settings["illuminationModes"] || illuminationSwitch ) return "On by mode or switch";
    return "Off. Optional lighting outside holidays";
}

private String advancedSummary() {
    def parts = [];
    if( restoreLights ) parts << "Restore on";
    def gate = holidayGateDevice();
    if( gate ) parts << "Holiday switch: ${gate.displayName}";
    if( suspendSwitch || suspendVar ) parts << "Pause set";
    return parts ? parts.join(", ") : "Restore lights, holiday switch, pause, variables";
}

// Custom code first, then the named color, then a color saved by an older version, then white.
private Map illuminationColorMap(String prefix) {
    def hex = hexList(settings["${prefix}IlluminationHex"]);
    if( hex ) return hexToHsv(hex[0]);
    def named = namedColorMaps(settings["${prefix}IlluminationColorName"]);
    if( named ) return named[0];
    return colorMapFor(settings["${prefix}IlluminationColor"]) ?: COLORS["White"];
}

private String countText(int count, String singular) {
    "${count} ${singular}${count == 1 ? '' : 's'}"
}

private String hintHtml(String text) {
    "<div class='text-color-secondary' style='font-size:14px;line-height:1.45;'>${text}</div>"
}

private String messageHtml(String tone, String icon, String text) {
    "<div class='p-message p-message-${tone} hlp-message flex align-items-center gap-2 border-round'>" +
        "<div class='flex-shrink-0'><i class='${icon} text-xl' aria-hidden='true'></i></div>" +
        "<div class='min-w-0 flex-1'>${text}</div></div>"
}

private String supportLinkHtml(String url, String iconClass, String title, String subtitle) {
    return """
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

private String tipsCardCss() {
    """<style>
  button.hrefElem[name^='_action_href_tips'] {
    position: relative; background: var(--surface-card, #fff); border: 1px solid var(--surface-border, rgba(0,0,0,.12));
    border-radius: 4px; box-shadow: none; color: var(--text-color, rgba(0,0,0,.87)); height: 56px;
    font-family: inherit; font-size: 16px; font-weight: 500; line-height: 1.4; padding: 8px 28px 8px 46px;
  }
  button.hrefElem[name^='_action_href_tips'] > span:first-child { color: var(--hubitat-link-color, #1565c0); font-weight: 600; font-size: 16px !important; }
  button.hrefElem[name^='_action_href_tips'] > span.state-incomplete-text { color: var(--text-color-secondary, rgba(0,0,0,.6)); font-size: 14px; font-weight: 500; line-height: 1.4; }
  button.hrefElem[name^='_action_href_tips'] i.pi { position: absolute; left: 14px; top: 50%; transform: translateY(-50%); color: var(--hubitat-link-color, #1565c0); font-size: 20px; }
  button.hrefElem[name^='_action_href_tips']::before { color: var(--hubitat-link-color, #1565c0); }
  .hlp-support button.hrefElem[name^='_action_href_tips'] { height: 61.5px; padding-bottom: 13.5px; box-sizing: border-box; }
  #formApp .form > div:has(> h3:empty):has(+ .hlp-overview) { display: none; }
</style>"""
}

// #endregion

// #region Tips

def tipsPage(params = null) {
    def topics = tipsTopics();
    def topic = topics.find { it.id == params?.topic } ?: topics[0];
    int i = topics.indexOf(topic);
    def nextTopic = i + 1 < topics.size() ? topics[i + 1] : null;
    dynamicPage(name: "tipsPage", title: "Tips & Troubleshooting") {
        section(sectionClass: "app-ui-links hlp-tips-index app-ui-navigation") {
            paragraph rawHtml: true, tipsStylesHtml() + scrollToTopHtml()
            topics.groupBy { it.group }.each { group, entries ->
                paragraph rawHtml: true, "<div class='hlp-heading font-semibold mt-2'>${group}</div>"
                entries.each { entry ->
                    String selected = entry.id == topic.id ? "app-ui-navigation-selected" : "";
                    href name: "tip_${entry.id}",
                        title: "<span class='${selected}'><i class='pi ${entry.icon} mr-3' aria-hidden='true'></i>${entry.label}</span>",
                        description: "", page: "tipsPage", params: [topic: entry.id], width: 12, style: "margin:0 8px;"
                }
            }
        }
        section(sectionClass: "app-ui-links hlp-tips-article") {
            paragraph rawHtml: true, tipsArticleHtml(topic)
            if( nextTopic ) {
                href name: "nextTip", title: "<span class='hub-text-link'>${nextTopic.label}</span>",
                    description: "Next topic", page: "tipsPage", params: [topic: nextTopic.id], width: 12, style: "margin:8px;"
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
<article class='hlp-tip-card'>
  <div class='hlp-tip-card-header flex align-items-center gap-3'>
    <i class='pi ${topic.icon} hub-text-link text-xl' aria-hidden='true'></i>
    <h4 class='hlp-heading font-semibold m-0'>${topic.title}</h4>
  </div>
  <div class='hlp-tip-copy'>${topic.intro ? "<p>${topic.intro}</p>" : ""}${rows}${box}${more}</div>
</article>
"""
}

// Picking a topic reloads the page at the old scroll spot; script tags don't run in the newer UI, so a failing image resets it.
private String scrollToTopHtml() {
    "<img src='data:,' alt='' style='display:none' onerror=\"var f=function(){window.scrollTo(0,0);" +
        "document.querySelectorAll('*').forEach(function(e){if(e.scrollTop>0)e.scrollTop=0})};" +
        "f();setTimeout(f,60);setTimeout(f,300)\">"
}

private String tipsStylesHtml() {
    pageCss() + """<style>
  .hlp-tips-index { float: left; width: calc(27% - 8px); box-sizing: border-box; }
  .hlp-tips-article { float: right; width: 73%; border-left: 1px solid var(--surface-border, rgba(0,0,0,.12)); padding-left: 8px; box-sizing: border-box; }
  .hlp-tips-index > .mdl-grid, .hlp-tips-article > .mdl-grid { padding: 4px 0 !important; }
  .hlp-tips-index .mdl-cell:has(> style) { display: none; }
  .hlp-tip-card { border: 1px solid var(--surface-border, rgba(0,0,0,.12)); border-radius: 4px; overflow: hidden; }
  .hlp-tip-card-header { padding: 16px; background: var(--surface-ground, #fafafa); border-bottom: 1px solid var(--surface-border, rgba(0,0,0,.12)); }
  .hlp-tip-copy { padding: 16px; line-height: 1.55; overflow-wrap: anywhere; }
  .hlp-tip-copy p { margin: 0 0 16px; }
  .hlp-tip-copy p:last-child, .hlp-tip-copy ul:last-child { margin-bottom: 0; }
  .hlp-tip-copy ul { margin: 0 0 16px; padding-left: 20px; }
  .tip-t-red   { background: rgba(211,47,47,.14); color: var(--hubitat-validation-color, #b42318); }
  .tip-t-green { background: rgba(34,160,69,.15); color: var(--hubitat-success-color, #1e7b34); }
  .tip-t-amber { background: rgba(224,138,0,.16); color: var(--hubitat-warning-color, #9a5b00); }
  .tip-t-gray  { background: rgba(128,128,128,.15); color: var(--text-color-secondary, #4b5563); }
  .tip-t-blue  { background: rgba(26,115,232,.14); color: var(--hubitat-link-color, #1a56c4); }
  .tip-pill { display: inline-block; font-size: 12px; font-weight: 600; padding: 2px 10px; border-radius: 999px; }
  .tip-muted { color: var(--text-color-secondary, #6b7280); }
  .tip-row { display: grid; grid-template-columns: 180px minmax(0, 1fr); gap: 16px; align-items: center; padding: 12px 0; border-top: 1px solid var(--surface-border, #e4e7ec); }
  .hlp-tip-copy > .tip-row:first-child { border-top: 0; padding-top: 0; }
  .tip-lbl { font-weight: 600; color: var(--hubitat-link-color, #1565c0); }
  .tip-num { display: inline-block; width: 28px; height: 28px; line-height: 28px; border-radius: 50%; text-align: center; font-weight: 600; background: rgba(26,115,232,.14); color: var(--hubitat-link-color, #1565c0); }
  .tip-box { display: flex; gap: 10px; align-items: center; border-radius: 6px; padding: 10px 14px; margin-top: 12px; }
  .tip-more { margin-top: 14px; }
  .tip-more summary { cursor: pointer; font-weight: 600; color: var(--hubitat-link-color, #1565c0); }
  .tip-more > div { padding-top: 10px; color: var(--text-color-secondary, #6b7280); }
  @media (max-width: 600px) { .tip-row { grid-template-columns: minmax(0, 1fr); gap: 4px; } }
  .hlp-tips-article button.hrefElem { background: var(--surface-card, #fff); box-shadow: none; border: 1px solid var(--surface-border, rgba(0,0,0,.12)); border-radius: 4px; font-family: inherit; }
  .hlp-tips-article button.hrefElem::before { color: var(--hubitat-link-color, #1565c0); }
  .form:has(> .hlp-tips-index) + fieldset, #formApp:has(.hlp-tips-index) #fieldsetAppButtons { clear: both; }
  @media (max-width: 1000px) { .hlp-tips-index, .hlp-tips-article { float: none; width: 100%; padding: 0; border-left: 0; } }
</style>"""
}

private String tipAddTag() {
    "<b style='font-size:11px;background:#2ea043;color:#fff;border-radius:3px;padding:0 5px'>ADD</b>"
}

private String tipLine(String t, Boolean add = false, Integer indent = 0) {
    def pad = indent ? "padding-left:${indent * 20}px;" : ""
    add ? "<div style='${pad}margin:3px 0'><span style='background:rgba(46,160,67,0.18);color:#2ea043;border-radius:4px;padding:1px 6px'>${tipAddTag()} ${t}</span></div>"
        : "<div style='${pad}margin:3px 0;color:#3d8fd6'>${t}</div>"
}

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
        [id: "how", label: "How it works", title: "How Holiday Lighting Plus works", group: "Getting started", icon: "pi-info-circle",
            rows: [
                [lbl("Lights"), "The lights the app can use", "You pick them once, on the main page."],
                [lbl("Holidays"), "Each one has its own dates, times and colors", "They're listed on the main page in date order. Tap one to change it."],
                [lbl("Everyday lighting"), "Normal lighting the rest of the time", "Optional."]
            ],
            note: ["ok", "On a holiday, its colors show during the times you set. Dates are worked out for you every year."],
            more: "<b>Two holidays at once?</b> The shorter one wins, so Christmas Day beats a Christmas season that runs all December.<br><br>" +
                "<b>When a holiday ends</b>, Everyday lighting takes over if you use it. If not, the lights turn off, or go back to how they were if <b>Restore lights</b> is on."],
        [id: "setup", label: "First setup", title: "Getting set up", group: "Getting started", icon: "pi-list",
            rows: [
                [num(1), "Pick your lights", "On the main page. Add any switches or plugs that power them, then tap <b>Done</b> once to save the app."],
                [num(2), "Tap Add a holiday", "Pick one of the 31 built-in holidays, or use your own date."],
                [num(3), "Set when it shows", "It starts out as Sunset to 11:00 PM."],
                [num(4), "Tap Change colors", "Pick your colors, then tap <b>Done</b>."],
                [num(5), "Tap Test for 60 seconds", "It shows on your lights, then puts them back."]
            ],
            note: ["info", "The card at the top of the main page tells you what's showing, what's next, or what's still missing."],
            more: "<b>Add a whole list at once:</b> United States, Seasons, Christian or Jewish, under <b>Holiday schedule</b>. Holidays from a list start turned off.<br><br>" +
                "<b>Don't need one this year?</b> Turn off <b>Use this holiday</b> at the top of its page. It keeps its settings and moves to the <b>Turned off</b> group. Holiday schedule can turn several on or off at once.<br><br>" +
                "<b>Remove this holiday</b> is at the bottom of each holiday's page.<br><br>" +
                "<b>Optional extras:</b> <b>Everyday lighting</b> for the rest of the year, and <b>Advanced</b> for Restore lights, a holiday switch, and the Holiday Lights Active switch for your own rules."],

        // ---------- Holidays ----------
        [id: "schedule", label: "Holiday schedule", title: "When holiday lights show", group: "Holidays", icon: "pi-clock",
            intro: "Each holiday has its own times, in step 2 on its page.",
            rows: [
                [lbl("From and Until"), "Sunrise, sunset, or a set time", "Like Christmas morning, 8:00 to 10:00 AM."],
                [lbl("Minutes"), "A little before or after", "Sunset with -15 is 15 minutes before sunset."],
                [lbl("Default times"), "For holidays you haven't changed", "Under Holiday schedule. Sunset to 11:00 PM to start."]
            ],
            note: ["info", "Running past midnight is fine. Sunset to 1:00 AM keeps going into the next morning, even on the holiday's last night."],
            more: "<b>Modes:</b> turn on <b>Also show during certain modes</b> to show holiday lights in those modes at any time of day, even outside the times."],
        [id: "dates", label: "Holiday dates", title: "Setting a holiday's dates", group: "Holidays", icon: "pi-calendar",
            intro: "In step 1 on the holiday's page. Pick a built-in holiday and there's nothing else to do. For your own date, choose one of these:",
            rows: [
                [lbl("Same date every year"), "It never moves", "Like December 25."],
                [lbl("A weekday of a month"), "Moves with the calendar", "Like the 4th Thursday of November, or the last Monday of May."],
                [lbl("Based on Easter, Passover or Rosh Hashanah"), "Moves with that holiday", "Worked out for you every year."]
            ],
            note: ["info", "<b>Want Christmas Eve too?</b> Turn on <b>Also show the evening before</b>. It's off by default."],
            more: "<b>More than one day:</b> turn on <b>Runs more than one day</b> for something like a whole season.<br><br>" +
                "<b>Move it by days</b> shifts the date, like 1 for the day after Thanksgiving."],
        [id: "colors", label: "Colors", title: "Colors and patterns", group: "Holidays", icon: "pi-palette",
            intro: "Tap <b>Change colors</b>, pick the ones you want, then tap <b>Done</b>. Then choose how they change:",
            rows: [
                [lbl("Stay the same"), "Set once", "The colors don't move."],
                [lbl("Shuffle"), "Mixed up each time", "It avoids repeats."],
                [lbl("Step through in order"), "Colors move along the lights", "One step at a time."],
                [lbl("Next color every"), "How long each color stays", "15 seconds to 3 hours."],
                [lbl("Blend over"), "How long one color takes to become the next", "Bulbs that can't blend just switch."]
            ],
            note: ["info", "<b>Want every light the same color?</b> Turn off <b>Different colors on different lights</b>."],
            more: "<b>Any other shade:</b> type its hex code in <b>Custom colors</b>, like #FF8800. Search \"color picker\" in a browser to find one.<br><br>" +
                "<b>Change one light at a time</b> spreads each change out instead of doing them all at once.<br><br>" +
                "<b>Default</b>, under Next color every, uses the speed set in Holiday schedule."],
        [id: "lightsSwitches", label: "Lights & switches", title: "Which lights and switches a holiday uses", group: "Holidays", icon: "pi-lightbulb",
            intro: "A holiday uses everything you picked on the main page. You can change that in step 4 on its page.",
            rows: [
                [lbl("Some lights"), "Only the ones you pick", "The rest are left alone."],
                [lbl("Other switches"), "Different ones for this holiday", "Instead of the main page's."],
                [lbl("No switches"), "Doesn't turn any on", "Just the lights."]
            ],
            note: ["ok", "<b>Lights on a smart switch?</b> The switch turns on first, then the app waits 5 seconds so the lights are ready for their colors."],
            more: "You can change the 5 seconds on the main page. The app only waits if a switch was off, and those switches turn off again when the holiday ends."],

        // ---------- Your own rules ----------
        [id: "ownRules", label: "Working together", title: "Holidays and your own rules", group: "Your own rules", icon: "pi-sitemap",
            intro: "Does Room Lighting or Rule Machine already run these lights? This keeps the two from fighting. Your rule waits during the holiday, then takes over.",
            rows: [
                [num(1), "Turn on Create a Holiday Lights Active switch", "In Advanced, under <b>Status switch</b>. Tap <b>Done</b> to create it. It's on while holiday lights show."],
                [num(2), "Turn off Restore lights", "Also under Advanced."],
                [num(3), "Add that switch to your rule", "The next two tips show how, for Room Lighting and for Rule Machine."]
            ],
            note: ["info", "<b>No rules at all?</b> You don't need any of this. Use <b>Everyday lighting</b>, and the app does the switching for you."],
            more: "<b>What a holiday night looks like</b> (your rule: on at Sunset-10, off at Sunrise-30. The holiday: Sunset to 11:00 PM)<br>" +
                "&bull; <b>Sunset-10:</b> your rule is skipped, and holiday colors show.<br>&bull; <b>11:00 PM:</b> the holiday ends, Holiday Lights Active turns off, and your lights come on.<br>" +
                "&bull; <b>Sunrise-30:</b> your lights turn off.<br>&bull; <b>Other nights:</b> on and off as usual.<br><br>" +
                "<b>Motion rules</b> only need the check that Holiday Lights Active is off. The next motion picks things back up.<br><br>" +
                "<b>Does your rule also run lights the holiday doesn't use?</b> Split it in two. If you don't, those lights skip their sunset turn-on on holiday nights too.<br><br>" +
                "<b>Using Everyday lighting with a smart switch?</b> Turn on <b>These switches power the lights</b> on the main page.<br><br>" +
                "<b>Prefer hub variables?</b> <b>Advanced, Hub variables, Holiday lights showing</b> works the same way in a Rule Machine IF."],
        [id: "roomLighting", label: "Room Lighting sample", title: "Room Lighting sample", group: "Your own rules", icon: "pi-home",
            intro: "Outside lights on at Sunset-10 and off at Sunrise-30. Add the lines marked " + tipAddTag() + ".",
            rows: [
                [num(1), "Means to Activate Lights", tipLine("Activate when time is Sunset-10 minutes") +
                    tipLine("Activate when Holiday Lights Active turns off", true)],
                [num(2), "Activate Lights Options &gt; Limit Activation under these Conditions", tipLine("Switch is on: Holiday Lights Active", true) +
                    tipLine("To only between two times: Sunset-10 and Sunrise-30", true)],
                [num(3), "Means to Turn Off Lights", tipLine("Turn Off when time is Sunrise-30 minutes") +
                    tipLine("Limit Turning Off: Switch is on: Holiday Lights Active", true)]
            ],
            note: ["info", "Do <b>Working together</b> first, so you have the Holiday Lights Active switch."],
            more: "<b>Why the extra Activate line?</b> Room Lighting won't go back and run a sunset it skipped. The switch turning off is what starts your lights when the holiday ends.<br><br>" +
                "<b>Why the two times?</b> They keep your lights from coming on in the morning if a holiday runs until sunrise."],
        [id: "ruleMachine", label: "Rule Machine sample", title: "Rule Machine sample", group: "Your own rules", icon: "pi-code",
            intro: "Outside lights on at Sunset-10 and off at Sunrise-30. Add the lines marked " + tipAddTag() + ".",
            rows: [
                [num(1), "Select Trigger Events", tipLine("Certain Time: Sunset-10 minutes") + tipLine("OR Holiday Lights Active turns off", true)],
                [num(2), "Select Actions to Run", tipLine("IF (Time between Sunset-10 and Sunrise-30 AND Holiday Lights Active is off) THEN", true) +
                    tipLine("On: Landscape Lights, Front Porch Light, Driveway Light", false, 1) +
                    tipLine("Wait for Event: Certain Time: Sunrise-30 minutes", false, 1) +
                    tipLine("Off: Landscape Lights, Front Porch Light, Driveway Light", false, 1) +
                    tipLine("END-IF", true)]
            ],
            note: ["warn", "Use the IF, not a <b>Required Expression</b>. With a Required Expression, your lights won't come on when the holiday ends."],
            more: "<b>Why not a Required Expression?</b> Rule Machine checks it just before the trigger's change, so it would still see the holiday as on and skip the rule.<br><br>" +
                "<b>Why the extra trigger?</b> Your rule won't go back and run a sunset it skipped. The switch turning off is what starts your lights when the holiday ends.<br><br>" +
                "<b>Why the time check?</b> It keeps your lights from coming on in the morning if a holiday runs until sunrise.<br><br>" +
                "Do <b>Working together</b> first, so you have the Holiday Lights Active switch."],

        // ---------- Options ----------
        [id: "switch", label: "Holiday switch", title: "Start holiday lights from a switch", group: "Options", icon: "pi-power-off",
            intro: "Optional, in Advanced. With a <b>holiday switch</b>, holiday lights only show while that switch is on.",
            rows: [
                [lbl("8:30 AM"), "You turn on the Breakfast Light", "The Christmas colors start."],
                [lbl("You turn it off"), "The colors stop", "Turn it back on and they start again."],
                [lbl("10:00 AM"), "The holiday's time is up", "The colors stop, even if the Breakfast Light is still on."],
                [lbl("Any other day"), "Nothing happens here", "It's just your Breakfast Light."]
            ],
            note: ["info", "<b>Two different switches:</b> you turn the <b>holiday switch</b> on to allow the lights. The app turns <b>Holiday Lights Active</b> on to tell your rules a holiday is showing."],
            more: "The example is Christmas Day, set to show from 8:00 to 10:00 AM, with the Breakfast Light as the holiday switch.<br><br>" +
                "<b>Use any switch</b>, or let the app create a virtual one for Rule Machine. The app only watches it and never changes it, since it may be a light you use for something else."],
        [id: "restore", label: "Restore lights", title: "Putting lights back afterward", group: "Options", icon: "pi-replay",
            intro: "What happens when holiday and everyday lighting are done. It's in Advanced.",
            rows: [
                [lbl("On"), "Lights go back to how they were", "On or off, brightness and color."],
                [lbl("Off"), "Lights just turn off", "Use this if your own rules run the same lights."]
            ],
            more: "Each light is saved right before the app first changes it. This also works for everyday lighting that comes on with motion."],
        [id: "everyday", label: "Everyday lighting", title: "Lighting outside holidays", group: "Options", icon: "pi-sun",
            intro: "Optional white or color lighting, on its own schedule.",
            rows: [
                [lbl("The whole schedule"), "On from start to finish", "Like dusk to dawn."],
                [lbl("Only with activity"), "Motion, an open contact or an unlocked lock", "It stays on for the minutes you set after things go quiet."]
            ],
            note: ["info", "During a holiday, the holiday colors win, unless there's activity."]],

        // ---------- Troubleshooting ----------
        [id: "trouble", label: "Lights didn't change", title: "When the lights don't change", group: "Troubleshooting", icon: "pi-question-circle",
            intro: "Check these in order.",
            rows: [
                [num(1), "The card on the main page", "It says what's missing, or what the app is waiting for."],
                [num(2), "The holiday's dates and times", "Today has to be one of its dates, and it has to be inside its times."],
                [num(3), "Any switch you set up in Advanced", "A holiday switch has to be on. A pause switch or variable can't be pausing."],
                [num(4), "Tap Test on the holiday's page", "If that works, the lights are fine. Look at the dates and times again."]
            ],
            note: ["info", "<b>Still stuck?</b> Turn on <b>Debug logging</b> in Advanced, then look at <b>View logs</b>."]]
    ]
}

// #endregion

// #region Shared look (same in both apps)

private String pageCss() {
    """<style>
  #formApp .hrefElem > .state-incomplete-text, #formApp .hrefElem > .state-complete-text { font-size: 14px !important; }
  .hlp-heading { font-size: 16px; }
  .p-message.hlp-message { padding: 0.75rem !important; margin: 0; border: 0 !important; }
  .hlp-message .text-color-secondary, .hlp-message .hub-text-link, .hlp-message .hub-text-warning,
  .hlp-message .hub-text-success, .hlp-message .hub-text-danger { color: inherit !important; }
  .hlp-summary { overflow-wrap: anywhere; }
  .hlp-swatch-input { width: 100%; height: 42px; border: 1px solid var(--surface-border, rgba(0,0,0,.12)); border-radius: 4px; padding: 2px; background: transparent; cursor: pointer; }
  @media (max-width: 37.5rem) { .hlp-summary { flex-direction: column; align-items: flex-start !important; } }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .hub-text-link { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .hub-text-success { color: var(--hubitat-success-color, #356700) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .hub-text-warning { color: var(--hubitat-warning-color, #8a5a00) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .hub-text-danger { color: var(--hubitat-validation-color, #b71c1c) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .app-ui-links .hrefElem { color: var(--hubitat-link-color, #1565c0) !important; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .app-ui-links .hrefElem > .state-incomplete-text,
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .app-ui-links .hrefElem > .state-complete-text { color: var(--text-color-secondary, #616161); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp button.mdl-button.app-ui-button { background: var(--hubitat-control-background, rgba(158,158,158,.2)); color: var(--hubitat-control-text, #363636); border: 1px solid transparent; border-radius: 4px; box-shadow: 0 2px 2px rgba(0,0,0,.14); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp button.mdl-button.app-ui-button-primary { background: var(--hubitat-brand-background, #81bc00); color: var(--hubitat-on-brand, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp button.mdl-button.app-ui-button-secondary { background: var(--surface-card, #fff); color: var(--hubitat-link-color, #1565c0); border-color: var(--hubitat-control-border, #b0bec5); box-shadow: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp button.mdl-button.app-ui-button-danger { background: var(--hubitat-danger-background, #d32f2f); color: var(--hubitat-on-danger, #fff); }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .app-ui-navigation .hrefElem { background: transparent; color: var(--hubitat-link-color, #1565c0) !important; border: 0; border-left: 3px solid transparent; border-radius: 0; box-shadow: none; padding: 12px; font-family: inherit; font-size: 16px; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .app-ui-navigation .hrefElem::before { display: none; }
  :root:not(:has([data-hubitat-app-ui-semantics="1"])) #formApp .app-ui-navigation .hrefElem:has(.app-ui-navigation-selected) { background: var(--hubitat-selection-background, #eaf2fc); border-left-color: var(--hubitat-link-color, #1565c0); font-weight: 600; }
</style>"""
}

private String maybeBold(String text, Boolean bold) {
    bold ? "<b>${text}</b>" : text
}

// Colors are picked by name from one list, plus optional hex codes for anything else.
private List namedColorMaps(names) {
    def list = names instanceof Collection ? names : (names ? [names] : []);
    return list.collect{ COLORS[it] }.findAll{ it };
}

private List hexList(value) {
    if( !value ) return [];
    return value.toString().split(/[,\s]+/)*.trim().findAll{ it ==~ /#?[0-9A-Fa-f]{6}/ }
        .collect{ it.startsWith("#") ? it.toUpperCase() : "#" + it.toUpperCase() };
}

// Hubitat color map (hue, saturation and level all 0 to 100) from "#RRGGBB".
private Map hexToHsv(String hex) {
    float r = Integer.parseInt(hex.substring(1, 3), 16) / 255f;
    float g = Integer.parseInt(hex.substring(3, 5), 16) / 255f;
    float b = Integer.parseInt(hex.substring(5, 7), 16) / 255f;
    float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn, h = 0;
    if( d > 0 ) {
        if( mx == r ) h = (g - b) / d + (g < b ? 6 : 0);
        else if( mx == g ) h = (b - r) / d + 2;
        else h = (r - g) / d + 4;
        h /= 6;
    }
    return [hue: Math.round(h * 100), saturation: Math.round(mx > 0 ? d / mx * 100 : 0), level: Math.round(mx * 100)];
}

private String swatchesHtml(List maps) {
    if( !maps ) return "";
    "<div class='flex gap-2 flex-wrap align-items-center' style='min-height:42px;'>" + maps.collect {
        "<span title='${HSVtoRGB(it)}' style='display:inline-block;width:34px;height:34px;border-radius:6px;" +
        "border:1px solid var(--surface-border, rgba(0,0,0,.12));background:${HSVtoRGB(it)};'></span>"
    }.join("") + "</div>"
}

private String HSVtoRGB(Map hsv) {
    float s = (hsv?.saturation ?: 0) / 100, v = (hsv?.level ?: 0) / 100, h = (hsv?.hue ?: 0) / 100;
    float r, g, b;
    int i = (int) Math.floor(h * 6);
    float f = h * 6 - i, p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
    switch( i % 6 ) {
        case 0: r = v; g = t; b = p; break;
        case 1: r = q; g = v; b = p; break;
        case 2: r = p; g = v; b = t; break;
        case 3: r = p; g = q; b = v; break;
        case 4: r = t; g = p; b = v; break;
        default: r = v; g = p; b = q;
    }
    return "#" + [r, g, b].collect{ String.format("%02x", (int) Math.round(it * 255)) }.join();
}

// Color settings hold Groovy map text like "[hue:82, saturation:100, level:100]".
private Map colorMapFor(value) {
    if( value instanceof Map ) return value;
    if( !value ) return null;
    try {
        return parseJson(value.toString().trim()
            .replaceAll(/(\w+)\s*:/, '"$1":')
            .replaceFirst(/^\[/, '{')
            .replaceFirst(/\]$/, '}'));
    }
    catch( Exception ex ) {
        warn("Ignoring invalid color ${value.inspect()}; re-select it to fix");
        return null;
    }
}

@Field static final Map COLORS = [
    "White": [hue: 0, saturation: 0, level: 100],
    "Warm White": [hue: 8, saturation: 35, level: 100],
    "Peach": [hue: 8, saturation: 45, level: 100],
    "Yellow": [hue: 16, saturation: 100, level: 100],
    "Gold": [hue: 14, saturation: 100, level: 100],
    "Amber": [hue: 13, saturation: 100, level: 100],
    "Orange": [hue: 10, saturation: 100, level: 100],
    "Safety Orange": [hue: 7, saturation: 100, level: 100],
    "Coral": [hue: 4, saturation: 69, level: 100],
    "Red": [hue: 0, saturation: 100, level: 100],
    "Brick Red": [hue: 4, saturation: 100, level: 100],
    "Crimson": [hue: 97, saturation: 90, level: 100],
    "Raspberry": [hue: 94, saturation: 100, level: 100],
    "Hot Pink": [hue: 92, saturation: 70, level: 100],
    "Pink": [hue: 90.78, saturation: 67.84, level: 100],
    "Lime": [hue: 25, saturation: 100, level: 100],
    "Pastel Green": [hue: 23, saturation: 56, level: 100],
    "Green": [hue: 33, saturation: 100, level: 100],
    "Mint": [hue: 42, saturation: 45, level: 100],
    "Turquoise": [hue: 47, saturation: 100, level: 100],
    "Aqua": [hue: 50, saturation: 100, level: 100],
    "Sky Blue": [hue: 53, saturation: 91, level: 100],
    "Royal Blue": [hue: 62, saturation: 75, level: 100],
    "Blue": [hue: 65, saturation: 100, level: 100],
    "Navy Blue": [hue: 61, saturation: 100, level: 100],
    "Indigo": [hue: 73, saturation: 100, level: 100],
    "Lavender": [hue: 75, saturation: 35, level: 100],
    "Purple": [hue: 77, saturation: 100, level: 100],
    "Magenta": [hue: 82, saturation: 100, level: 100]
];

@Field static final List WARM_COLORS = ["White", "Warm White", "Peach", "Yellow", "Gold", "Amber", "Orange", "Safety Orange",
    "Coral", "Red", "Brick Red", "Crimson", "Raspberry", "Hot Pink", "Pink"];
@Field static final List COOL_COLORS = ["Lime", "Pastel Green", "Green", "Mint", "Turquoise", "Aqua", "Sky Blue", "Royal Blue",
    "Blue", "Navy Blue", "Indigo", "Lavender", "Purple", "Magenta"];

// Emoji dots show in any list; real swatches show below once picked.
// Dropdowns only show text (used by Everyday lighting, which shows a swatch beside it).
private Map colorOptions(List names) {
    names.collectEntries{ [(it): it] }
}

private String colorDotHtml(String name, Boolean on = false) {
    "<span style='display:inline-block;width:${on ? 18 : 14}px;height:${on ? 18 : 14}px;border-radius:50%;margin-right:6px;vertical-align:${on ? -4 : -2}px;" +
    "background:${HSVtoRGB(COLORS[name])};border:${on ? "3px solid var(--primary-color, #1565c0)" : "1px solid var(--surface-border, rgba(0,0,0,.25))"};" +
    "box-sizing:border-box;'></span>"
}

// Picked colors are a chip filled with the color itself (readable on dark and light themes); the rest fade back.
private String colorTitleHtml(String name, Boolean on) {
    on ? colorChipHtml(name, true) : "<span style='opacity:.55;'>${colorDotHtml(name)}${name}</span>"
}

private String colorChipHtml(String name, Boolean check, String hexOverride = null) {
    def hex = hexOverride ?: HSVtoRGB(COLORS[name]);
    def r = Integer.parseInt(hex[1..2], 16), g = Integer.parseInt(hex[3..4], 16), b = Integer.parseInt(hex[5..6], 16);
    def ink = (0.299 * r + 0.587 * g + 0.114 * b) > 150 ? "#111" : "#fff";
    "<span style='display:inline-block;padding:2px 10px;border-radius:999px;background:${hex};color:${ink};font-weight:700;" +
    "box-shadow:0 0 0 2px rgba(128,128,128,.75);white-space:nowrap;'>${check ? "<i class='pi pi-check' style='font-size:12px;margin-right:5px;'></i>" : ""}${name}</span>"
}

private String pickedColorsHtml(List picked, List custom = []) {
    if( !picked && !custom ) return hintHtml("Turn on the colors to use. They're used in the order shown.");
    def chips = picked.collect{ colorChipHtml(it, false) } + custom.collect{ colorChipHtml(it.toUpperCase(), false, it) };
    "<div style='font-size:14px;line-height:2;'><span class='font-semibold'>Colors (${chips.size()}):</span> " +
        chips.collect{ "<span style='margin-right:8px;'>${it}</span>" }.join("") + "</div>"
}

// #endregion

void updated() {
	initialize();
    syncLightSlots();
    ensureGateDevice();
    ensureStatusDevice();
    if( !restoreLights ) state.remove("savedLights");
    beginStateMachine();
}

void installed() {
	initialize();
}

void uninstalled() {
    getChildDevices()?.each { deleteChildDevice(it.deviceNetworkId) }
}

void initialize() {
    if( state.deviceIndices instanceof Boolean ) {
        state.deviceIndices = []
    }
    state.nextDeviceIndex = state.nextDeviceIndex ?: 0;
    state.deviceIndices = state.deviceIndices ?: [];
    migrateLightSlots();
    migrateChildHolidays();
    migrateColorPicks();
    migrateTimeMode();
    if( app.label != APP_NAME ) app.updateLabel(APP_NAME);
    if( settings["thisName"] != null ) app.removeSetting("thisName");
    ["holidayIndices", "nextHolidayIndex", "colorIndices", "nextColorIndices", "imported", "editingHolidayIndex", "appType"].each{ state.remove(it) };

    updateSettings();
}

void updateSettings() {
    // Upgrade to triggered/untriggered illumination settings
    ["colorTemperature", "level", "illuminationColor"].each {
        if( settings[it] ) {
            app.updateSetting("triggered" + it[0].toUpperCase() + it[1..-1], settings[it]);
            app.removeSetting(it);
        }
    }

    // Migrate from sunriseTime/sunsetTime to midnight schedule
    unsubscribe(location, "sunriseTime");
    unsubscribe(location, "sunsetTime");
    unsubscribe(location, "systemStart");
    subscribe(location, "systemStart", "recoverSunriseSunset");
    startFixedSchedules();

    if( suspendSwitch != null && suspendSwitchOrientation == null ) {
        suspendSwitchOrientation = true;
    }
}

// #region Event Handlers

void beginStateMachine(event = null) {
    debug("Begin state machine");
    unsubscribe();
    unschedule();
    removeAllInUseGlobalVar();
    state.test = false;
    state.currentHoliday = null;
    state.sequentialIndex = null;

    subscribe(suspendSwitch, "switch", "determineNextLightMode");
    def gate = holidayGateDevice();
    if( gate ) subscribe(gate, "switch", "determineNextLightMode");
    if( suspendVar != null ) {
        subscribe(location, "variable:${suspendVar}", "determineNextLightMode");
        addInUseGlobalVar(suspendVar);
    }
    if( holidayVar != null ) {
        addInUseGlobalVar(holidayVar);
    }
    if( holidayActiveVar != null ) {
        addInUseGlobalVar(holidayActiveVar);
    }
    if( illuminationTriggeredVar != null ) {
        addInUseGlobalVar(illuminationTriggeredVar);
    }

    // Basic subscriptions -- subscribe to switch changes and schedule begin/end
    // of other periods.
    if( !illuminationSwitch || illuminationSwitch.currentValue("switch") == "off" ) {
        subscribe(illuminationSwitch, "switch.on", "beginIlluminationPeriod");
        state.lockIllumination = false;
    }
    else {
        subscribe(illuminationSwitch, "switch.off", "turnOffIllumination");
        // Leave lockIllumination however it already is.
    }

    if( duringIlluminationPeriod() ) {
        manageTriggerSubscriptions(true, false, "triggerIllumination");
        state.illuminationMode = anyIlluminationTriggers();
    }
    state.timeContext = getCurrentOrNextHoliday();
    if( duringHolidayPeriod() ) {
        def possibleHoliday = state.timeContext;
        state.currentHoliday = isDuringHoliday(possibleHoliday) ? possibleHoliday : null;
    }

    // Create schedules for things that don't change
    startFixedSchedules();

    // Listen for mode changes.
    if( illuminationModes || holidayModes ) {
        subscribe(location, "mode", "onModeChange");
    }

    // Listen for hub reboots.
    subscribe(location, "systemStart", "recoverSunriseSunset");

    // Figure out where we go from here.
    recoverSunriseSunset();
}

// The holiday page's Test button.
void testHoliday(holidayId) {
    def child = holidayChild(holidayId);
    if( child == null ) return;
    state.currentHoliday = child;
    state.test = true;
    state.testRestore = true;
    turnOffIllumination();
    beginHolidayPeriod();
    runIn(60, "beginStateMachine");
}

// Called by v1.0.7 holiday apps while they move into this app.
void holidayChanged() {
    runIn(2, "beginStateMachine");
}

Boolean debugEnabled() { debugSpew == true }

private onModeChange(evt) {
    debug("Mode changed to ${location.getMode().toString()}");
    if( duringHolidayPeriod() ) {
        beginHolidayPeriod();
    }
    else {
        endHolidayPeriod();
    }

    if( duringIlluminationPeriod() ) {
        beginIlluminationPeriod();
    }
    else {
        endIlluminationPeriod();
    }
}

void renameVariable(String oldName, String newName) {
    [
        "suspendVar",
        "holidayVar",
        "holidayNameVar",
        "illuminationTriggeredVar"
    ].each {
        if( settings[it] == oldName ) {
            app.updateSetting(it, newName);
            removeInUseGlobalVar(oldName);
            addInUseGlobalVar(newName);
        }
    }
}

private beginHolidayPeriod() {
    debug("Begin holiday period");
    state.currentHoliday = state.currentHoliday ?: getCurrentOrNextHoliday();
    if( state.currentHoliday == null ) {
        debug("No holiday is active");
        // This will call determineNextLightMode() for us.
        endHolidayPeriod();
    }
    else {
        // This will start the lights if the state is set, provided no triggers
        // pre-empt them.
        determineNextLightMode();
    }
}

private conditionalLightUpdate() {
    def child = holidayChild(state.currentHoliday);
    if( child != null && holidayGateOpen() ) {
        debug("Do light update for ${hName(child)}");
        def devs = holidayDevices(child);
        markActive(devs);
        def ids = devs*.id*.toString();
        def keys = state.deviceIndices.collect{ "device${it}" }.findAll{ settings[it] && settings[it].id.toString() in ids };
        // The first update sets every light at once with no fade; later ones fade and stagger as set.
        def display = hDisplay(child);
        if( state.test ) display.stagger = false;
        if( state.freshStart ) {
            display.stagger = false;
            display.fade = 0;
            state.remove("freshStart");
        }
        doLightUpdate(keys, hColorMaps(child), display);
    }
}

private endHolidayPeriod() {
    debug("Not in holiday period");
    state.currentHoliday = null;
    state.lastColors = null;
    unscheduleLightUpdate();
    determineNextLightMode();
}

private unscheduleLightUpdate() {
    unschedule("conditionalLightUpdate");
    unschedule("runHandler");
    unschedule("setColor");
    unschedule("startHolidayDisplay");
}

private setBooleanVarsForState(holidayActive, illuminationTriggered) {
    if( holidayActive ) {
        state.holidayOn = true;
        unschedule("holidayFlagsOff");
        setGlobalVar(holidayVar, true);
        setHolidayStatus(true);
    }
    else holidayFlagsOffSoon();
    setGlobalVar(illuminationTriggeredVar, illuminationTriggered);
}

// Holiday flags turn off 2 s after the lights are handled, so rules that take over run last.
private void holidayFlagsOffSoon() {
    state.holidayOn = false;
    runIn(2, "holidayFlagsOff", [overwrite: true]);
}

void holidayFlagsOff() {
    if( state.holidayOn ) return;
    setGlobalVar(holidayVar, false);
    setHolidayStatus(false);
}

private beginIlluminationPeriod(event = null) {
    if( illuminationSwitch?.getDeviceNetworkId() != null && event?.device?.getDeviceNetworkId() == illuminationSwitch?.getDeviceNetworkId() ) {
        if( !state.illuminationMode ) {
            state.lockIllumination = true;
        }
        else {
            debug("Ignoring duplicate switch trigger");
            return;
        }
    }

    debug("Begin illumination period" + (event ? " after ${event.device} sent ${event.value}" : ""));
    // Subscribe to the triggers
    manageTriggerSubscriptions(true, false, "triggerIllumination");

    state.illuminationMode = anyIlluminationTriggers();
    determineNextLightMode();
}

private anyIlluminationTriggers() {
    if( state.lockIllumination ) {
        debug "Illumination staying on due to control switch";
        return true;
    }

    def motion = motionTriggers.any { it.currentValue("motion") == "active" };
    def contact = contactTriggers.any { it.currentValue("contact") == "open" };
    def lock = lockTriggers.any { it.currentValue("lock").startsWith("unlocked") };

    debug "Motion: ${motion}, ${motionTriggers ? motionTriggers*.currentValue("motion") : "none"}";
    debug "Contact: ${contact}, ${contactTriggers ? contactTriggers*.currentValue("contact") : "none"}";
    debug "Lock: ${lock}, ${lockTriggers ? lockTriggers*.currentValue("lock") : "none"}";

    return motion || contact || lock;
}

private endIlluminationPeriod() {
    if( !duringIlluminationPeriod() ) {
        debug("End illumination period");
        turnOffIllumination();
    }
    else {
        debug("Not ending illumination period; still active");
    }
}

private triggerIllumination(event = null) {
    debug("Illumination triggered" + (event ? " after ${event.device} sent ${event.value}" : ""));
    if( appIsSuspended() ) {
        // Stop doing anything
        debug("Suspended; ignoring triggers until released.");
        return;
    }

    state.illuminationMode = true;
    state.lightsActive = true;
    setBooleanVarsForState(false, true);

    // Turn on the illumination switch, but stop listening to on
    unsubscribe(illuminationSwitch, "switch.on");
    illuminationSwitch?.on();
    subscribe(illuminationSwitch, "switch.off", "turnOffIllumination");

    if( powerEveryday && everydayPowerPending() ) return;
    applyIlluminationSettings("triggered");
    otherIlluminationSwitches*.on();

    manageTriggerSubscriptions(false, true, "checkIlluminationOff");
    unschedule("turnOffIllumination");
    unscheduleLightUpdate();
}

private Boolean appIsSuspended() {
    return suspendSwitch?.currentValue("switch") == (suspendSwitchOrientation ? "on" : "off") ||
        ( suspendVar && getGlobalVar(suspendVar)?.value == suspendVarOrientation );
}

private determineNextLightMode(event = null) {
    updateSettings();
    def holidayScheduled = state.currentHoliday != null && (state.test || duringHolidayPeriod());
    def isHoliday = holidayScheduled && holidayGateOpen();
    if( holidayScheduled && !isHoliday ) {
        debug("Holiday switch is off; holiday display held");
        unscheduleLightUpdate();
    }
    def isIllumination = duringIlluminationPeriod();
    def isTriggered = state.illuminationMode ?: false;

    if( appIsSuspended() ) {
        // Stop doing anything
        debug("Suspended; ignoring triggers until released.");
        unscheduleLightUpdate();
        return;
    }

    debug("Determine next light mode: holiday=${isHoliday}, illumination=${isIllumination}, triggered=${isTriggered}");
    if( isIllumination && isTriggered ) {
        triggerIllumination();
        checkIlluminationOff();
    }
    else
    {
        if( illuminationSwitch?.currentValue("switch") == "on" ) {
            debug("Illumination switch is on; turning off");
            illuminationSwitch.off();
        }
        switchesOff(otherIlluminationSwitches);
        if ( isHoliday ) {
            if( state.test || isDuringHoliday(state.currentHoliday) ) {
                debug("Holiday is active");
                setBooleanVarsForState(true, false);

                // We're going to start the display; unless it's static,
                // schedule the updates.
                def child = holidayChild(state.currentHoliday);
                def wait = holidaySwitchesOn(child) ? ((powerUpDelay ?: DEFAULT_POWER_DELAY) as Integer) : 0;
                state.lightsActive = true;
                if( wait > 0 ) {
                    debug("Switches turned on; waiting ${wait}s for lights to power up");
                    state.powerUpUntil = now() + wait * 1000;
                    runIn(wait, "startHolidayDisplay");
                }
                else if( state.powerUpUntil && now() < state.powerUpUntil ) {
                    debug("Lights still powering up; colors start when the wait ends");
                }
                else {
                    startHolidayDisplay();
                }
            }
            else {
                debug("Holiday is not active");
                endHolidayPeriod();
            }
        }
        else if ( isIllumination ) {
            if( !powerEveryday || (state.holidaySwitchOwner != null && state.holidaySwitchOwner != "app") ) holidaySwitchesOff();
            setBooleanVarsForState(false, false);
            if( powerEveryday && everydayPowerPending() ) return;
            applyIlluminationSettings("untriggered");
        }
        else {
            setBooleanVarsForState(false, false);
            lightsOff();
        }
    }
}

private applyIlluminationSettings(String prefix) {
    def mode = settings["${prefix}IlluminationMode"];
    def devices = lightDevices();
    def ctDevices = devices?.findAll { it.hasCapability("ColorTemperature")} ?: [];
    debug("CT-capable devices: ${ctDevices.inspect()}");
    def rgbOnlyDevices = devices?.minus(ctDevices) ?: [];
    debug("RGB-only devices: ${rgbOnlyDevices.inspect()}");
    holidayFlagsOffSoon();

    if( mode == null ) {
        if( prefix == "triggered" ) {
            mode = (
                    ( ctDevices.size() >= devices.size() / 2) &&
                    settings["triggeredColorTemperature"] != null) ?
                CT : RGB;
        }
        else {
            mode = OFF;
        }
    }
    debug("Illumination mode for ${prefix}: ${mode}");

    if( mode == CT || mode == RGB ) markActive(devices);

    switch( mode ) {
        case CT:
            def colorTemperature = settings["${prefix}ColorTemperature"];
            def level = settings["${prefix}Level"];
            if( colorTemperature == null ) {
                warn("No color temperature set for ${prefix} illumination; defaulting to 2700");
                colorTemperature = 2700;
            }
            if( level == null ) {
                warn("No level set for illumination; defaulting to 100");
                level = 100;
            }
            debug("Setting color temperature to ${colorTemperature}K and level to ${level}%");
            ctDevices*.setColorTemperature(colorTemperature, level);
            switchesOff(rgbOnlyDevices);
            state.lightsActive = true;
            break;
        case RGB:
            def colorMap = illuminationColorMap(prefix);
            debug("Setting color to ${colorMap.inspect()}");
            devices*.setColor(colorMap);
            state.lightsActive = true;
            break;
        case OFF:
            lightsOff();
            break;
        default:
            error("Unknown illumination mode: ${mode}");
            break;
    }
}

private checkIlluminationOff(event = null) {
    debug("Checking if illumination is still triggered" + (event ? " after ${event.device} sent ${event.value}" : ""));
    if( !anyIlluminationTriggers() ) {
            debug("No sensor activity detected, switching to untriggered in ${duration} minutes");
            manageTriggerSubscriptions(false, true);
            runIn((duration ?: 0) * 60, "turnOffIllumination");
    }
}

private turnOffIllumination(event = null) {
    if( illuminationSwitch && event?.device?.getDeviceNetworkId() == illuminationSwitch.getDeviceNetworkId() ) {
        if( state.illuminationMode ) {
            state.lockIllumination = false;
        }
        else {
            debug("Ignoring duplicate switch trigger");
            return;
        }
    }
    debug("Illumination not triggered" + (event ? " after ${event.device} sent ${event.value}" : ""));
    state.illuminationMode = false;

    unschedule("turnOffIllumination");
    unsubscribe(illuminationSwitch, "switch.off");
    subscribe(illuminationSwitch, "switch.on", "beginIlluminationPeriod");

    manageTriggerSubscriptions(!duringIlluminationPeriod(), true);
    determineNextLightMode();
}

private dateIsBetweenInclusive(date, start, end) {
    return start && end && (date?.isEqual(start) || date?.isAfter(start)) &&
        (date?.isBefore(end) || date?.isEqual(end));
}

private getHolidayDates(childId) {
    def h = holidayChild(childId);
    def iso = h != null ? hDatesIso(h) : [];
    if( !iso ) return [];
    def startDate = LocalDate.parse(iso[0]);
    def endDate = LocalDate.parse(iso[1]);
    // Display window crossing midnight runs into the next day.
    if( getLocalTime("holidayStop", childId)?.isBefore(getLocalTime("holidayStart", childId)) ) {
        endDate = endDate.plusDays(1);
    }
    return [startDate, endDate];
}

private getCurrentOrNextHoliday() {
    def list = holidayList();
    def current = list.find{ it.active };
    if( current ) {
        debug("Selected holiday: ${current.name}");
        setGlobalVar(holidayNameVar, current.name);
        return current.id;
    }
    setGlobalVar(holidayNameVar, "");
    debug(list ? "Next holiday: ${list[0].name}" : "No holidays");
    return list ? list[0].id : null;
}

// Valid holidays, active first (shortest wins), then by start date.
private List holidayList() {
    def today = LocalDate.now();
    def fmt = DateTimeFormatter.ofPattern("MMM d");
    def list = hIds().findAll{ hOn(it) && hValid(it) }.collect{ c ->
        def d = getHolidayDates(c);
        d ? [id: c, name: hName(c), s: d[0], e: d[1], start: d[0].format(fmt), end: d[1].format(fmt),
             active: dateIsBetweenInclusive(today, d[0], d[1])] : null
    }.findAll{ it };
    return list.sort{ a, b ->
        (b.active <=> a.active) ?:
        (a.active ? Duration.between(a.s.atStartOfDay(), a.e.atStartOfDay()) <=> Duration.between(b.s.atStartOfDay(), b.e.atStartOfDay()) : 0) ?:
        (a.s <=> b.s) ?: (a.e <=> b.e)
    };
}

private lightsOff() {
    unscheduleLightUpdate();
    if( state.lightsActive ) {
        if( !restoreLightStates() ) {
            debug("Turning off lights");
            switchesOff(activeDevices());
        }
        switchesOff(otherIlluminationSwitches);
        holidaySwitchesOff();
        state.lightsActive = false;
        state.remove("activeLightIds");
        state.remove("testRestore");
    }
    holidayFlagsOffSoon();
}

// Starts or refreshes the holiday colors (after any power-up wait).
void startHolidayDisplay() {
    def child = holidayChild(state.currentHoliday);
    if( child == null ) return;
    def display = hDisplay(child);
    state.remove("powerUpUntil");
    state.freshStart = true;
    def moving = display.rotation != STATIC && hColorMaps(child).size() > 1;
    scheduleHandler("conditionalLightUpdate", display.frequency ?: holidayFrequency(), moving && !state.test);
    // A test shows the changes every 10 seconds, lined up only once the lights are on (after any power-up wait).
    unschedule("testColorStep");
    if( state.test && moving ) [10, 20, 30, 40, 50].each { runIn(it, "testColorStep", [overwrite: false]) };
}

void testColorStep() {
    if( state.test ) conditionalLightUpdate();
}

// Turns on this holiday's switches (the app's, its own, or none). True if any were off.
private Boolean holidaySwitchesOn(child) {
    def mode = child != null ? hSwitchMode(child) : "app";
    def owner = mode == "own" ? child.toString() : (mode == "app" ? "app" : null);
    if( state.holidaySwitchOwner != null && state.holidaySwitchOwner.toString() != owner ) holidaySwitchesOff();
    state.holidaySwitchOwner = owner;
    if( mode == "own" ) return hSwitchesOn(child);
    if( mode == "app" ) {
        def off = (switchesForHoliday ?: []).findAll{ it.currentValue("switch") != "on" };
        off*.on();
        noteSwitchesOn(off);
        return off as Boolean;
    }
    return false;
}

// Everyday lighting with power switches: turn them on first, then set the lights once they've powered up.
private Boolean everydayPowerPending() {
    state.lightsActive = true;
    def off = (switchesForHoliday ?: []).findAll{ it.currentValue("switch") != "on" };
    state.holidaySwitchOwner = "app";
    if( off ) {
        off*.on();
        noteSwitchesOn(off);
        def wait = (powerUpDelay ?: DEFAULT_POWER_DELAY) as Integer;
        if( wait > 0 ) {
            debug("Power switches turned on for everyday lighting; waiting ${wait}s");
            state.powerUpUntil = now() + wait * 1000;
            runIn(wait, "everydayPowerReady");
            return true;
        }
        return false;
    }
    return state.powerUpUntil && now() < state.powerUpUntil;
}

void everydayPowerReady() {
    state.remove("powerUpUntil");
    determineNextLightMode();
}

private void noteSwitchesOn(List devs) {
    state.switchesTurnedOn = ((state.switchesTurnedOn ?: []) + devs*.id*.toString()).unique();
}

// After a test only the switches the test turned on go off, so the rest stay as they were.
private void holidaySwitchesOff() {
    def owner = state.holidaySwitchOwner;
    def devs = owner == "app" ? hList(switchesForHoliday) : (holidayChild(owner) != null ? hList(hs(holidayChild(owner), "holidaySwitches")) : []);
    if( state.testRestore ) devs = devs.findAll{ it.id.toString() in (state.switchesTurnedOn ?: []) };
    devs.findAll{ it.currentValue("switch") == "on" }*.off();
    state.remove("holidaySwitchOwner");
    state.remove("switchesTurnedOn");
}

// The lights a holiday uses: all of the app's lights, or the ones picked in the holiday.
private List holidayDevices(child) {
    def all = lightDevices();
    def ids = child != null ? hLightIds(child) : null;
    return ids ? all.findAll{ it.id.toString() in ids*.toString() } : all;
}

// Lights this app has changed since it last let go of them; only these get turned off or restored.
private List activeDevices() {
    def ids = state.activeLightIds;
    def all = lightDevices();
    return ids == null ? all : all.findAll{ it.id.toString() in ids };
}

private void markActive(List devs) {
    captureLightStates(devs);
    def ids = (state.activeLightIds ?: []) as Set;
    ids.addAll(devs*.id*.toString());
    state.activeLightIds = ids as List;
}

private switchesOff(switches) {
    switches.findAll{ it.currentValue("switch") == "on" }*.off();
}

private manageTriggerSubscriptions(active, inactive, handler = null) {
    def triggerTypes =
        [["motion", "active", "inactive"],
         ["contact", "open", "closed"],
         ["lock", "unlocked", "locked"]];

    triggerTypes.each{
        def type = it[0];
        def activeEvent = "${type}.${it[1]}";
        def inactiveEvent = "${type}.${it[2]}";
        if( handler ) {
            if( active ) this.subscribe(settings["${type}Triggers"], activeEvent, handler);
            if( inactive ) this.subscribe(settings["${type}Triggers"], inactiveEvent, handler);
        }
        else {
            if( active ) this.unsubscribe(settings["${type}Triggers"], activeEvent);
            if( inactive ) this.unsubscribe(settings["${type}Triggers"], inactiveEvent);
        }
    }
}

private scheduleSunriseAndSunset(event = null) {
    def now = new Date();
    if( event ) {
        // Patch up legacy install
        updateSettings();
    }

    // Schedule for today's events
    def sunrise = location.sunrise;
    def sunset = location.sunset;

    debug("Got sunrise: ${sunrise} and sunset: ${sunset} from location data");

    // Sunrise/sunset just changed, so schedule the upcoming events...
    PREFIX_AND_HANDLERS.each {
        def prefix = it[0];
        def handler = it[1];
        def targetTime = tval("${prefix}Time");
        if ( [SUNRISE, SUNSET].contains(targetTime) ) {
            def offset = (tval("${prefix}TimeOffset") ?: 0) as Integer;
            def time = targetTime == SUNRISE ? sunrise : sunset;

            // Apply offset
            def scheduleFor = Date.from(time.toInstant().plus(Duration.ofMinutes(offset)));

            if( scheduleFor.after(now) ) {
                debug("Scheduling ${prefix} for ${scheduleFor} (${targetTime} with ${offset} minutes offset)");
                runOnce(scheduleFor, handler);
                return true;
            }
            else {
                debug("Not scheduling ${prefix} for ${scheduleFor}, which is in the past");
                return false;
            }
        }
    }
}

// This runs at midnight and at the end of beginStateMachine()
private void recoverSunriseSunset(event = null) {
    state.timeContext = getCurrentOrNextHoliday();
    scheduleSunriseAndSunset();
    determineNextLightMode();
}

@Field static final List PREFIX_AND_HANDLERS = [
    ["illuminationStart", "beginIlluminationPeriod"],
    ["illuminationStop", "endIlluminationPeriod"],
    ["holidayStart", "beginHolidayPeriod"],
    ["holidayStop", "endHolidayPeriod"]
];

private startFixedSchedules() {
    schedule("15 0 0 * * ?", "recoverSunriseSunset");

    PREFIX_AND_HANDLERS.each {
        def prefix = it[0];
        def handler = it[1];
        if( tval("${prefix}Time") == CUSTOM ) {
            def time = getAsTimeString(prefix);
            if( time ) {
                debug("Scheduling ${handler} for ${time} (custom)");
                schedule(time, handler);
            }
        }
    }
}

// #endregion

// #region Time Helper Functions

private getMaxTimePeriod(prefix, startStop, ctx = null) {
    def modesActive = (settings["${prefix}Modes"]?.size() ?: 0) > 0;
    def time = getLocalTime("${prefix}${startStop}", ctx);
    if( time && !modesActive ) return time;
    return startStop == "Start" ? LocalTime.MIDNIGHT : LocalTime.MAX;
}

private isDuringHoliday(currentHoliday) {
    def dates = getHolidayDates(currentHoliday);
    if( !dates ) return false;
    def startTime = LocalDateTime.of(dates[0], getMaxTimePeriod("holiday", "Start", currentHoliday));
    def endTime = LocalDateTime.of(dates[1], getMaxTimePeriod("holiday", "Stop", currentHoliday));
    def now = LocalDateTime.now();

    return now.isAfter(startTime) && now.isBefore(endTime);
}

private getAsTimeString(prefix) {
    def custom = tval("${prefix}TimeCustom");
    if( !custom ) return null;
    def f = new SimpleDateFormat("m H");
    f.setTimeZone(location.timeZone);
    return "0 " + f.format(timeToday(custom, location.timeZone)) + " * * ?";
}

private Boolean duringHolidayPeriod() {
    return duringPeriod("holiday");
}

private Boolean duringIlluminationPeriod() {
    return duringPeriod("illumination") || state.lockIllumination;
}

private Boolean duringPeriod(prefix) {
    def beginTime = getLocalTimeToday("${prefix}Start");
    def endTime = getLocalTimeToday("${prefix}Stop");
    def activeModes = settings["${prefix}Modes"];

    if( activeModes?.contains(location.getMode().toString()) ) {
        return true;
    }

    if( !beginTime || !endTime ) {
        if( !activeModes ) {
            debug("No ${prefix} time set; ${beginTime} - ${endTime}");
        }
        return false;
    }

    def reverseResults = endTime < beginTime;
    if( reverseResults ) (beginTime, endTime) = [endTime, beginTime];

    def now = LocalDateTime.now();
    def result = now.isAfter(beginTime) && now.isBefore(endTime);
    return reverseResults ? !result : result;
}

private LocalDateTime getLocalTimeToday(prefix) {
    def localTime = getLocalTime(prefix);
    if( localTime ) {
        return LocalDateTime.of(LocalDate.now(), localTime);
    }
    else {
        return null;
    }
}

private LocalDateTime getNextLocalTime(prefix) {
    def today = getLocalTimeToday(prefix);
    if( today && LocalDateTime.now().isAfter(today) ) {
        return today.plusDays(1);
    }
    else {
        return today;
    }
}

// A setting for the holiday schedule, from the holiday's own times when it has them. ctx is a holiday id
// (null means the holiday in context: showing now or next up).
private tval(String key, ctx = null) {
    def group = key.startsWith("holidayStart") ? "holidayStart" : (key.startsWith("holidayStop") ? "holidayStop" : null);
    if( group == null ) return settings[key];
    def h = holidayChild(ctx != null ? ctx : state.timeContext);
    if( h != null && hTimeComplete(h, group) ) return hs(h, key);
    if( settings["${group}Time"] ) return settings[key];
    switch( key ) {
        case "holidayStartTime": return SUNSET;
        case "holidayStopTime": return CUSTOM;
        case "holidayStopTimeCustom": return defaultStopTime();
        default: return null;
    }
}

// A holiday's own From or Until counts once it's finished (a specific time needs the time picked).
private Boolean hTimeComplete(id, String group) {
    def v = hs(id, "${group}Time");
    return v && (v != CUSTOM || hs(id, "${group}TimeCustom"));
}

// 11:00 PM today, in the hub's time format.
private String defaultStopTime() {
    def f = new SimpleDateFormat("yyyy-MM-dd'T'23:00:00.000Z");
    f.setTimeZone(location.timeZone);
    return f.format(new Date());
}

// "Sunset -15 min to 11:00 PM" for a holiday (or -1 for the default schedule).
private String holidayTimesText(ctx) {
    def t = { String pre ->
        def v = tval("${pre}Time", ctx);
        if( !v ) return null;
        if( v == CUSTOM ) {
            def custom = tval("${pre}TimeCustom", ctx);
            if( !custom ) return null;
            def f = new SimpleDateFormat("h:mm a");
            f.setTimeZone(location.timeZone);
            return f.format(timeToday(custom, location.timeZone));
        }
        def off = (tval("${pre}TimeOffset", ctx) ?: 0) as Integer;
        return TIME_OPTIONS[v] + (off ? " ${off > 0 ? "+" : ""}${off} min" : "");
    };
    def a = t("holidayStart"), b = t("holidayStop");
    return a && b ? "${a} to ${b}" : "times not set";
}

// v1.0.14 and earlier: "Same as the app" holidays drop any leftover own times; the choice itself goes away.
private void migrateTimeMode() {
    hIds().each { id ->
        def m = hs(id, "holidayTimeMode");
        if( m == null ) return;
        if( m != "own" ) {
            ["Start", "Stop"].each{ w -> ["", "Custom", "Offset"].each{ x -> app.removeSetting(hk(id, "holiday${w}Time${x}")) } };
        }
        app.removeSetting(hk(id, "holidayTimeMode"));
    };
}

private LocalTime getLocalTime(prefix, ctx = null) {
    def offset = (tval("${prefix}TimeOffset", ctx) ?: 0) as Integer;
    def result;
    switch( tval("${prefix}Time", ctx) ) {
        case SUNRISE:
            result = location.sunrise;
            break;
        case SUNSET:
            result = location.sunset;
            break;
        case CUSTOM:
            def custom = tval("${prefix}TimeCustom", ctx);
            result = custom ? timeToday(custom, location.timeZone) : null;
            break;
        default:
            return null;
    }
    if( result ) {
        def f = new SimpleDateFormat("HH:mm:ss");
        f.setTimeZone(location.timeZone);
        return LocalTime.parse(f.format(result)).plusMinutes(offset);
    }
    return null;
}

// #endregion

// #region Holidays (kept inside this app, each with its own page)

private List hIds() { (state.hIds ?: []).collect{ it as Integer } }
private String hk(id, String key) { "h${id}_${key}" }
private hs(id, String key) { settings[hk(id, key)] }
private holidayChild(id) {
    def n = id?.toString()?.isInteger() ? (id.toString() as Integer) : null;
    return n != null && n in hIds() ? n : null;
}

private Integer hAdd() {
    def id = (state.hNext ?: 1) as Integer;
    state.hNext = id + 1;
    state.hIds = hIds() + [id];
    return id;
}

private void hRemove(id) {
    id = id as Integer;
    if( state.holidaySwitchOwner?.toString() == id.toString() ) holidaySwitchesOff();
    if( state.currentHoliday?.toString() == id.toString() ) state.remove("currentHoliday");
    settings.keySet().toList().findAll{ it.startsWith("h${id}_") }.each{ app.removeSetting(it) };
    state.hIds = hIds() - [id];
}

// A holiday that was added but never set up.
private Boolean hBlank(id) { !hs(id, "holidayPresetKey") && !hs(id, "holidayName") && !hs(id, "holidayEndType") }

private String hMode(id) { hs(id, "holidayMode") ?: MODE_PRESET }

// Turned-off holidays stay in the app but don't show and are grouped out of the way.
private Boolean hOn(id) { hs(id, "holidayUse") != false }

private Boolean hIsSpan(id) {
    hMode(id) == MODE_PRESET ? PRESETS[hs(id, "holidayPresetKey")]?.start != null : hs(id, "holidaySpan") == true
}

private String hName(id) {
    hs(id, "holidayName") ?: (hMode(id) == MODE_PRESET ? PRESETS[hs(id, "holidayPresetKey")]?.name : null)
}

private List hList(value) { value instanceof Collection ? value.toList() : (value != null ? [value] : []) }

private String colorKey(String name) { "c" + name.replaceAll(/[^A-Za-z]/, "") }

private List hPickedNames(id) {
    (WARM_COLORS + COOL_COLORS).findAll{ hs(id, colorKey(it)) == true } ?:
        (hList(hs(id, "holidayColorsWarm")) + hList(hs(id, "holidayColorsCool")))
}

List hColorMaps(id) {
    namedColorMaps(hPickedNames(id)) + hexList(hs(id, "holidayCustomColors")).collect{ hexToHsv(it) }
}

// Color lists from v1.0.10 and earlier become one checkbox per color.
private void migrateColorPicks() {
    hIds().each { id ->
        def names = hList(hs(id, "holidayColorsWarm")) + hList(hs(id, "holidayColorsCool"));
        if( hs(id, "holidayColorsWarm") == null && hs(id, "holidayColorsCool") == null ) return;
        names.findAll{ COLORS[it] }.each{ app.updateSetting(hk(id, colorKey(it)), [type: "bool", value: true]) };
        app.removeSetting(hk(id, "holidayColorsWarm"));
        app.removeSetting(hk(id, "holidayColorsCool"));
    };
}

Map hDisplay(id) {
    def f = hs(id, "holidayFrequency");
    return [
        alignment: hs(id, "holidayAlignment") == null ? true : hs(id, "holidayAlignment"),
        rotation: hs(id, "holidayRotation") ?: STATIC,
        stagger: hs(id, "holidayStagger") ?: false,
        frequency: f && f != FREQ_DEFAULT ? f.toString() : null,
        fade: (hs(id, "holidayFade") ?: DEFAULT_FADE) as BigDecimal
    ];
}

// Own start and stop settings (keys match the app's), or null to use the app schedule.
private List hLightIds(id) {
    if( hs(id, "holidayLightsMode") != "some" ) return null;
    def list = hList(hs(id, "holidayLightIds"));
    return list ? list*.toString() : null;
}

private String hSwitchMode(id) { hs(id, "holidaySwitchMode") ?: "app" }

// True if any switch was off, so the app waits for lights to power up.
private Boolean hSwitchesOn(id) {
    def off = hList(hs(id, "holidaySwitches")).findAll{ it.currentValue("switch") != "on" };
    off*.on();
    noteSwitchesOn(off);
    return off as Boolean;
}

private void hSwitchesOff(id) {
    hList(hs(id, "holidaySwitches")).findAll{ it.currentValue("switch") == "on" }*.off();
}

private Boolean hValid(id) {
    return hName(id) && specValid(hDateSpec(id, "End")) && (!hIsSpan(id) || specValid(hDateSpec(id, "Start")));
}

// [start, end] as ISO dates for the current or next occurrence, before any time-of-day adjustment.
private List hDatesIso(id) {
    if( !hValid(id) ) return [];
    try {
        def today = LocalDate.now();
        def y = today.getYear();
        def start = hDate(id, "Start", y);
        def end = hDate(id, "End", y);
        if( !start || !end ) return [];
        if( end.isBefore(start) ) {
            if( today.isBefore(end) ) start = hDate(id, "Start", y - 1);
            else end = hDate(id, "End", y + 1);
        }
        if( end.isBefore(today) ) {
            start = hDate(id, "Start", start.getYear() + 1);
            end = hDate(id, "End", end.getYear() + 1);
        }
        return [start.toString(), end.toString()];
    }
    catch( Exception ex ) {
        log.error "${hName(id)}: date error ${ex}";
        return [];
    }
}

private String hDescribe(id) {
    def text = hIsSpan(id) ? "${specText(hDateSpec(id, "Start"))} to ${specText(hDateSpec(id, "End"))}" : specText(hDateSpec(id, "End"));
    if( !hIsSpan(id) && hs(id, "holidayDayBefore") == true ) text += ", plus the evening before";
    return text;
}

private void holidayHref(id, Map entry) {
    href name: "hol${id}", page: "holidayPage", params: [id: id.toString()], width: 4,
        title: hName(id) ?: "New holiday", description: hSummary(id, entry)
}

// One short line under each holiday on the main page.
private String hSummary(id, Map entry) {
    if( !hOn(id) ) return "Off";
    if( !hValid(id) ) return "Not set up yet";
    if( !hColorMaps(id) ) return "Pick colors";
    def when = entry ? (entry.start == entry.end ? entry.start : "${entry.start} to ${entry.end}") : hDescribe(id);
    return (entry?.active ? "Today, " : "") + when + " \u00B7 " + holidayTimesText(id);
}

// Called by "Add holidays from a list". They start turned off; turn on the ones you want. Not shown on the page being built, so settings save directly.
private void hImportPreset(id, String key) {
    def p = PRESETS[key];
    if( !p ) return;
    app.updateSetting(hk(id, "holidayMode"), [type: "enum", value: MODE_PRESET]);
    app.updateSetting(hk(id, "holidayPresetKey"), [type: "enum", value: key]);
    app.updateSetting(hk(id, "holidayUse"), [type: "bool", value: false]);
    app.updateSetting(hk(id, "holidayDayBefore"), [type: "bool", value: false]);
    app.updateSetting(hk(id, "holidayRotation"), [type: "enum", value: p.pattern]);
    app.updateSetting(hk(id, "holidayAlignment"), [type: "bool", value: true]);
    app.updateSetting(hk(id, "holidayStagger"), [type: "bool", value: p.pattern == RANDOM]);
    p.colors.findAll{ COLORS[it] }.each{ app.updateSetting(hk(id, colorKey(it)), [type: "bool", value: true]) };
}

// Built-in holidays already in the app.
private List hPresetKeys() {
    hIds().findAll{ hMode(it) == MODE_PRESET }.collect{ hs(it, "holidayPresetKey") }.findAll{ it }*.toString()
}

// Holidays from v1.0.7 and earlier were child apps; they move into this app once, then the child apps are removed.
private void migrateChildHolidays() {
    def kids = getChildApps() ?: [];
    if( !kids ) return;
    def owner = state.holidaySwitchOwner;
    if( owner != null && owner != "app" ) {
        try { kids.find{ it.id.toString() == owner.toString() }?.switchesOff() } catch( Exception ex ) { }
        state.remove("holidaySwitchOwner");
    }
    kids.each { c ->
        try {
            def data = c.exportHoliday();
            def id = hAdd();
            data.each { k, v -> app.updateSetting(hk(id, k.toString()), v) };
            deleteChildApp(c.id);
            log.info "${APP_NAME}: moved ${c.label} into the app";
        }
        catch( Exception ex ) {
            log.warn "${APP_NAME}: couldn't move ${c.label} into the app: ${ex}";
        }
    };
    ["currentHoliday", "timeContext"].each{ state.remove(it) };
}

// One date rule as a map (t, m, d, o, w, s, off), from the built-in holiday or the custom fields.
private Map hDateSpec(id, String which) {
    if( hMode(id) == MODE_PRESET ) {
        def p = PRESETS[hs(id, "holidayPresetKey")];
        return p ? (which == "Start" ? p.start : p.end) : null;
    }
    def key = "holiday${which}";
    def t = hs(id, "${key}Type");
    if( !t ) return null;
    return [t: t, m: unarray(hs(id, "${key}Month")), d: hs(id, "${key}Day"), o: unarray(hs(id, "${key}Ordinal"))?.toString(),
        w: unarray(hs(id, "${key}Weekday")), s: unarray(hs(id, "${key}Special")), off: (hs(id, "${key}Offset") ?: 0) as Integer];
}

private Boolean specValid(Map spec) {
    if( !spec || !(spec.t in [ORDINAL, FIXED, SPECIAL]) ) return false;
    if( spec.t == SPECIAL ) return spec.s in SPECIALS.keySet();
    if( !spec.m ) return false;
    if( spec.t == ORDINAL ) return spec.o && spec.w;
    return spec.d != null;
}

private LocalDate hDate(id, String which, int year) {
    if( which == "Start" && !hIsSpan(id) ) {
        def end = hDate(id, "End", year);
        return hs(id, "holidayDayBefore") == true ? end?.minusDays(1) : end;
    }
    return specDate(hDateSpec(id, which), year);
}

private LocalDate specDate(Map spec, int year) {
    if( !specValid(spec) ) return null;
    LocalDate result;
    switch( spec.t ) {
        case FIXED:
            result = LocalDate.of(year, Month.valueOf(spec.m), spec.d as Integer);
            break;
        case ORDINAL:
            result = LocalDate.of(year, Month.valueOf(spec.m), 15)
                .with(dayOfWeekInMonth(Integer.parseInt(spec.o), DayOfWeek.valueOf(spec.w)));
            break;
        case SPECIAL:
            switch( spec.s ) {
                case "easter": result = easterForYear(year); break;
                case "passover": result = passoverForYear(year); break;
                case "roshHashanah": result = roshHashanahForYear(year); break;
            }
            break;
    }
    return result?.plusDays((spec.off ?: 0) as Integer);
}

// Picker options in calendar order, with how each date is worked out.
private List presetOptions() {
    PRESETS.collect { k, p ->
        def when = (p.start ? "${specText(p.start)} to ${specText(p.end)}" : specText(p.end));
        [(k): "${p.name} (${when == p.name ? "changes every year" : when})"]
    }
}

private String specText(Map spec) {
    if( !specValid(spec) ) return "date not set";
    def pre = "";
    def off = (spec.off ?: 0) as Integer;
    if( off ) pre = "${Math.abs(off)} day${Math.abs(off) > 1 ? "s" : ""} ${off > 0 ? "after" : "before"} ";
    if( spec.t == SPECIAL ) return pre + SPECIALS[spec.s];
    def month = Month.valueOf(spec.m).getDisplayName(java.time.format.TextStyle.FULL, Locale.US);
    if( spec.t == ORDINAL ) {
        def day = DayOfWeek.valueOf(spec.w).getDisplayName(java.time.format.TextStyle.FULL, Locale.US);
        return pre + "${ORDINALS[spec.o]} ${day} of ${month}";
    }
    return pre + "${month} ${spec.d}";
}

private unarray(thing) {
    return thing instanceof List ? thing[0] : thing;
}

@Field static final String MODE_PRESET = "preset";
@Field static final String MODE_CUSTOM = "custom";
@Field static final String FREQ_DEFAULT = "default";
@Field static final String DEFAULT_FADE = "2";
@Field static final Map FADE_OPTIONS = ["0": "No blend, switch instantly", "1": "1 second", "2": "2 seconds", "3": "3 seconds",
    "5": "5 seconds", "10": "10 seconds"];

@Field static final Map PRESETS = [
    newYearsDay:     [name: "New Year's Day", end: [t: "fixed", m: "JANUARY", d: 1], colors: ["White", "Amber"], pattern: "random"],
    epiphany:        [name: "Epiphany", end: [t: "fixed", m: "JANUARY", d: 6], colors: ["Amber", "Purple"], pattern: "static"],
    mlkDay:          [name: "Martin Luther King Jr. Day", end: [t: "ordinal", m: "JANUARY", o: "3", w: "MONDAY"], colors: ["Red", "White", "Blue"], pattern: "static"],
    valentines:      [name: "Valentine's Day", end: [t: "fixed", m: "FEBRUARY", d: 14], colors: ["Red", "Pink", "Raspberry"], pattern: "random"],
    presidentsDay:   [name: "Presidents Day", end: [t: "ordinal", m: "FEBRUARY", o: "3", w: "MONDAY"], colors: ["Red", "White", "Blue"], pattern: "random"],
    mardiGras:       [name: "Mardi Gras", end: [t: "special", s: "easter", off: -47], colors: ["Purple", "Green", "Yellow"], pattern: "random"],
    ashWednesday:    [name: "Ash Wednesday", end: [t: "special", s: "easter", off: -46], colors: ["Purple"], pattern: "static"],
    stPatricks:      [name: "St. Patrick's Day", end: [t: "fixed", m: "MARCH", d: 17], colors: ["Green", "Pastel Green"], pattern: "static"],
    palmSunday:      [name: "Palm Sunday", end: [t: "special", s: "easter", off: -7], colors: ["Green"], pattern: "static"],
    holyWeek:        [name: "Holy Week", start: [t: "special", s: "easter", off: -7], end: [t: "special", s: "easter", off: -1], colors: ["Purple"], pattern: "static"],
    goodFriday:      [name: "Good Friday", end: [t: "special", s: "easter", off: -2], colors: ["Red"], pattern: "static"],
    easter:          [name: "Easter", end: [t: "special", s: "easter"], colors: ["White", "Amber"], pattern: "static"],
    passover:        [name: "Passover", start: [t: "special", s: "passover", off: -1], end: [t: "special", s: "passover", off: 7], colors: ["Blue", "White"], pattern: "static"],
    cincoDeMayo:     [name: "Cinco de Mayo", end: [t: "fixed", m: "MAY", d: 5], colors: ["Green", "White", "Red"], pattern: "random"],
    mothersDay:      [name: "Mother's Day", end: [t: "ordinal", m: "MAY", o: "2", w: "SUNDAY"], colors: ["Pink", "Magenta"], pattern: "static"],
    memorialDay:     [name: "Memorial Day", end: [t: "ordinal", m: "MAY", o: "-1", w: "MONDAY"], colors: ["Red", "White", "Blue"], pattern: "static"],
    pentecost:       [name: "Pentecost", end: [t: "special", s: "easter", off: 49], colors: ["Red"], pattern: "static"],
    prideMonth:      [name: "Pride Month", start: [t: "fixed", m: "JUNE", d: 1], end: [t: "fixed", m: "JUNE", d: 30], colors: ["Red", "Orange", "Yellow", "Green", "Blue", "Purple"], pattern: "sequential"],
    fathersDay:      [name: "Father's Day", end: [t: "ordinal", m: "JUNE", o: "3", w: "SUNDAY"], colors: ["Blue", "Sky Blue"], pattern: "static"],
    juneteenth:      [name: "Juneteenth", end: [t: "fixed", m: "JUNE", d: 19], colors: ["Red", "White", "Blue"], pattern: "random"],
    independenceDay: [name: "Independence Day", end: [t: "fixed", m: "JULY", d: 4], colors: ["Red", "White", "Blue"], pattern: "random"],
    laborDay:        [name: "Labor Day", end: [t: "ordinal", m: "SEPTEMBER", o: "1", w: "MONDAY"], colors: ["Red", "White", "Blue"], pattern: "static"],
    roshHashanah:    [name: "Rosh Hashanah", end: [t: "special", s: "roshHashanah"], colors: ["Red", "White"], pattern: "static"],
    yomKippur:       [name: "Yom Kippur", end: [t: "special", s: "roshHashanah", off: 9], colors: ["White"], pattern: "static"],
    halloween:       [name: "Halloween", end: [t: "fixed", m: "OCTOBER", d: 31], colors: ["Orange", "Purple"], pattern: "random"],
    veteransDay:     [name: "Veterans Day", end: [t: "fixed", m: "NOVEMBER", d: 11], colors: ["Red", "White", "Blue"], pattern: "static"],
    thanksgiving:    [name: "Thanksgiving", end: [t: "ordinal", m: "NOVEMBER", o: "4", w: "THURSDAY"], colors: ["Orange", "Amber"], pattern: "static"],
    christmasSeason: [name: "Christmas Season", start: [t: "ordinal", m: "NOVEMBER", o: "4", w: "THURSDAY", off: 1], end: [t: "fixed", m: "DECEMBER", d: 26], colors: ["Red", "Green", "White"], pattern: "random"],
    christmasEve:    [name: "Christmas Eve", end: [t: "fixed", m: "DECEMBER", d: 24], colors: ["Red", "Green", "Warm White"], pattern: "random"],
    christmas:       [name: "Christmas Day", end: [t: "fixed", m: "DECEMBER", d: 25], colors: ["Red", "Green"], pattern: "random"],
    newYearsEve:     [name: "New Year's Eve", end: [t: "fixed", m: "DECEMBER", d: 31], colors: ["White", "Amber", "Purple"], pattern: "random"]
]

private static easterForYear(int Y) {
        float A, B, C, P, Q, M, N, D, E;

        // All calculations done
        // on the basis of
        // Gauss Easter Algorithm
        //
        // Taken from https://www.geeksforgeeks.org/how-to-calculate-the-easter-date-for-a-given-year-using-gauss-algorithm/
        A = Y % 19;
        B = Y % 4;
        C = Y % 7;
        P = (float)Math.floor(Y / 100);
        Q = (float)Math.floor(
            (13 + 8 * P) / 25);
        M = (15 - Q + P - P / 4) % 30;
        N = (4 + P - P / 4) % 7;
        D = (19 * A + M) % 30;
        E = (2 * B + 4 * C + 6 * D + N) % 7;
        int days = (int)(22 + D + E);

        // A corner case,
        // when D is 29
        if ((D == 29) && (E == 6)) {
            return LocalDate.of(Y, 4, 19);
        }
        // Another corner case,
        // when D is 28
        else if ((D == 28) && (E == 6)) {
            return LocalDate.of(Y, 4, 18);
        }
        else {

            // If days > 31, move to April
            // April = 4th Month
            if (days > 31) {
                return LocalDate.of(Y, 4, days-31);
            }
            // Otherwise, stay on March
            // March = 3rd Month
            else {
                return LocalDate.of(Y, 3, days);
            }
        }
}

private static LocalDate passoverForYear(int Y) {
    // Taken from https://webspace.science.uu.nl/~gent0113/easter/easter_text2a.htm
    int MH, DH;
    float A,B,P,S,Q,R,C,DMH;

    A = (12*Y + 12) % 19;
    B = Y % 4;
    S = (5*(1979335 - 313*Y)+(765433 * A))/492480 + B/4;
    Q = (float) Math.floor(S);
    R = S - Q;
    C = (Q + 3*Y + 5*B + 1) % 7;

    float diff_jg = (float) Math.floor(Y/100) - (float) Math.floor(Y/400)-2;

    DMH = Q + diff_jg + 92;
    P = 0;
    if((C == 2) || (C == 4) || (C == 6)) P=1;           // because of Adu
    if((C == 1) && (A > 6) && (R > 1366/2160)) P=2;     // because of Gatarad
    if((C == 0) && (A > 11) && (R > 23268/25920)) P=1;  // because of Batu Thakpad

    DMH += P;
    MH = (int) Math.floor((DMH - 62)/30.6);
    DH = (int) Math.floor(DMH - 62 - 30.6*MH) + 1;
    MH += 2;

    return LocalDate.of(Y, MH, 1).plusDays(DH - 1);
}

private static LocalDate roshHashanahForYear(int year) {
    // Taken from https://quasar.as.utexas.edu/BillInfo/ReligiousCalendars.html
    int Y = year - 1900;
    int G = year % 19 + 1;
    int S = (11*G - 6) % 30;

    double nPlusFrac = 6.057778996 + 1.554241797*((12*G) % 19) + 0.25*(Y%4) - 0.003177794*Y;

    int N = (int) Math.floor(nPlusFrac);
    double fraction = nPlusFrac - N;

    LocalDate tentative = LocalDate.of(year, Month.SEPTEMBER, 1).plusDays(N - 1);

    switch(tentative.getDayOfWeek()) {
        case DayOfWeek.SUNDAY:
        case DayOfWeek.WEDNESDAY:
        case DayOfWeek.FRIDAY:
            return tentative.plusDays(1);
        case DayOfWeek.MONDAY:
            return tentative.plusDays((fraction > 0.898 && (12 * G) % 19 > 11) ? 1 : 0);
        case DayOfWeek.TUESDAY:
            return tentative.plusDays((fraction > 0.633 && (12 * G) % 19 > 6) ? 2 : 0);
        default:
            return tentative;
    }
}

// #endregion

// #region Constants

// UI Elements
@Field static final Map ORDINALS = [
    "1": "First",
    "2": "Second",
    "3": "Third",
    "4": "Fourth",
    "5": "Fifth",
    "-1": "Last"
]

@Field static final Map TIME_OPTIONS = [
    sunrise: "Sunrise",
    sunset:  "Sunset",
    custom:  "Set time"
];

@Field static final Map SPECIALS = [
    "easter": "Easter",
    "passover": "Passover",
    "roshHashanah": "Rosh Hashanah",
    // Others to be added later
]
@Field static final String ORDINAL = "ordinal";
@Field static final String FIXED = "fixed";
@Field static final String SPECIAL = "special";

@Field static final String SUNRISE = "sunrise";
@Field static final String SUNSET = "sunset";
@Field static final String CUSTOM = "custom";

@Field static final String OFF = "Off";
@Field static final String CT = "Color Temperature";
@Field static final String RGB = "RGB Color";

// Can't be constants because they reference other fields, but effectively constants.
// #endregion

// #region Light selection, restore and holiday switch

@Field static final String APP_VERSION = "1.1.2";
@Field static final String APP_NAME = "Holiday Lighting Plus";
@Field static final String PAYPAL_URL = "https://www.paypal.com/paypalme/jdthomas24?locale.x=en_US&country.x=US";
@Field static final String GATE_NONE = "none";
@Field static final String DEFAULT_FREQ = "5";
@Field static final String DEFAULT_POWER_DELAY = "5";
@Field static final Map POWER_DELAYS = ["0": "No wait", "3": "3 seconds", "5": "5 seconds", "10": "10 seconds", "15": "15 seconds", "30": "30 seconds"];

private String holidayFrequency() { (frequency ?: DEFAULT_FREQ).toString() }

// Used by the holiday pages.
Map lightChoices() { lightDevices().collectEntries{ [(it.id.toString()): it.displayName] } }
String appSwitchNames() { (switchesForHoliday ?: [])*.displayName.join(", ") }
String appScheduleText() { holidayScheduleTimes() }

// Shown in each holiday's "Change every" list.
String defaultFrequencyText() { FREQ_OPTIONS.find{ it.key.toString() == holidayFrequency() }?.value ?: "5 minutes" }
@Field static final String GATE_EXISTING = "existing";
@Field static final String GATE_VIRTUAL = "virtual";

// The single multi-select list is the source of truth; the deviceN slots are kept
// in step because color-tools addresses lights by setting name.
private List lightDevices() {
    def sel = settings["holidayLights"];
    if( sel != null ) return (sel instanceof Collection ? sel : [sel]).findAll{ it };
    if( state.lightsListSet ) return [];   // list was used, then cleared
    return (state.deviceIndices ?: []).collect{ settings["device${it}"] }.findAll{ it };
}

// One time: move lights picked the old way (one per slot) into the new list.
private void migrateLightSlots() {
    if( state.lightsMigrated ) return;
    state.lightsMigrated = true;
    if( settings["holidayLights"] == null ) {
        def ids = (state.deviceIndices ?: []).collect{ settings["device${it}"]?.id?.toString() }.findAll{ it };
        if( ids ) app.updateSetting("holidayLights", [type: "capability.colorControl", value: ids]);
    }
}

private void syncLightSlots() {
    if( !state.lightsMigrated ) return;
    if( settings["holidayLights"] != null ) state.lightsListSet = true;
    def want = lightDevices().collect{ it.id.toString() };
    def have = (state.deviceIndices ?: []).collect{ settings["device${it}"]?.id?.toString() };
    if( want == have ) return;
    (state.deviceIndices ?: []).each{ app.removeSetting("device${it}") };
    def indices = [];
    want.eachWithIndex{ id, i ->
        app.updateSetting("device${i}", [type: "capability.colorControl", value: id]);
        indices << i;
    };
    state.deviceIndices = indices;
    state.nextDeviceIndex = indices.size();
    debug("Light slots synced: ${want}");
}

private void captureLightStates(List devs) {
    if( !restoreLights && !state.testRestore ) return;
    def saved = state.savedLights ?: [:];
    devs.findAll{ !saved.containsKey(it.id.toString()) }.each{ d ->
        saved[d.id.toString()] = [
            sw: d.currentValue("switch"), lvl: d.currentValue("level"),
            mode: d.currentValue("colorMode"), hue: d.currentValue("hue"),
            sat: d.currentValue("saturation"), ct: d.currentValue("colorTemperature")
        ];
    };
    state.savedLights = saved;
}

// Returns true if it restored, false if restore is off or nothing was saved.
private Boolean restoreLightStates() {
    def saved = state.savedLights;
    if( (!restoreLights && !state.testRestore) || !saved ) return false;
    unscheduleLightUpdate();
    lightDevices().findAll{ saved.containsKey(it.id.toString()) }.each{ d ->
        def s = saved[d.id.toString()];
        if( s.sw != "on" ) {
            d.off();
        }
        else if( s.mode == "CT" && s.ct != null && d.hasCapability("ColorTemperature") ) {
            d.setColorTemperature(s.ct as Integer, (s.lvl ?: 100) as Integer);
        }
        else if( s.hue != null && s.sat != null ) {
            d.setColor([hue: s.hue, saturation: s.sat, level: s.lvl ?: 100]);
        }
        else if( s.lvl != null && d.hasCapability("SwitchLevel") ) {
            d.setLevel(s.lvl as Integer);
        }
        else {
            d.on();
        }
    };
    state.remove("savedLights");
    debug("Restored light states");
    return true;
}

private String gateDni() { "holidayGate-${app.id}" }

private holidayGateDevice() {
    switch( holidayGateType ) {
        case GATE_EXISTING: return holidayGateSwitch;
        case GATE_VIRTUAL: return getChildDevice(gateDni());
        default: return null;
    }
}

// Tests always run; with no switch set the schedule alone decides.
private Boolean holidayGateOpen() {
    if( state.test ) return true;
    def gate = holidayGateDevice();
    return gate == null || gate.currentValue("switch") == "on";
}

private String statusDni() { "holidayStatus-${app.id}" }

private void ensureStatusDevice() {
    def d = getChildDevice(statusDni());
    if( !statusSwitchOn ) {
        if( d ) deleteChildDevice(statusDni());
        return;
    }
    if( d ) return;
    try {
        d = addChildDevice("hubitat", "Virtual Switch", statusDni(),
            [name: "Holiday Lights Active", label: "Holiday Lights Active", isComponent: false]);
        d.off();
    }
    catch( Exception ex ) {
        error("Couldn't create the Holiday Lights Active switch: ${ex}");
    }
}

// Mirrors whether holiday lights are showing; tests leave it alone so they don't trigger other rules.
private void setHolidayStatus(Boolean on) {
    if( state.test ) return;
    def d = getChildDevice(statusDni());
    if( d && d.currentValue("switch") != (on ? "on" : "off") ) {
        on ? d.on() : d.off();
    }
}

private void ensureGateDevice() {
    if( holidayGateType != GATE_VIRTUAL || getChildDevice(gateDni()) ) return;
    try {
        addChildDevice("hubitat", "Virtual Switch", gateDni(),
            [name: "Holiday Lighting Switch", label: "${app.label ?: 'Holiday Lighting'} Switch", isComponent: false]);
    }
    catch( Exception ex ) {
        error("Couldn't create the holiday switch: ${ex}");
    }
}

// Accepts a color setting's value (Map or "[hue:.., saturation:.., level:..]" string).
// #endregion

// #region Shared color tools (from color-tools library)
private scheduleHandler(handlerName, frequency, recurring = true) {
    unschedule(handlerName);
    unschedule("runHandler");
    if( frequency && recurring ) {
        debug("Scheduling ${handlerName} every ${frequency} minutes");
        def dFreq = Double.parseDouble(frequency);
        state.spread = dFreq * 60;
        if (dFreq < 1 ) {
            runEvery1Minute("runHandler", [data: [
                handlerName: handlerName,
                interval: (int) (state.spread)
            ]]);
        }
        else {
            switch(Integer.parseInt(frequency)) {
                case 1:
                    runEvery1Minute(handlerName);
                    break;
                case 5:
                    runEvery5Minutes(handlerName);
                    break;
                case 10:
                    runEvery10Minutes(handlerName);
                    break;
                case 15:
                    runEvery15Minutes(handlerName);
                    break;
                case 30:
                    runEvery30Minutes(handlerName);
                    break;
                case 60:
                    runEvery1Hour(handlerName);
                    break;
                case 180:
                    runEvery3Hours(handlerName);
                    break;
                default:
                    log.error "Invalid frequency: ${frequency.inspect()}";
            }
        }
    }
    this."${handlerName}"()
}

private runHandler(data) {
    def handlerName = data.handlerName;
    def interval = data.interval;
    debug "Running ${handlerName} on interval ${interval}";
    def delays = 0.step(60, interval) {
        debug("Running ${handlerName} in ${it} seconds");
        runIn(it, handlerName, [overwrite: false]);
    };
}

private getColors(List colors, desiredLength, String mode) {
    if( desiredLength == 0 || !colors ) {
        if( !colors ) warn("No valid colors found!");
        return [];
    }
    def additional = mode == SEQUENTIAL ? colors.size() : 0;
    def result = [];
    while( result.size() < desiredLength + additional ) result += colors;
    if( mode == RANDOM ) Collections.shuffle(result);

    def offset = 0;
    if( mode == SEQUENTIAL ) {
        offset = state.sequentialIndex ?: 0;
        state.sequentialIndex = (offset + 1) % (additional ?: 1);
    }
    def subList = result[offset..<(offset + desiredLength)];
    def reshuffles = 0;
    while( colors.size() > 1 && mode == RANDOM && subList == state.lastColors && reshuffles < 10 ) {
        reshuffles++;
        Collections.shuffle(result);
        subList = result[offset..<(offset + desiredLength)];
    }
    debug("Colors this round: ${subList.inspect()}");
    state.lastColors = subList;
    return subList;
}

private doLightUpdate(List devices, List colorList, Map display) {
    devices = display.alignment ? devices.collect{ [it] } : [devices];
    def colors = getColors(colorList, devices.size(), display.rotation);
    if( !colors ) return;
    if( display.fade != null ) colors = colors.collect{ it + [rate: display.fade] };
    def multi = colorList.size() > 1;
    def delays = multi ? generateDelays(display.stagger, devices.size()) : (0..<devices.size()).collect{ 0 };
    [devices, colors, delays].transpose().collectMany{
        def inner = multi ? generateDelays(display.stagger, it[0].size()) : (0..<it[0].size()).collect{ 0 };
        [it[0], inner].transpose().collect{ dt -> [dt[0], it[1], dt[1] + it[2]] }
    }.groupBy{ it[2] }.each {
        def pairs = it.value.collect{ [device: it[0], color: it[1]] };
        runInMillis((Long) (it.key * 1000), "setColor", [data: [deviceColorPairs: pairs], overwrite: false]);
    }
}

private setColor(data) {
    data.deviceColorPairs.groupBy{it.color.inspect()}.each{
        def color = it.value[0].color;
        def devices = it.value.collect{ hydrateDevice(it.device) };
        debug("Setting ${devices} to ${color}");
        devices*.setColor(color);
    }
}

private generateDelays(Boolean stagger, count) {
    if( count == 1 || !stagger ) return (0..<count).collect{ 0 };
    def result = [];
    0.step(state.spread ?: 60, (state.spread ?: 60) / count) { result << it };
    Collections.shuffle(result);
    return result;
}

@Field static final Map FREQ_OPTIONS = [
    0.25: "15 seconds",
    0.5: "30 seconds",
    1: "1 minute",
    5: "5 minutes",
    10: "10 minutes",
    15: "15 minutes",
    30: "30 minutes",
    60: "1 hour",
    180: "3 hours"
];

// Standardized strings
@Field static final String STATIC = "static";
@Field static final String RANDOM = "random";
@Field static final String SEQUENTIAL = "sequential";
@Field static final String STAGGER = "Stagger";



void debug(String msg) {
    if( debugSpew ) {
        log.debug(msg)
    }
}

void warn(String msg) {
    log.warn(msg)
}

void error(Exception ex) {
    log.error "${ex} at ${ex.getStackTrace()}"
}

void error(String msg) {
    log.error msg
}


// Settings hold Groovy map literals like "[hue:82, saturation:100, level:100]";
// convert to JSON the same way the picker JS does, then parseJson.
// A value that can't be parsed (e.g. "[object Object]" left behind by the
// browser) is logged with its setting name and treated as unset.

// Lights are addressed by setting name (device0, device1...).
private hydrateDevice(deviceID) {
    return settings[deviceID];
}

// Color settings hold Groovy map text like "[hue:82, saturation:100, level:100]".
// Color picker helpers, injected inline so no File Manager file is needed.
// #endregion

// #region Utility Methods
// #endregion
