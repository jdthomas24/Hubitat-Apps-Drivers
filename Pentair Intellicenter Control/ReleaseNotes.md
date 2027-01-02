**Release: Pentair IntelliCenter v1.9.3**
Heaters now show up on the right body.

**Problem:**
- Some controllers list a heater under the pool when it's the spa that uses it. The Equipment page then offered **Pool with heat** instead of **Spa with heat**.
- On those controllers, the **Spa** device also showed its heat source as **Off** and didn't list the heater, even with the heater selected.

**The Fix:**
- The integration now also goes by which heater the pool or spa has selected, not just the controller's list.
- **Spa with heat** shows up for the spa, and **Pool with heat** goes away if the pool doesn't use the heater.
- **heatSource**, **heatSources** and the **Running with heat** label are right for the spa too.
- If the controller's list was already right, nothing changes.

**Action needed:**
- Update through HPM. No Done needed. The Equipment page is right within about a minute. Close it and open it again to see it.
- Don't see **Spa with heat**? Pick the heater for the spa once in the Pentair app.

---

**Release: Pentair IntelliCenter v1.9.2**
Simpler pool and spa switches, and a red label when you're running with heat.

**Problem:**
- 1.9.1 listed too many pool and spa switches, and it wasn't clear which one to use.
- Nothing stood out when the pool or spa was running with heat. The dashboard tile even showed heating in green and off in red.

**The Fix:**
- **One extra switch.** If your spa has a heater, the Equipment page lists **Spa with heat**. Turn it on, and **Spa** runs with no heat while **Spa with heat** heats to the set point. The pool works the same way.
- **Nothing changes until you turn it on.** Until then, **Pool** and **Spa** work as they always have, and heat if a heat source is selected.
- **Clear labels** on the Equipment page and the dashboard tile: **Running with heat** in red, **Running, no heat** in green, and **Off** in gray. With no heater assigned, it just says **Running**.
- **For Google Home** is its own section at the bottom of the Equipment page, with **Pool Switch** and **Spa Switch**. They're off unless you need them.
- The **With or without heat** tip and README section are updated.

**Action needed:**
- Update through HPM. No Done needed. The list updates within about a minute. Close the Equipment page and open it again to see it.
- Turned on **Pool without heat**, **Spa without heat** or **Pool Switch** in 1.9.1? They keep working. Once you turn one off under **Pool and spa**, it's gone from that section.
- The dashboard tile looks a little different for everyone.

---

**Release: Pentair IntelliCenter v1.9.1**
Choose heat or no heat each time you start the pool or spa.

**Problem:**
- The 1.9.0 **Start without heat** toggles changed every start from Hubitat, so you couldn't have both choices.
- Nothing showed whether the pool or spa was running with heat or without it.

**The Fix:**
- **Separate switches** replace the two toggles: **Pool with heat**, **Pool without heat**, **Spa with heat** and **Spa without heat**. Find them on the Equipment page, under Pool and spa.
- **They show what's running now.** If the spa is already on with no heat, **Spa without heat** shows on.
- **With heat** starts the pump and heats to the set point. If the heat source is Off, it picks the last heater you used.
- **Without heat** turns the heat source off and starts the pump.
- **Only when a heater is assigned.** With no heater, there's one plain **Pool Switch** or **Spa Switch**.
- The switches are off on the Equipment page until you turn them on. The **Pool** and **Spa** devices work as they always have.
- New **With or without heat** tip (Tips & Troubleshooting, How it works) and README section.

**Action needed:**
- Update through HPM. No Done needed. The new switches show on the Equipment page within about a minute.
- Used **Start without heat** in 1.9.0? That setting is gone, and turning on **Pool** or **Spa** heats again if a heat source is selected. Use the **without heat** switch instead.
- Used **Pool Switch** or **Spa Switch** in 1.9.0? It keeps working as a plain on/off switch, and is called that again if it was renamed. Move to the new ones when you can.

