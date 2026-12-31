**Release: Bambu Lab Integration v1.0.4**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting had long lists of small print, so the part you needed was easy to miss.

**The Fix:**
- All 15 topics now have labels, steps or statuses on the left with a short explanation next to each one.
- Most tips have a colored box with the main thing to know. The finer points are under **More detail**.
- **Rules and dashboards** lists what to trigger on for each idea.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed.

---

**Release: Bambu Lab Integration v1.0.3**
Clearer filament runouts, info-only notices no longer logged as errors, and a much bigger error code list.

**Problem:**
- When a print stopped because filament ran out, some firmware (seen on the H2D) only reported a pause. **stage** said Paused instead of Paused: filament runout, and **pauseType** didn't change to problem.
- Info-only codes were logged as printer errors, like the AMS switching to a matching spool on its own.
- Codes Bambu publishes with no text looked like something was missing.
- ERR codes linked to the wrong Bambu Lab Wiki page.
- The error code list was missing newer codes, and some codes mean different things on different models.
- Find printers showed raw codes, like N7, for newer models.

**The Fix:**
- **stage** shows **Paused: filament runout** whenever the print stops and needs a new spool, and **pauseType** shows problem. If AMS auto refill switches to a matching spool, the print keeps going and stage doesn't change, so "stage becomes Paused: filament runout" is a clean trigger for an alert.
- Info-only codes are logged as **printer notice**, and the card and tile show them without the warning color. They still count in errorCodes and errorCount, so existing rules work the same.
- Codes with no text say **No description from Bambu**, or **Info only, no description from Bambu**.
- ERR codes link to Bambu's error code page.
- Error descriptions: about twice as many codes, with your model's own wording where Bambu has one. It's still off by default.
- Find printers shows names for the P2S, X2D, A2L, H2C, H2D Pro, H3C and P3C.
- Supported models: P1S confirmed by a user, and the newer models and tool changers added as not tested yet.
- The Community links open this integration's thread.

**Testers wanted:**
If you have a model that isn't marked tested, tap **Diagnostics** on the printer device and post the report in the forum thread, even if everything works. Tool changer reports (H2C, H3C, P3C) help the most.

**Action needed:**
- Update through HPM. No Done needed.

Thanks to @mluck for confirming the P1S. Error text comes from the ha-bambulab project (MIT license).

---

**Release: Bambu Lab Integration v1.0.2**
Includes 1.0.1, which wasn't released on its own.
Fixes P1 and A1 printers stuck on Reconnecting, and makes the app clearer and easier to use.

**Problem:**
- P1 and A1 printers could stay on **Reconnecting** forever. Until it knew the printer's serial, the integration listened on a catch-all topic, which the X1 and H2 series accept but the P1 and A1 series answer by dropping the connection. This happened even with the serial filled in, until the printer had answered once.
- A printer added by hand could end up with no serial at all, and nothing on screen said so.
- Remove Printer sat right next to Refresh on every printer card, where it was easy to tap by mistake.
- Full serial numbers showed on the printer cards and search results, so screenshots shared them.
- Quick Settings mixed everyday settings with three search timers most people never change.
- Tips had two overlapping topics on modes, and connection statuses were explained in the Finding printers topic.

**The Fix:**
- The integration only ever listens on the printer's own topic. With no serial, the printer shows **Serial needed** instead of a reconnect loop.
- The serial number is now required. Find printers fills it in, **Sign in with Bambu** fills it in by matching the access code, and **Edit Printer** lets you pick it from your Bambu account. Printers that already learned their serial keep working, and the app saves it as soon as you open the main page or Edit Printer.
- Each connection uses a fresh client ID, so a half-closed old connection can't knock out the new one.
- **Remove Printer** moved to the bottom of the Edit Printer page, in red, still with tap twice to confirm.
- Serials on screen are shortened to the first and last four characters.
- The printer card and Edit Printer page say what each problem status means and what to do.
- The search timers moved to **Quick Settings, Finding printers**.
- Tips: one **Monitor or control** topic, **Setup** with a Before you start list, a new **Connection status** topic, and a Troubleshooting checklist for printers stuck on Reconnecting, Waiting or Offline.

