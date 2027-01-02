Release: Pentair IntelliCenter v1.9.0 Start the pool or spa without heat, and plain switches for Google Home.

Problem:

Turning the pool or spa on also starts the heater when a heat source is selected on the controller.
Hubitat's built-in Google Home app doesn't accept the Pool and Spa devices.
The Fix:

New Start without heat toggles on the Equipment page, one for the pool and one for the spa. When one is on, turning that body on from Hubitat turns its heat source off first. Heat And Start still heats.
New optional Pool Switch and Spa Switch on the Equipment page: plain on/off switches you can share with Google Home. With Start without heat on, they are named Pool without heat and Spa without heat. Thanks to bkhall for the switches.
All of this is off by default, so nothing changes unless you turn it on.
Good to know:

Heat stays off on the controller until you pick a heat source again or use Heat And Start.
Starting from the Pentair app, the panel, a schedule or a circuit group isn't affected.
Action needed: Update through HPM. No Done needed. To use the new options, open the app and tap Equipment.

Release: Pentair IntelliCenter v1.8.3 The tips are easier to read.

Problem:

The tips were lists of small print, and Troubleshooting mixed connection, heat and salt problems together.
The Fix:

Every topic now has labels or numbered steps with a short explanation next to each one. The finer points are under More detail.
Troubleshooting is now two topics: Connection problems and Heat or salt problems.
Action needed: Update through HPM. No Done needed. Only the tips changed.

Release: Pentair IntelliCenter v1.8.2

Quieter logs for short connection drops.
A drop that reconnects within 5 minutes logs at Normal level with a count for the day instead of a warning.
A warning comes after 5 minutes offline and an error after 30.
No change to how it reconnects.
Release: Pentair IntelliCenter v1.8.1 New Tips & Troubleshooting page in the app, the same as the other integrations.

Problem:

Help & Support only had the community thread and Buy Me a Coffee. Setup help, the supported firmware and troubleshooting were only in the README.
The Fix:

New Tips & Troubleshooting page under Help & Support, covering setup, supported firmware (1.064 and later, including 3.x; 2.x isn't supported), the Equipment page, heat control, pumps and the chlorinator, rules and dashboards, and troubleshooting.
It opens at the top of the page. On a phone, picking a topic takes you straight to it.
No changes to how anything works. The drivers are bumped to 1.8.1 to keep every file on the same version.
Action needed: Update through HPM. No Done needed.

Release: Pentair IntelliCenter v1.8.0

Heat control reworked for IntelliCenter 3.x.
Heat source is now set the same way the Home Assistant integration does it, which fixes heaters that couldn't be turned on from Hubitat on newer firmware.
Pool and Spa devices show the heat choices your panel offers in heatSources, using your heater names. heaterMode now shows Heating, Idle or Off, so check any rules or dashboards that use it.
Old heat source names still work.
Supported firmware: 1.064 and later, including 3.x; the withdrawn 2.x line isn't supported.
Thanks to CuriousB for testing.
No Done needed.
Release: Pentair IntelliCenter v1.7.2

Tidier main page banner.
Spacing and size now match Hubitat's built-in apps, and it stacks cleanly on a phone.
Same change as Reolink 1.6.17, thanks to gopher.ny.
No Done needed.
Release: Pentair IntelliCenter v1.7.1

Gentler on the hub after a reboot.
The Bridge now waits 3 minutes after the hub starts before connecting, so the controller's live updates don't arrive while the hub is still starting up (one could be dropped with a "Too many events pending" error).
Done, Initialize and Refresh still connect right away once the hub has been up 5 minutes.
Also skips building the Full-only message log when Full logging is off.
No Done needed.
Release: Pentair IntelliCenter v1.7.0

Choose which equipment Hubitat creates (Equipment page; deleted devices stay deleted).
One Log level in the app for every device, with all logs under the app.
Dark mode.
Reconnects on its own if the controller goes quiet, and devices only change when a command was actually sent.
Pump shows the running body's water temperature.
Body devices get plain command names (old ones still work), and Heat Lock now covers every heat change.
Salt cells reported by the controller get their own Chlorinator device.
No Done needed: the Bridge switches over on its own within a minute.
Release: Pentair IntelliCenter v1.6.4

Main page UI refresh (status card, equipment tiles, Help & Support).
No functional changes.
