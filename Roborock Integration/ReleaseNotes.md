**Release: Roborock Integration v1.1.7**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting was mostly paragraphs and long lists, so the part you needed was easy to miss.
- The topics were out of order. Setup was fifth, and **Next topic** jumped between sections.

**The Fix:**
- All 15 topics now have labels, steps or statuses on the left with a short explanation next to each one.
- Most tips have a colored box with the main thing to know. The finer points are under **More detail**.
- Topics are in order, and the page opens on **Setup**.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed.

---

**Release: Roborock Integration v1.1.6**
The app now tells you when a remap changed your vacuum's room IDs.

**Problem:**
- Remapping your home can give rooms new IDs. Nothing told you, so a rule could clean the wrong room.
- Rescan updated room names but didn't ask the vacuum for its room IDs. Those could take up to 6 hours.
- Until the new names came in, a changed ID could still show the old room's name.
- Every Rescan told you to enter IP addresses and tap Done, even when your vacuums were already set up.

**The Fix:**
- New **map changed** banner with your vacuum's name, and a tag on its card. It clears after a Rescan. Renaming a room or switching floors doesn't set it off.
- **Rescan vacuums and rooms** now reads the room IDs from each vacuum too.
- An old name is only kept if it's the same room. Otherwise it shows as "Room 16" until the real name arrives.
- Rescan only asks for an IP address when a vacuum doesn't have one.
- Multi-level homes: the room list follows a floor change within a few minutes.
- New **After a remap** tip (Tips & Troubleshooting, Using it) and README section. Diagnostics now includes the vacuum's room ID list.

**Action needed:**
- Update through HPM. No Done needed.
- Remapped before this update? The app can't see that one. Tap **Rescan vacuums and rooms** once and check any rules that use room IDs.

---

**Release: Roborock Integration v1.1.4**
New **mission** attribute tells a finished clean from a recharge stop partway through a job.

**Problem:**
- When a big job stops so the vacuum can recharge, state reads charging and switch goes off, the same as when the job is done. Rules waiting for "done" fired early.

**The Fix:**
- New **mission** attribute: **in progress** while a job is open (including charging to finish it), **complete** once it actually ends.
- For a "vacuum done" rule, trigger on mission changing to complete.
- A job paused and sent to the dock stays in progress until it's resumed or cancelled in the Roborock app.
- New **Finished or recharging** tip (Tips & Troubleshooting, Using it) and README section, with the status data behind it.

**Action needed:**
- Update through HPM. No Done needed. mission shows on the next status check.