**Action needed:**
- Update through HPM. Printers that are working now keep working, no Done needed.
- A printer showing **Serial needed**: tap **Edit Printer**, enter the serial (printer screen: Settings, Device) or pick it from your Bambu account, then tap **Done**.


---

**Release: Bambu Lab Integration v1.0.0**
The first full release. Out of beta after weeks of daily printing on two H2Ds.

**Problem:**
- The integration was still labeled beta, so it wasn't listed in HPM's keyword search and the README pointed people to a manifest URL.
- Tips & Troubleshooting had no topic on which printers are supported or how logging works.
- The Sign in with Bambu tip still said to tap Done after Add, from before the Save printer button.
- Error text was looked up on GitHub automatically, with no way to keep the hub fully offline and no clear explanation of what went online.

**The Fix:**
- Version 1.0.0 on the app and both drivers. Listed in HPM: search by keywords for **Bambu Lab Integration**.
- New Tips topic **Supported models**: tested on the H2D with an AMS and an AMS HT. H2S, X1, P1 and A1 should work but aren't tested yet.
- New Tips topic **Logging**: what Errors Only, Normal and Full show, and that Full turns itself off after 30 minutes.
- New **Error descriptions** setting in Quick Settings, **off by default** (opt-in). Off: errors show as codes and nothing leaves your hub. On: plain-English text and a Wiki link, read from this integration's GitHub folder the first time a code appears. Rules work the same either way.
- New Tips topic **Error descriptions** and a README section covering exactly what is sent, who sees it, what's kept and everything the integration does online.
- Sign in with Bambu tip now says Add, then Save printer.
- README: Supported models table, HPM search, and Hubitat 2.3.0 or later to match the manifest.

**Testers wanted:**
If you have an H2S, X1, P1 or A1, tap **Diagnostics** on the printer device and post the report in the forum thread, even if everything works. Confirmed models get added to the list.

**Action needed:**
- Beta users: update through HPM. No Done needed. Error descriptions now starts off, so to keep plain-English error text, turn on **Error descriptions** in Quick Settings and tap Done. GitHub can take several minutes to serve new files, so check that all three files show 1.0.0 after updating.
- New users: HPM, Install, Search by Keywords, **Bambu Lab Integration**.

---

**Release: Bambu Lab Integration v0.2.22 (beta)**
Cleaner main page, and a Save printer button for new printers.

**Problem:**
- A new printer's fields sat in the middle of the printer list with no button to save it. It only connected after tapping Done at the bottom of the page.
- Add printer opened another blank printer each time it was tapped, even with one already half filled in.
- The Access codes choice sat under the printers instead of with the other settings.

**The Fix:**
- A new printer opens in its own **New printer** box under your printers, with **Save printer** and **Cancel**. Save printer creates and connects that printer right away, without restarting the others.
- Tapping **Add** on a found printer closes the search results and goes straight to its New printer box.
- **Add printer** is now **Add by hand**, and it's hidden while a New printer box is open.
- **Access codes** and **Bambu account** moved to Quick Settings with the Find printers settings.

**Action needed:**
Update through HPM. No Done needed. GitHub can take several minutes to serve new files, so check that all three files show 0.2.22 after updating.

---

**Release: Bambu Lab Integration v0.2.21 (beta)**
Optional Sign in with Bambu fills in access codes for you.

**Problem:**
- Every printer needed its access code typed in from the printer's screen, so adding or re-adding one meant being next to it.
- If a printer's access code changed, it showed Access code rejected until someone typed the new one in.

**The Fix:**
- New **Access codes** choice on the main page, like Monitor only or control: **Enter by hand** (default, nothing changes) or **Sign in with Bambu**.
- With Sign in with Bambu, open **Bambu account**, sign in, and enter the code Bambu emails you (two-step login works too). Your password is never saved, only Bambu's sign-in token. Sign out removes it, and so does switching back to Enter by hand.
- **Find printers** then fills in each printer's access code as well, so Add then Done is all it takes. Printers on your account that weren't found on the network are listed under the results.
- If a printer rejects its access code, the app gets the current one from your Bambu account and reconnects on its own.
- Monitoring stays on your own network. Bambu's cloud is only used to read access codes.
- New Tips topic: Sign in with Bambu. Access code rejected is logged once per outage instead of on every retry.
- Find printers fixes for Hubitat's Groovy version.

