# Bambu Lab Integration for Hubitat

> **Status: v1.0.4.** Local monitoring of Bambu Lab 3D printers, with optional control. Tested on the H2D (with AMS and AMS HT) and confirmed on a P1S; other models should work, and testers are wanted (see **Supported models**). No Bambu account needed: Hubitat talks to the printer on your network over MQTT, using the printer's LAN access code. In the default **Monitor only** mode your printer stays on Bambu Cloud and you keep using the Bambu apps as normal.

## What you get

| Device | What it does |
|---|---|
| **Printer** (one per printer) | Print state and stage, progress, elapsed time, time left and ETA, layers, current and last print, heater status (Heating to target, At temp, Cooling, Off) and temperatures for the nozzle, bed and chamber (right and left nozzles on the H2D), speed, chamber light, door, active filament and external spools, error codes (in plain English with a Wiki link when **Error descriptions** is on), firmware and firmware updates, dashboard tile |
| **Chamber light** | A switch for the printer's chamber light (both modes; on the H2D it switches both chamber lights) |
| **AMS** (one per unit) | Humidity, temperature, and filament type, color and amount for each tray (one tray on an AMS HT), plus empty and low slots |

You choose which light and AMS devices Hubitat creates on the app's **Equipment** page.

## Requirements

- A Bambu Lab printer on the same network as the hub (X, P, A and H series)
- The printer's LAN access code, or your Bambu account to fill it in
- The printer's serial number. Find printers fills it in (with the IP), or it's on the printer under **Settings, Device**
- Hubitat 2.3.0 or later
- Monitor only needs nothing else. Monitor and control needs Developer Mode (see **Modes**).

## Supported models

| Model | Status |
|---|---|
| H2D (with AMS and AMS HT) | Tested |
| P1S (without an AMS) | Confirmed by a user |
| H2S, H2D Pro, X1 series | Should work, not tested yet |
| P1P, A1, A1 mini | Should work, not tested yet (status every 5 minutes, see **Printer preferences**) |
| P2S, X2D, A2L | Should work, not tested yet (status every 5 minutes for now) |
| H2C, H3C, P3C (tool changers) | Should connect and show status, not tested yet. Temperatures for each tool and AMS 3H slots may not show correctly |

Every model needs its serial number: the integration only listens for your printer's own reports, which the P1 and A1 series require.

If you have a model that isn't marked tested, tap **Diagnostics** on the printer device and post the report in the forum thread, even if everything works. Confirmed models are added here.

## Install

**Hubitat Package Manager:** Install → Search by Keywords → **Bambu Lab Integration**. Or Install → From a URL, and paste:
`https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Bambu%20Lab%20Integration/packagemanifest.json`

**By hand:** add the two drivers in **Drivers Code** (Printer, AMS) and the app in **Apps Code**, from this folder.

## Set up

1. Open **Integrations** in the left menu and add **Bambu Lab Integration**.
2. Tap **Find printers**, then **Add** next to your printer. A **New printer** box opens with its name, IP address and serial filled in. Enter the LAN access code, pick a **Mode** and tap **Save printer**. The access code is on the printer under **Settings, Network** (**WLAN** on some models). Just read it: Monitor only doesn't need LAN Only or Developer Mode, and the Bambu Handy app keeps working. If the search doesn't find the printer, tap **Add by hand** and enter the IP and serial number. The serial is on the printer under **Settings, Device**, or in Bambu Handy under the printer's device info; with Sign in with Bambu you can pick it from your account instead.
3. The printer connects and adds its light and AMS devices within a few seconds. **Cancel** drops a new printer you don't want.

**Optional: Sign in with Bambu.** In Quick Settings, set **Access codes** to **Sign in with Bambu**, open **Bambu account** and sign in (Bambu emails a code the first time). Find printers then fills in the access codes too, a printer added by hand gets its serial from your account, and if a printer's code changes, the app gets the new one on its own. Your password isn't saved, and monitoring stays on your network: the account is only used to read access codes and serials. Signed up with Google or Apple? Set a Bambu password first in Bambu Handy (person icon, Account Security, Change Password).
4. Open the app again and tap **Equipment** to turn off anything you don't want in Hubitat.

