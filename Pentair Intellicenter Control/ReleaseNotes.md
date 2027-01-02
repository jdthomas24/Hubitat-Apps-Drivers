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