**Action needed:**
Update through HPM. No Done needed. To use it, set Access codes to Sign in with Bambu and open Bambu account. GitHub can take several minutes to serve new files, so check that all three files show 0.2.21 after updating.

---

**Release: Bambu Lab Integration v0.2.20 (beta)**
Find printers on your network, and reconnect on their own when their IP changes.

**Problem:**
- Adding a printer meant reading its IP address off the printer screen.
- If the router gave a printer a new IP (after a power outage or router restart), it stayed offline until someone updated the IP by hand.
- After a hub reboot or firmware update, the time the hub was down could count as the printer being offline.

**The Fix:**
- New **Find printers** button. It searches your network for about 10 seconds and lists each printer with its model, name, serial and IP. Tap **Add** to fill in the name, IP and serial, then enter the access code. Printers you've already added are marked "Already added."
- A printer that stays unreachable is found again by its serial number. After 5 minutes the integration searches the network, and if the printer answers from a new IP, the app updates it and reconnects. The log says "moved from .50 to .73."
- connectionStatus shows each stage: **Reconnecting**, **Searching**, **Offline** (after 3 searches, still checked in the background) and **Offline, search stopped** (after 24 hours, the last address is still tried every hour). **Search now** on the printer card looks again.
- After a hub reboot, failures in the first 5 minutes don't count as offline time, and the search starts over.
- New Quick Settings: **Find printers searches for** (10 s), **Search for a lost printer after** (5 min) and **Stop searching after** (24 hours, or Never).
- New Tips topic: Finding printers. Diagnostics shows the search count and the last IP change.

**Action needed:**
Update through HPM, then open the app and tap **Done** once. GitHub can take several minutes to serve new files, so check that all three files show 0.2.20 after updating.

---

**Release: Bambu Lab Integration v0.2.19 (beta)**
Diagnostics shortens every serial in the report.

**Problem:**
- The Diagnostics report shortens serials, but the printer's firmware update section (upgrade_state) carries its own copy of the serial, and that one showed in full.

**The Fix:**
- Every serial anywhere in the report is now shortened, including any a printer model adds in sections the integration doesn't know about yet.

**Action needed:**
Update through HPM. No Done needed. GitHub can take several minutes to serve new files, so check that all three files show 0.2.19 after updating.

---

**Release: Bambu Lab Integration v0.2.18 (beta)**
Fixes Diagnostics and firmware info in 0.2.17.

**Problem:**
- In 0.2.17, shortening serials used a command Hubitat doesn't support. Diagnostics failed with an error, and so did reading the printer's firmware and module versions.

**The Fix:**
- Serials are shortened in a way Hubitat supports. Diagnostics and firmware info work again.

**Action needed:**
Update through HPM. No Done needed.

---

**Release: Bambu Lab Integration v0.2.17 (beta)**
New Diagnostics button for support requests.

**Problem:**
- Helping with a printer meant setting Full logging, waiting, and copying log lines, and Full logging cuts each printer report short. Details like the AMS slots or another model's firmware were hard to get.

**The Fix:**
- New **Diagnostics** button on the printer device. About 10 seconds after tapping it, one block appears in the logs from DIAGNOSTICS to END, whatever the log level, ready to paste into a forum post.
- It has the integration version and settings, the printer's model and firmware with each AMS and module, the connection, and the printer's raw status: print state, errors, every AMS slot, external spools, nozzles, lights and door.
- It never includes the LAN access code, serials are shortened, and it doesn't change anything on the printer.
- New Tips topic under Troubleshooting: Diagnostics. The Other models tip now points to it.

**Action needed:**
Update through HPM. No Done needed.

---

**Release: Bambu Lab Integration v0.2.16 (beta)**
Rules can now tell a planned pause from a problem, and AMS devices get their new names.

**Problem:**
- A pause added in the slicer (filament swap, magnets, inserts) and a pause from a runout or fault both just showed Paused. A rule couldn't tell them apart without parsing the stage text, and the printer card didn't say why.
- 0.2.15 didn't rename AMS devices from their old default names (like "H2D #1 AMS 1") to the new ones (AMS A, AMS HT A).