---

**Release: Pentair IntelliCenter v1.9.0**
Start the pool or spa without heat, and plain switches for Google Home.

**Problem:**
- Turning the pool or spa on also starts the heater when a heat source is selected on the controller.
- Hubitat's built-in Google Home app doesn't accept the Pool and Spa devices.

**The Fix:**
- New **Start without heat** toggles on the Equipment page, one for the pool and one for the spa. When one is on, turning that body on from Hubitat turns its heat source off first. **Heat And Start** still heats.
- New optional **Pool Switch** and **Spa Switch** on the Equipment page: plain on/off switches you can share with Google Home. With Start without heat on, they are named **Pool without heat** and **Spa without heat**. Thanks to bkhall for the switches.
- All of this is off by default, so nothing changes unless you turn it on.

**Good to know:**
- Heat stays off on the controller until you pick a heat source again or use Heat And Start.
- Starting from the Pentair app, the panel, a schedule or a circuit group isn't affected.

**Action needed:**
Update through HPM. No Done needed. To use the new options, open the app and tap **Equipment**.

---

**Release: Pentair IntelliCenter v1.8.3**
The tips are easier to read.

**Problem:**
- The tips were lists of small print, and Troubleshooting mixed connection, heat and salt problems together.

**The Fix:**
- Every topic now has labels or numbered steps with a short explanation next to each one. The finer points are under **More detail**.
- Troubleshooting is now two topics: **Connection problems** and **Heat or salt problems**.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed.

---

**Release: Pentair IntelliCenter v1.8.2**
Quieter logs for short connection drops.

**Problem:**
- A short drop logged a warning, even when the controller reconnected on its own.

**The Fix:**
- A drop that reconnects within 5 minutes now logs at **Normal** level, with a count for the day.
- A **warning** comes after 5 minutes offline, and an **error** after 30.
- No change to how it reconnects.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.8.1**
New Tips & Troubleshooting page in the app, the same as the other integrations.

**Problem:**
- Help & Support only had the community thread and Buy Me a Coffee. Setup help, the supported firmware and troubleshooting were only in the README.