Once connected, each printer shows as a card with its status, mode and AMS units (each tray's color and amount left, with low ones highlighted). **Edit Printer** opens its settings on their own page (tap **Done** there to save and reconnect), and **Refresh** asks for a status now. **Remove Printer** is at the bottom of the Edit Printer page (tap twice); it deletes that printer and its devices from Hubitat. Serials on screen are shortened (first and last four characters) so screenshots don't share them. The app's **Tips & Troubleshooting** page covers choosing a mode, setup, rules and common problems.

**If the printer's IP changes** (after a power outage or router restart), nothing needs doing. When a printer stays unreachable for a few minutes (5 by default, **Search for a lost printer after** under Quick Settings, **Finding printers**), the integration looks for it on the network by its serial number, updates the IP and reconnects. Its status reads **Reconnecting**, then **Searching**, then **Offline** if it can't be found (still checked in the background). After 24 hours (**Stop searching after**) it stops searching, shows **Offline, search stopped** and tries the last address every hour; **Search now** on the printer's card looks again. A hub reboot or firmware update doesn't count as offline time. A DHCP reservation for the printer keeps its IP address from changing in the first place.

## Modes

Each printer has its own mode.

| | Monitor only (default) | Monitor and control |
|---|---|---|
| Hubitat sees status, temperatures, AMS, errors, tile | ✅ | ✅ |
| Bambu Cloud and the Bambu Handy app | ✅ | ❌ |
| Bambu Studio on your network | ✅ | ✅ |
| Chamber light from Hubitat | ✅ | ✅ |
| **Printer Control** (Pause, Resume, speed) from Hubitat | ❌ (use the Bambu apps) | ✅ |
| Stop from Hubitat | ❌ | Only with **Allow Stop** turned on for that printer |
| Printer setting needed | None | Developer Mode (Settings, LAN Only, Developer Mode) |

Bambu's newer firmware only accepts control commands signed by Bambu's own software, unless Developer Mode is on, and Developer Mode keeps the printer off Bambu Cloud. That's why control is a separate mode. The chamber light is the exception: the printer takes it without Developer Mode. After each command the driver checks the next status and logs whether it took, was refused (Developer Mode) or was ignored.

> **Stop ends the print for good.** It's off by default, even in control mode. Turn on **Allow Stop** for a printer only if you trust every rule, dashboard and voice assistant that can reach it.

## Printer preferences

These are on each printer device's **Preferences** tab.

| Option | Default | What it does |
|---|---|---|
| Check while printing every | 30 seconds | How often Hubitat asks a printing printer for its status. A finished print or an error shows up within this time. |
| Check while idle every | 15 minutes | A health check while idle. A print that starts shows up within this time, or right away if you tap Refresh. |
| Report Wi-Fi signal | On | wifiSignal on changes of 10 dBm or more, at most every 15 minutes. Turn off to stop Wi-Fi events. |
| Low filament warning at | 10% | AMS lowSlots lists slots at or below this. Needs a Bambu RFID tag on the spool. |
| At temperature, report changes of | 5° | While a heater warms up or cools down only its status changes. Once it's at temperature (or off), smaller changes are skipped. |
| Temperature units | Celsius | Matches the printer screen, slicers and filament specs. Choose **Hub's setting** for °F. |

**Why sampling:** X1 and H2 printers push an 8 KB status every second once Hubitat listens, printing or idle. The integration stays connected but only listens for one status per check, so a 30 hour print costs the hub about 3,600 messages instead of over 100,000, and an idle day about 100.

**Events and device history.** To keep the hub's device history small, values that change steadily during a print are reported in steps: progress every 2% (0 and 100 exact), time remaining every 10 minutes (5 in the last hour), elapsed time every 15 minutes, the current layer every 5 layers, and the ETA only when it moves by 10 minutes or more (or in the last 10 minutes). Print state, stage, errors, door and heater status are always reported right away.

**P1 and A1 printers** lag if asked for a full status too often, so the integration asks them at most every 5 minutes. Checks in between just listen for 5 seconds and pick up what changed, so progress and temperatures stay current, but a finished or paused print can take up to 5 minutes to show. **Refresh** always gets a full status. This is automatic, from the model the printer reports, and applies to every model except the X1 and H2 series until more are tested.

## Dashboards and rules

- **Tile:** add the Printer as an Attribute tile and pick **tile**. A dark card that scales with the tile size: state, file, temperatures (an arrow and the target while heating), a progress bar and finish time while printing, the last print when idle, door open and errors. To keep the hub's database small it only changes every 5% and when something else on it changes; the device page has the exact numbers.
- **printState** is Idle, Preparing, Printing, Paused, Finished or Failed, so a rule can announce a finished print or a failure.
- **nozzleStatus** and **bedStatus** are "Heating to 220°", At temp, Cooling or Off. "bedStatus becomes At temp" is a clean trigger, with no watching numbers climb. **nozzleTemp** and **bedTemp** update at temperature or off.
- **Dual-nozzle printers (H2D)** have **rightNozzleTemp / rightNozzleStatus** and **leftNozzleTemp / leftNozzleStatus** instead of nozzle. The tile shows R and L.
- **timeRemaining (min)** and **elapsedTime (min)** move in 5 minute steps. **currentLayer** moves in steps of 5. The unit is in the name because the device page doesn't show units.
- **wifiSignal (dBm)** is a number, updated when it moves 5 dBm or more.
- **pauseType** is planned (a pause added in the slicer), user (paused from an app or the screen), problem (runout or fault) or none. "pauseType becomes planned" is a clean trigger for a filament swap or inserts. The printer card shows the reason while paused.
- **stage** shows what the printer is doing right now (Heating hotend, Changing filament and so on).
- **Out of filament:** use "stage becomes Paused: filament runout". It only happens when the print stops and needs a new spool. If AMS auto refill switches to a matching spool, the print keeps going, stage doesn't change and you only get a notice in the log.
- **errorCodes** lists HMS codes in Bambu's format (HMS_0700_8000_0002_0001) and **errorText** says what they mean when **Error descriptions** is on (otherwise it shows the code). With it on, the log and the app's printer card link each code to its Bambu Lab Wiki page. Codes with 0003 in the third block (HMS_0700_2000_**0003**_0002) are info only: the log says **printer notice** instead of **printer error**. They still count in errorCodes and errorCount, since some are worth a rule, like possible spaghetti.
- **door** is open or closed (H2D tested). In Rule Machine, use **Custom Attribute**. The printer's own "front door is open" notice isn't counted in errorCodes or errorCount, so opening the door to check a print doesn't trigger error rules.
- **currentPrint** is the job printing now (its name in Bambu Studio), or Not printing. **lastPrint** keeps the last finished or failed file.
- **ETA** is when the print should finish, to the nearest 5 minutes (with the weekday if it's not today), or -- when not printing.
- **firmwareUpdate** is none, or available with the new version.
- **externalSpool** and **externalSpool2** show the filament on the external holders once one is loaded.
- **AMS names** follow the printer: **AMS A**, **AMS B** and so on, and **AMS HT A** for an AMS HT. On the card, each slot shows a circled slot number, so AMS A ③ is A3 on the printer screen (the HT has one slot, so no number). **activeTray** uses the same names: AMS A2, AMS HT A or external spool.
- **AMS devices:** **tray1** to **tray4** show the filament and amount left (`PLA (Basic), 85%`) or `empty`. An AMS HT has **tray1** only. **emptySlots** lists empty slots (`2, 4`) or `none`, which covers a pulled spool and a runout (it also uses the AMS's filament sensors). **lowSlots** lists slots at or below **Low filament warning at**. One rule per AMS covers every slot. The amount left needs a Bambu RFID tag on the spool and **Update Remaining Capacity** turned on in the AMS settings. When the AMS has no estimate, no amount is shown and the slot isn't counted as empty or low. A Bambu spool that's nearly out shows 0% and counts as low. Third-party spools show their color only, unless they carry a tag from an empty Bambu spool. To get an estimate for a Bambu spool, unload the slot and tap Re-read on the printer screen. The app's Tips page has more under **AMS and filament**.

## Error descriptions and internet access

The printer reports errors as codes, like **HMS_0300_0100_0001_0001**. **Error descriptions** (app, Quick Settings) turns them into plain English with a link to the Bambu Lab Wiki. **It's off by default**, so nothing leaves your hub unless you turn it on. Rules work the same either way: errorCodes, errorCount and printState don't depend on it.

| | Off (default) | On |
|---|---|---|
| errorText | The code | Plain English |
| Wiki link | Bambu's code list | That code's page (ERR codes: Bambu's error code list) |
| Requests from your hub | None | One small file the first time a code appears |

**With it on:**
- The printer device reads one small file (one per printer module, usually a few KB) from this folder's **HMS** directory on GitHub, keeps the line for that code and drops the rest. Most days no request is made at all.
- The request carries nothing about you or your printers: no serial, access code or account. It's the same as opening the file in a browser. GitHub sees your hub's public IP address, as with any download; the developer doesn't see who downloads it. Nothing goes to Bambu.
- Only the matching line is kept, in memory (no database writes, at most 40 codes, cleared on reboot). Text for errors still showing is read again after a reboot.
- What comes back is text only, read as data and never run.
- New codes are added to the HMS folder as they appear, with no update needed on your hub. Some codes mean different things on different models, so you get your model's wording when Bambu has one.
- Bambu publishes some codes with no text. Those show **No description from Bambu**, or **Info only, no description from Bambu**, which means nothing to fix. If a code that isn't info only shows no description, post it in the forum thread.

**Everything this integration does online:** Error descriptions (GitHub, only if you turn it on) and Sign in with Bambu (your Bambu account, only if you choose it, to read access codes). Monitoring and control always stay on your network.

The English text and Wiki links come from the [ha-bambulab](https://github.com/greghesp/ha-bambulab) project (MIT license).

## Diagnostics

When asking for help, tap **Diagnostics** on the printer device. About 10 seconds later one block appears in the logs from **DIAGNOSTICS** to **END**, whatever the log level. Copy all of it into your forum post. It has the integration version and settings, the printer's model and firmware (with each AMS and module), the connection, and the printer's raw status (print state, errors, every AMS slot, external spools, nozzles, lights and door). It never includes your LAN access code, serials are shortened, and it doesn't change anything on the printer.

## Logging

One **Log level** in the app covers the app, every printer and every light and AMS device, and all of it shows under the app in **Logs**, labeled by device:

- **Errors Only** (default): problems only, like a rejected access code, a printer staying offline, or printer errors. Printer notices show too.
- **Normal**: plus connections, print state changes, commands and filament changes.
- **Full**: everything, including every report from the printer. Turns itself off after 30 minutes.

## Troubleshooting

**Access code rejected.** The code changes if you reset the printer's network settings or refresh the code. With Sign in with Bambu the app updates it on its own. Otherwise check it on the printer, update it in the app and tap **Done**.

**Sign in with Bambu says Cloudflare blocked it.** Bambu's website protection occasionally blocks requests. Try again later, or enter the access code by hand.

**Stuck on Reconnecting, Waiting or Offline?** Check in order: the **serial** on Edit Printer matches the printer (**Settings, Device**); the **access code** is still the one on the printer; the printer and hub are on the **same network** with nothing blocking port 8883 (guest and IoT networks and VLANs are the usual cause); the printer is **on**. Running Home Assistant, Bambu Studio, OrcaSlicer or Bambu Handy at the same time is fine.

**Serial needed.** The printer has no serial number in the app, so it can't connect. Tap **Edit Printer** and enter it, or pick it from your Bambu account.

**Printer offline.** The printer reconnects on its own, waiting a little longer each try (up to 5 minutes), and searches the network for it if its IP changed. Check it is on and on the same network, and that nothing blocks port 8883. **Search now** on its card looks again right away.

**Find printers finds nothing.** The hub and printer must be on the same network; guest and IoT networks often block discovery. Add the printer by hand with its IP instead.

**Waiting for printer.** Connected, but no status yet. Most often the serial in the app isn't this printer's: check it against **Settings, Device** on the printer and fix it on Edit Printer.

**Commands do nothing.** In Monitor only they're refused on purpose; use the Bambu apps. In Monitor and control, turn on Developer Mode on the printer. The log says after each command whether it took.

**The light turned itself back on.** The printer turns its light on when a print finishes.

**A model that isn't tested yet looks wrong.** Set **Log level** to **Full**, let it run through a check or a print, then tap **Diagnostics** and post the logs and the report in the community thread.

**A device I deleted came back, or one is missing.** Use the app's **Equipment** page. Deleting a device from the Devices page turns it off there; turn it back on to recreate it.

## Support

[Community thread](https://community.hubitat.com/t/168025)

[Buy Me a Coffee](https://paypal.me/jdthomas24?locale.x=en_US&country.x=US)