**The Fix:**
- New **pauseType** attribute on the printer: planned (a pause in the print file), user (paused from an app or the printer screen), problem (runout or fault), or none.
- While paused, the printer card shows the reason in place of Paused, for example Paused by G-code.
- AMS devices still on an old default name are renamed at the next check. Names you've set yourself are left alone.
- New Tips entry under Rules and dashboards: Planned pause.

**Action needed:**
Update through HPM. No Done needed. Tap Refresh on each printer to rename the AMS devices now.

---

**Release: Bambu Lab Integration v0.2.15 (beta)**
AMS names now match the printer screen, and each slot on the card shows its number.

**Problem:**
- Hubitat called the AMS units AMS 1 and AMS HT 1, while the printer screen and Bambu Studio call them AMS A and AMS HT A, with slots A1 to A4.
- The printer card showed each slot's color and amount, but not which slot it was.
- activeTray read "AMS 1 tray 2", which matched neither the card nor the printer.

**The Fix:**
- AMS units are named like the printer: AMS A, AMS B and so on, and AMS HT A for an AMS HT. AMS devices still on an earlier default name (like "H2D #1 AMS 1") are renamed once. Names you've set yourself are left alone.
- Each slot on the card shows a circled slot number, so AMS A ③ is A3 on the printer. An AMS HT holds one spool, so it shows no number.
- activeTray reads AMS A2, AMS HT A or external spool.
- On narrow screens, slots wrap whole, so a number stays with its color and amount.
- Tips, AMS and filament: how the names match the printer, and what to do if the letters don't.

**Action needed:**
Update through HPM. No Done needed. AMS devices are renamed at the next check, or right away with Refresh. A rule that compares activeTray to text like "AMS 1 tray 2" needs the new name (AMS A2). Rules on tray1 to tray4, emptySlots and lowSlots are unchanged.

---

**Release: Bambu Lab Integration v0.2.14 (beta)**
AMS slots read more clearly on the printer card, and the Tips page explains filament amounts.

**Problem:**
- On the printer card, each slot's amount sat loose next to the following slot's color, so it wasn't always clear which went together.
- Why some spools show an amount and others don't (tags, estimation, re-reading) wasn't explained anywhere.

**The Fix:**
- Each slot's color and amount now sit together in a small chip.
- New Tips topic, **AMS and filament**: how the AMS estimates, why there's no amount for some spools, what 0% means, how to get an estimate with Re-read, third-party spools, empty slots and the AMS HT.

**Action needed:**
Update through HPM. No Done needed.

---

**Release: Bambu Lab Integration v0.2.13 (beta)**
A nearly empty Bambu spool now shows as low, and changing the log level no longer logs errors on the chamber lights.

**Problem:**
- The AMS reports 0% both for a spool it has no estimate for and for a Bambu spool that's nearly out. Since 0.2.9, both showed no amount, so a nearly empty Bambu spool never appeared in lowSlots.
- Changing the log level logged a "setLogLevel" error on each chamber light device, which uses Hubitat's built-in switch driver.

**The Fix:**
- 0% on a spool whose Bambu tag was read now shows 0% and counts as low. 0% on an untagged spool still means no estimate.
- The log level is only passed to the AMS devices, not the chamber lights.

**Action needed:**
Update through HPM. No Done needed. The card catches up at the next check, or right away with Refresh.

---

**Release: Bambu Lab Integration v0.2.12 (beta)**
Empty AMS slots are caught by the AMS's filament sensors again.

**Problem:**
- 0.2.10 stopped using the AMS's filament sensors for emptySlots until their layout was confirmed. Without them, a spool that runs out while its tag is still read keeps showing as loaded.

**The Fix:**
- The sensors are back, with the layout confirmed from Full logs on two H2Ds: one per slot on a 4-slot AMS, and one per AMS HT.
- A slot is empty when the AMS reports no filament type, or its sensor says nothing is loaded.

**Action needed:**
Update through HPM. No Done needed.

---

**Release: Bambu Lab Integration v0.2.11 (beta)**
Full logging now shows each AMS slot's details in full.

**Problem:**
- Some loaded spools show no amount left in Hubitat while Bambu Handy shows one. Full logging cuts each printer report short, so the AMS details never made it into the log to find out why.

**The Fix:**
- At Full logging, each AMS slot logs its own line with everything the printer sends for it, whenever it changes (for example "AMS 1 slot 3: {...}").