**The Fix:**
- New **Tips & Troubleshooting** page under Help & Support, covering setup, supported firmware (1.064 and later, including 3.x; 2.x isn't supported), the Equipment page, heat control, pumps and the chlorinator, rules and dashboards, and troubleshooting.
- It opens at the top of the page. On a phone, picking a topic takes you straight to it.
- No changes to how anything works. The drivers are bumped to 1.8.1 to keep every file on the same version.

**Action needed:**
Update through HPM. No Done needed.

---

**Release: Pentair IntelliCenter v1.8.0**
Heat control reworked for IntelliCenter 3.x.

**Problem:**
- On newer firmware, some heaters couldn't be turned on from Hubitat.

**The Fix:**
- **Heat source** is now set the same way the Home Assistant integration does it.
- **heatSources** on the Pool and Spa devices shows the heat choices your panel offers, using your heater names.
- **heaterMode** now shows **Heating**, **Idle** or **Off**.
- Old heat source names still work.
- **Supported firmware:** 1.064 and later, including 3.x. The withdrawn 2.x line isn't supported.

**Action needed:**
Update through HPM. No Done needed. If a rule or dashboard uses **heaterMode**, check it against the new values.

Thanks to CuriousB for testing.

---

**Release: Pentair IntelliCenter v1.7.2**
Tidier main page banner.

**Problem:**
- The banner's spacing and size didn't match Hubitat's built-in apps.

**The Fix:**
- Spacing and size now match Hubitat's built-in apps.
- It stacks cleanly on a phone.
- Same change as Reolink 1.6.17.

**Action needed:**
Update through HPM. No Done needed.

Thanks to gopher.ny.

---

**Release: Pentair IntelliCenter v1.7.1**
Gentler on the hub after a reboot.

**Problem:**
- The controller's live updates could arrive while the hub was still starting up, and one could be dropped with a "Too many events pending" error.

**The Fix:**
- The Bridge now waits 3 minutes after the hub starts before connecting.
- **Done**, **Initialize** and **Refresh** still connect right away once the hub has been up 5 minutes.
- The Full-only message log is no longer built when Full logging is off.

**Action needed:**
Update through HPM. No Done needed.

---

**Release: Pentair IntelliCenter v1.7.0**
Choose which equipment Hubitat creates, with one log setting for every device.

**The Fix:**
- **Equipment page:** choose which equipment Hubitat creates. Deleted devices stay deleted.
- **Log level:** one setting in the app for every device, with all logs under the app.
- **Dark mode.**
- **Connection:** reconnects on its own if the controller goes quiet.
- **Devices** only change when a command was actually sent.
- **Pump** shows the running body's water temperature.
- **Body devices** get plain command names. The old ones still work.
- **Heat Lock** now covers every heat change.
- **Chlorinator:** salt cells reported by the controller get their own device.

**Action needed:**
Update through HPM. No Done needed. The Bridge switches over on its own within a minute.

---

**Release: Pentair IntelliCenter v1.6.4**
Main page refresh.

**The Fix:**
- New status card, equipment tiles and **Help & Support** section.
- No functional changes.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.6.3**
The app moved in the hub sidebar.

**The Fix:**
- The app now appears under **Integrations** instead of **Apps**.
- No functional changes.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.6.2**
Dashboard tile updates.

**The Fix:**
- Updated the dashboard attributes for the **Pump**, **Spa** and **Pool** tiles.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.6.1**
Fixed installing through HPM.

**Problem:**
- The app and drivers didn't all load correctly through HPM.

**The Fix:**
- All drivers and the app now load correctly through HPM.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.6.0**
Fixed installing through HPM.

**Problem:**
- The app and drivers didn't all load correctly through HPM.

**The Fix:**
- All drivers and the app now load correctly through HPM.
- Includes the fixes from 1.5.9.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.5.9**
Air temperature and Refresh fixes, and polling that recovers on its own.

**Problem:**
- The air temperature sensor wasn't polled automatically.
- The refresh button didn't work properly for all device types.

**The Fix:**
- **Air temperature** is now polled automatically.
- **Refresh** is fixed for all device types.
- **Polling** now has a watchdog that restarts it if it stops.
- Added Community and PayPal links to the app and all device pages.
- Includes the fixes from 1.5.8.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.5.8**
Fixed turning the pool or spa on from a dashboard.

**Problem:**
- Tapping the switch on a dashboard failed with an error, because the Body driver called a method that didn't exist.
- The Heat Lock warning showed the wrong command name.
- The Bridge watchdog could fire immediately on first boot.

**The Fix:**
- **On** works from the dashboard switch.
- **Heat Lock** warning shows the right command.
- **Bridge watchdog** no longer fires on first boot.
- **IntelliCenter 2** firmware compatibility fixed.
- The Bridge no longer rewrites a setting on every update from the controller.
- **Refresh** requests now go through the Bridge correctly for all device types.
- Corrected old version numbers in the Body driver logs.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.5.6**
Air temperature now updates on its own.

**Problem:**
- The air temperature sensor didn't update automatically.
- The Pump driver reported the wrong version (1.5.4).

**The Fix:**
- Sensors are now included in the scheduled poll.
- The Pump driver shows the right version.

**Action needed:**
Update through HPM.

---

**Release: Pentair IntelliCenter v1.0.0**
First release.

**The Fix:**
- Local connection to Pentair IntelliCenter pool controllers.
- Finds circuits, bodies, pumps, sensors and the chlorinator on its own.
- Pool and spa on/off, temperature readings, pump RPM and watts, salt chlorinator and heater control.

**Action needed:**
None.