Thanks to [@mluck](https://community.hubitat.com/u/mluck) for catching the recharge stop in Diagnostics.

---

**Release: Roborock Integration v1.1.3**
Sign-in now finds your Roborock server for you with a new **Auto** region.

**Problem:**
- The Region list only offered US, EU, CN and RU. Roborock has no separate server for places like Australia or Asia, so users there couldn't tell which one to pick, and the wrong one failed with "couldn't find that account".

**The Fix:**
- New **Auto (find my account)** Region, now the default. Sign-in asks each Roborock server in turn and uses the one that knows your email.
- Picking a region still works: it's tried first, then the others if it doesn't know the account.
- Once signed in, the server found shows under your email (for example, "EU server").
- Already signed in? Nothing changes for you.

**Action needed:**
- Update through HPM. No Done needed.

Thanks to the Australian user who asked about a server for their region.

---

**Release: Roborock Integration v1.1.2**
Vacuum Scene now runs a scene by its name, not just its ID.

**Problem:**
- Vacuum Scene only took a scene's ID, so rules showed numbers like `4581923` instead of the scene's name.
- Rebuilding a scene in the Roborock app gives it a new ID, which quietly broke any rule using the old one.

**The Fix:**
- **Vacuum Scene** takes the scene's **name** (for example `After Dinner`, not case-sensitive) or its **ID**. Names come from the vacuum's scenesList.
- IDs work exactly as before, so existing rules don't change.
- If no scene has that name, the log says so, the scene list refreshes (at most once every 5 minutes) and nothing is sent to Roborock.
- Rooms and scenes tip, Buttons tip and README updated. Keep scene names unique, since a name matches the first scene with it.

**Action needed:**
- Update through HPM. No Done needed.

Thanks to [@loverso](https://github.com/loverso) for the idea and the pull request.

---

**Release: Roborock Integration v1.1.1**
The vacuum's button feature is now documented, with a Buttons tip and a note on the device page.

**Problem:**
- Each vacuum has a **Set Number of Buttons** setting, but nothing explained what it was for, so it looked like a leftover.

**The Fix:**
- New **Buttons** tip (Tips & Troubleshooting, Using it) and README section: set how many buttons you want, give each one a Button Controller or Rule Machine action (a room clean, a scene, anything), and add the vacuum to a dashboard as a Button tile for one-tap control.
- The setting on the device page now says what it does and points to the tip.
- The feature is staying. Pushing a button only sends the event; your rules decide what the vacuum does.

**Action needed:**
- Update through HPM. Nothing else needed. Not using buttons? Leave it at 1.

Thanks to the user who asked about the Number of buttons field.

---

**Release: Roborock Integration v1.1.0**
Refresh now brings in new scenes, plus under-the-hood reliability and security work, especially for homes with more than one vacuum.

**Problem:**
- New scenes only showed up after Initialize or the daily refresh. Tapping **Refresh** didn't bring them in.
- With two or more vacuums, replies and updates arriving at the same moment could step on each other: a held command could be missed, a MAC or room list could be lost, and two vacuums dropping off Wi-Fi together could collide while their IPs were being checked through Roborock's cloud.
- The Roborock sign-in and local keys were stored as plain text in the app's state.

**The Fix:**
- **Refresh** on a vacuum also re-reads its scene list from Roborock, with the same 5-minute limit as Initialize. If it was read recently, the log says when it can read them again. Room names stay on the daily read and Rescan, since Roborock limits how often those can be read.
- Each vacuum device now handles one thing at a time, so a reply always sees the command that triggered it. Vacuums still run side by side.
- Shared data in the app and drivers moved to thread-safe storage, so simultaneous updates from different vacuums are all kept.
- IP checks through Roborock's cloud run one at a time. A second vacuum waits its turn instead of overwriting the first, and the 10-minute limit only counts checks that actually ran.
- Your Roborock sign-in and local keys are now stored encrypted. Existing values are encrypted automatically on first use.

**Action needed:**
- Update through HPM. No Done needed.
- **Moving to a new hub later:** encrypted values can't be read on a different hub, so sign in again in the app and tap **Rescan** after restoring.
- **Multiple vacuums?** This release matters most for you. Please run it for a few days and post in the thread whether both vacuums stay connected, and what you see if one drops off Wi-Fi.

Thanks to everyone who reported and reviewed, and to the user who asked for Refresh to bring in scenes.

---

**Release: Roborock Integration v1.0.7**
Room and scene names catch up right away, polling can't stall, commands sent while reconnecting all go through, and two more models are confirmed. (1.0.6 was an internal build and wasn't released; its changes are included here.)

**Problem:**
- After a Rescan, **roomsList** and **scenesList** kept the old names until the vacuum's next Initialize. The same lag hit the daily room refresh, scene list changes and a new IP found through Roborock's cloud.
- If a status reply from the vacuum was lost or came back empty, polling could stop while the device still showed online. State and battery froze until a command, a Refresh or a reconnect.
- Commands sent while the vacuum was reconnecting replaced each other, so only the last one went out. **Vacuum Rooms** with a mop water level lost the water level.
- A failed scene read during Rescan emptied that vacuum's scene list, and a failed refresh blocked a retry for 5 minutes.
- When Roborock refused the home read during Rescan (too many requests or an expired sign-in), the app only said "Couldn't read your vacuums."
- Picking **Full** logging without tapping Done left it on with no 30-minute shutoff.

**The Fix:**
- The app tells each vacuum about a change a second later, once the new names, IP or key are saved.
- Every poll schedules a backup poll first, so polling always continues. A normal reply replaces it with the usual timing.
- Commands sent while reconnecting are queued (up to 5) and go out in order, 2 seconds apart, once connected.
- A failed scene read keeps the old list and can retry right away.
- Rescan shows the proper message when Roborock refuses it: wait an hour, or sign in again.
- Full logging's 30-minute shutoff starts as soon as Full is picked.
- The **Area unit** setting and the Tips page now note that changing the unit renames the clean area attribute, so rules using it need updating.
- **Confirmed models:** Qrevo 2 Pro and Qrevo Curv 2 Flow added to Tips and the README.
- **Roadmap** section added to the README.

**Action needed:**
Update through HPM. No Done needed.

Thanks [@mavrrick58](https://community.hubitat.com/u/mavrrick58) and the Qrevo 2 Pro owner for the reports and the detailed code review.

---

**Release: Roborock Integration v1.0.5**
Rooms and scenes now show on each vacuum's card, room names survive signing out, and the dock can empty the bin or wash the mop from Hubitat.

**Problem:**
- Signing out cleared the room names, so **roomsList** fell back to Room 1, Room 2 and so on.
- The only place to see room and scene IDs was the device page, buried in **roomsList** and **scenesList**.
- Renamed rooms only caught up after a manual Rescan.
- There was no command to empty the bin or wash the mop, and the Execute tip only listed a few commands. Guessing a command name got a bare "unknown_method" in the logs.

**The Fix:**
- **Vacuum cards** on the app's main page: each vacuum gets its own card listing its rooms and scenes with their IDs, and a green dot marks the room it's cleaning now.
- **Signing out keeps room and scene names.** The banner reads **Signed out**, rooms show as last known (with the date), and scenes are greyed out until you sign in. Rooms still clean by ID.
- **Room names refresh once a day**, along with the scenes (one extra read from Roborock per day).
- **Dock Control:** Empty Bin, Wash Mop, Stop Emptying or Stop Washing, while docked.
- **Execute** tip and README list more commands: dock jobs, mop dryer time, child lock, voice volume, every fan and mop value, and read-only commands.
- A command the vacuum doesn't know now logs a plain warning instead of "unknown_method".

**Action needed:**
Update through HPM. If you're signed out and your rooms already show as Room 1, Room 2, sign in once to bring the names back; after that they stay when you sign out.

---

**Release: Roborock Integration v1.0.3**
Fixes the 1.0.2 update failing to install.

**Problem:**
- Updating to 1.0.2 failed in HPM with "Failed to upgrade driver". The new, complete error list was longer than the hub allows for an attribute's list of fixed values (1,024 characters), so the hub wouldn't save the vacuum driver.

**The Fix:**
- **error** is now a text attribute instead of a fixed list. It shows the same messages and updates the same way, and new codes can be added without hitting the limit.
- Everything from 1.0.2 is included: the full Roborock error list, the Errors and alerts tip, and the Q7 Max wording.

**Action needed:**
Update through HPM. If 1.0.2 failed for you, this one installs over it; your vacuums kept running on the previous version in the meantime. If a rule picked an error from a dropdown, open it once and check the value is still set.

---

**Release: Roborock Integration v1.0.2**
Vacuum and dock errors now use Roborock's full, current list.

**Problem:**
- The error list came from an older driver. It stopped at code 24, several labels didn't match what Roborock means (for example code 8, "robot trapped", showed as "device stuck"), and about 20 newer codes weren't listed.

**The Fix:**
- **error** uses the full list from python-roborock (the library behind Home Assistant's Roborock integration), in Roborock's own wording: LiDAR blocked, robot trapped, VibraRise jammed, robot on carpet, water tank and wash roller errors, and more.
- **dockError** wording corrected (for example code 42 is "maintenance brush jammed").
- A code that still isn't listed shows as "error" plus its number, and the log asks you to post it in the forum thread.
- New **Errors and alerts** tip: how to alert on any error, and why a trapped robot can report "filter blocked or wet".
- Supported models wording: older Q7 models like the Q7 Max work; only the newer B01 Q7 / Q10 models aren't supported.

**Action needed:**
Update through HPM. If a rule checks for one exact error text, check it against the new wording. Rules that look for "no error" keep working.

---

**Release: Roborock Integration v1.0.1**
Rescan no longer throws an error, and your vacuums pick up new rooms and scenes right away.

**Problem:**
- After a Rescan, the logs showed `No signature of method: ...Roborock_Cloud_Helper...configChanged()`.
- Rescan was telling every device under the app to reload, including the hidden Roborock Cloud Helper, which has nothing to reload. The error stopped that step partway, so a vacuum could keep its old rooms and scenes lists until its daily refresh.

**The Fix:**
- Rescan now only reloads the vacuums and skips the Cloud Helper. No more error, and every vacuum gets the new lists as soon as the scan finishes.

**Action needed:**
Update through HPM. If you added or renamed rooms or scenes recently, tap **Rescan** once afterward.

---

**Release: Roborock Integration v1.0.0**
Roborock Integration is out of beta.

**Problem:**
- The beta build was set up for testing: Full logging stayed on for 3 hours, there was no list of confirmed models, and the Diagnostics button had no note saying what it's for.

**The Fix:**
- Full logging turns itself off after 30 minutes.
- New **Confirmed models** page in Tips & Troubleshooting (and the README): Qrevo Curv X, Saros 10R and S8 MaxV Ultra (L01), Qrevo MaxV and Q5 Max+ (1.0).
- **Diagnostics** stays for support, with a note on the vacuum device that it's only needed when asking for help and doesn't change anything on the vacuum.
- Beta labels removed from the app, Tips and README.
- Now listed in my HPM repository: search for **Roborock Integration**.

**Action needed:**
Beta testers: update through HPM. Nothing else to do; your devices, rules and settings stay as they are.

Thanks to everyone who tested: @Sebastien (https://community.hubitat.com/u/sebastien), @USER, @USER

---

**Release: Roborock Integration v0.2.10 (beta)**
The scenes list now keeps itself up to date with your Roborock app.

**Problem:**
- scenesList only changed when you tapped Rescan in the app. Routines added or deleted in the Roborock app didn't show up (or kept showing), and Initialize or Refresh on the vacuum didn't help.

**The Fix:**
- Scenes are re-read from Roborock automatically:
  - **once a day**, early in the morning;
  - **when you tap Initialize** on the vacuum device (at most once every 5 minutes);
  - **after a scene fails to run**, which usually means it was deleted, so it drops off the list.
- Rescan still refreshes scenes too, along with rooms.
- Only the scene list is read, one vacuum at a time, so it stays well clear of Roborock's limits. Local control isn't affected, and you need to be signed in.
- The Tips page (Rooms and scenes, Cloud only) and README explain when the list updates.

**Action needed:**
Update through HPM, then tap **Done** in the app once (sets up the daily refresh; it also sets itself up within a few minutes if you don't). To see your current scenes right away, tap **Initialize** on the vacuum.

Thanks to @USER for spotting the stale scenes list while testing.

---

**Release: Roborock Integration v0.2.9 (beta)**
Filter, main brush and side brush fit on one line on a dashboard tile again.

**Problem:**
- 0.2.8 kept the tile's values from splitting on the narrow device page, but on a dashboard tile the side brush value dropped to a second line and could be cut off at the bottom.

**The Fix:**
- Tighter spacing between the three values, spread across the full width, so all three fit on one line on a dashboard tile.
- On the narrow device page, a value that doesn't fit moves to the next line whole, never split.
- Tips and README note that dashboards cut a tile off at 1,024 characters, so keep the vacuum's name to 40 characters or fewer.

**Action needed:**
Update through HPM. The tile refreshes on its next update, or tap Save Preferences on the vacuum to see it right away.

---

**Release: Roborock Integration v0.2.8 (beta)**
The dashboard tile now reads cleanly on the device page too.

**Problem:**
- On the device page, where the column is narrow, the tile split words across lines ("Onli / ne", and the filter and brush percentages broke in the middle).

**The Fix:**
- The Online/Offline badge and each filter and brush value stay in one piece. When space runs short, whole items move to the next line instead.
- No change on dashboards.

**Action needed:**
Update through HPM. The tile refreshes on its next update, or tap Save Preferences on the vacuum to see it right away.

---

**Release: Roborock Integration v0.2.7 (beta)**
The dashboard tile now shows up as soon as it's turned on.

**Problem:**
- Turning on Dashboard tile didn't create the card. It only appeared after something on the vacuum changed, so a docked, fully charged vacuum could go a long time without one.

**The Fix:**
- The card is built a couple of seconds after Save Preferences.
- If the card is ever missing while the tile is on (after a hub restart, for example), the next status check builds it.

**Action needed:**
Update through HPM. If you already turned on Dashboard tile, the card appears within the docked poll time, or tap Save Preferences on the vacuum to see it right away.

---

**Release: Roborock Integration v0.2.6 (beta)**
New dashboard tile that shows the vacuum's health at a glance.

**Problem:**
- There was no quick way to see the vacuum's status, errors and maintenance on a dashboard without several separate tiles.

**The Fix:**
- New **Dashboard tile** preference on each vacuum (off by default). Turned on, the new `tile` attribute holds a small health card: status and battery, online or offline, any vacuum or dock error, the current or last clean, cleaning progress while it runs, and filter and brush life while docked.
- The card updates at most once a minute, and only when something on it changes, so it adds almost no load.

**Action needed:**
Update through HPM. To use it, turn on **Dashboard tile** on the vacuum device, then add an **Attribute** tile on your dashboard with the attribute `tile`.