**Action needed:**
Update through HPM. No Done needed. Logging stays as set; Full turns itself off after 30 minutes.

---

**Release: Bambu Lab Integration v0.2.10 (beta)**
Loaded AMS slots no longer show as empty.

**Problem:**
- On some printers, loaded AMS slots showed as empty, with no color and no amount, and were listed in emptySlots. The AMS's filament sensor field was read with the wrong layout.

**The Fix:**
- A slot is empty when the AMS reports no filament in it. The sensor field is no longer used for that.
- At Full logging, the printer logs the sensor field when it changes, to work out its layout for a later release.

**Action needed:**
Update through HPM. No Done needed. Slots catch up at the next check, or right away with Refresh.

---

**Release: Bambu Lab Integration v0.2.9 (beta)**
A loaded spool the AMS reports at 0% no longer counts as empty.

**Problem:**
- Some loaded spools report 0% when the AMS has no estimate for them yet. 0.2.8 treated 0% as a spool that ran out, so those slots would show as empty and trigger emptySlots rules.

**The Fix:**
- 0% now means no estimate: the slot shows no amount and isn't counted as empty or low.
- Empty comes only from the filament being gone from the slot (no filament type, or the AMS's filament sensor says it's empty), which still catches a real runout.

**Action needed:**
Update through HPM. No Done needed. The printer card catches up at the next check, or right away with Refresh.

---

**Release: Bambu Lab Integration v0.2.8 (beta)**
See how much filament is left in each AMS slot, and get told when a slot is empty or running low.

**Problem:**
- The printer card showed each AMS tray's color but not how much filament was left.
- An AMS HT showed as "AMS 129" with four tray dots, but it holds one spool.
- Knowing when a slot ran empty took one rule per tray, and a spool that ran out with its RFID tag still in place could keep showing as loaded.
- There was no way to get a warning before a spool ran out.

**The Fix:**
- **Printer card:** each tray shows its amount left next to its color (for example 85%). Low slots show in orange. Hover a tray for the full filament name.
- **AMS HT:** named **AMS HT 1** with one tray. An existing "AMS 129" device is renamed on its own, unless you already renamed it yourself.
- **emptySlots** on each AMS device lists the empty slots (for example "2, 4"), or none. It also uses the AMS's filament sensors, so a runout counts even if the spool's tag is still read.
- **lowSlots** lists slots at or below the new **Low filament warning at** setting on the printer device's Preferences (10% by default).
- One rule per AMS now covers every slot. Rules and dashboards keyed on tray1 to tray4 keep working.
- Amount left needs a Bambu RFID tag on the spool and **Update Remaining Capacity** turned on in the AMS settings.
- New Tips entries under **Rules and dashboards**: AMS slot empty and Filament low.

**Action needed:**
Update through HPM. No Done needed. The new AMS attributes fill in at the printer's next check, or right away with Refresh.

---

**Release: Bambu Lab Integration v0.2.7 (beta)**
Far fewer events during a print, so the printer devices keep a much smaller history on the hub.

**Problem:**
- Printer devices built up a large event and state history (flagged red in Logs, Device stats). Wi-Fi signal jitter sent an event every 30 to 60 seconds, the ETA flip-flopped between two times, and the tile redrew whenever the idle nozzle cooled a few degrees.
- When an error cleared, errorText could be set to "none" twice at the same moment.

**The Fix:**
- **Wi-Fi signal:** reported on changes of 10 dBm or more, at most every 15 minutes. New **Report Wi-Fi signal** setting in the printer device's Preferences (on by default) turns it off completely.
- **ETA:** set when the print starts, then moved only when the estimate shifts by 10 minutes or more, or in the last 10 minutes. It's still checked on every status.
- **Progress:** every 2%, with 0 and 100 always exact.
- **Time remaining:** every 10 minutes, then every 5 in the last hour. **Elapsed time:** every 15 minutes.
- **Tile:** an idle heater shows "off", so a cooling nozzle no longer redraws it.
- **errorText:** set once when an error clears.
- In a simulated 10-hour print, events dropped from about 1,100 to about 215.
- Print state, stage, errors, door, active tray and heater status still report right away, so rules react immediately.
- New Tips topic: **Events and history** lists every step.

**Action needed:**
Update through HPM. No Done needed. Existing history ages out on its own.
