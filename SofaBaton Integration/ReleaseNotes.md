**Release: Sofabaton Integration v1.1.11**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting was mostly paragraphs. Setup steps ran together, so it was easy to miss one.

**The Fix:**
- Setup is now numbered steps, one action each, tagged **HUBITAT** or **SOFABATON APP** so you know which app you should be in.
- All 15 topics have short explanations, and most have a colored box with the main thing to know. The finer points are under **More detail**.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed.

---

**Release: Sofabaton Integration v1.1.10**
On an X1S, powering off from the remote now turns the activity off in Hubitat too.

**Problem:**
- When an X1S sent `off` to Hubitat over local HTTP, the hub device's switch turned off but the running activity stayed on.

**The Fix:**
- A body of `off` now turns off every activity on that X1S, then the hub switch. It's all local, no cloud webhook needed.
- Tips, X1S setup step 3 now covers adding the `off` command to each activity's shutdown sequence. The setup guide was missing it.
- X2 is unchanged, it already did this over MQTT. The Bridge and Activity drivers have no other changes and are bumped to 1.1.10 to keep every file on the same version.

**Good to know:**
- Switching straight from one activity to another on an X1S shows off for a moment, then the new activity turns on. If a rule reacts to off, have it wait until off has stayed for a few seconds.

**Action needed:**
Update through HPM. No Done needed. X1S owners: if you don't have an `off` command yet, see Tips, X1S setup step 3.


---

**Release: Sofabaton Integration v1.1.9**
Adding a second X2 now works, and the app tells you when a hub's MAC is wrong.

**Problem:**
- A second X2 could be added with a MAC that doesn't match the one it uses in MQTT, for example one typed from the box or the router. Hubitat then ignored everything that hub sent, with nothing in the logs, so its activities never loaded.
- Add Hub didn't stop a MAC that was already added, and if a found hub was picked and a different MAC typed, it quietly used the picked one.
- Find My X2 only listed a hub after an activity change, so a hub that had only sent other traffic didn't show up.

**The Fix:**
- Add Hub won't save with an invalid MAC, a MAC another hub already uses, or a picked hub and typed MAC that disagree, and it says which.
- A typed MAC that Hubitat hasn't heard from gets a warning, listing the MACs it is hearing from.
- Any traffic from an X2 that isn't added yet now counts for Find My X2, and is logged once at Normal.
- An X2 hub that hasn't replied shows on its card which MAC Hubitat is hearing from instead, with the fix: remove the hub, then add it again with Find My X2.
- New in Tips: setting up more than one X2, and checking Settings, Connections, MQTT to see whether each X2 and the Bridge are connected to the broker.
- The Remote and Activity drivers have no other changes. They're bumped to 1.1.9 to keep every file on the same version.

**Action needed:**
Update through HPM. No Done needed. If a second X2 is stuck on "Waiting for the hub to reply", open the app's main page, check the hub card, and re-add it with Find My X2.

Thanks [@eric22](https://community.hubitat.com/u/eric22) for reporting it.

---

**Release: Sofabaton Integration v1.1.8**
The hub device's switch now works like Harmony's: on while an activity runs, and it can start or stop activities.

**Problem:**
- Each hub device had a switch, but nothing ever set it. Rules couldn't use one device to check whether anything was running, and turning it on or off didn't control anything.

**The Fix:**
- The hub device's switch is **on** while any activity on that hub is running, and **off** when none are, including after the remote's Power Off key.
- Turning the hub device **off** stops the running activity.
- Turning the hub device **on** starts the activity picked under **Hub switch** in Edit Hub. Left on the default, it starts the last activity used.
- The hub card on the main page shows the hub switch state and what On starts.
- Starting and stopping need X2, or an X1S activity with a webhook. Follow-only X1S activities still update the switch state.
- The Bridge driver has no other changes. It's bumped to 1.1.8 to keep every file on the same version.

**Action needed:**
Update through HPM. No Done needed. To pick what On starts, open Edit Hub on the main page.

Thanks [@mjarends](https://community.hubitat.com/u/mjarends) for the suggestion.

---

**Release: Sofabaton Integration v1.1.7**
Tips & Troubleshooting opens at the top of the page.

**Problem:**
- Opening Tips & Troubleshooting from the main page could land at the bottom of the page, so you had to scroll back up to the topics.

**The Fix:**
- The Tips page scrolls to the top when it opens. On a phone, picking a topic takes you straight to it.
- No other changes. The Bridge, Remote and Activity drivers are bumped to 1.1.7 to keep every file on the same version.

**Action needed:**
Update through HPM. No Done needed.
