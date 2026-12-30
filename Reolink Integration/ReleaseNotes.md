**Release: Reolink Integration v1.6.27**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting was mostly long paragraphs, so the part you needed was easy to miss. Spotlight was the worst one.
- **Next topic** skipped **Login problems** and **Online or offline** until the very end.

**The Fix:**
- **Labels and short answers.** Each tip now lists the choices, steps or statuses on the left, with a short explanation next to each one.
- **One takeaway.** Most tips have a colored box with the main thing to know, including when there's nothing to do.
- **Less to read.** The finer points are still there, under **More detail**.
- **Spotlight** now lists every **Set Spotlight** choice and what it does.
- All 19 topics are updated and in the right order.

**Action needed:**
- HPM users: update through HPM now. No Done needed. Only the tips changed.
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)

---

**Release: Reolink Integration v1.6.26**
Cameras and doorbells now show whether they're online or offline.

**Problem:**
- There was no way to tell from Hubitat that a camera had lost power or dropped off the network, so rules couldn't alert on it. Behind a Home Hub or NVR, a dead camera could keep showing as awake.
- Discovery left an offline camera off the list without saying why.

**The Fix:**
- New **healthStatus** attribute (**online** / **offline**) on every camera and doorbell, for rules, dashboards and other apps.
- A battery camera that's asleep still counts as online.
- Behind a Home Hub or NVR, one small request every 5 minutes covers all its cameras. Offline is confirmed with a second check a minute later, so a quick Wi-Fi drop doesn't set off an alert. Standalone cameras use the connection they already have.
- The app's main page shows how many cameras are offline, and discovery keeps them on the list, labeled **Offline**.
- **sleepStatus** on battery cameras behind a Home Hub or NVR now follows the hub's own sleep report. While a camera is asleep, its dashboard snapshot keeps the last image instead of waking it.
- New **Online or offline** tip (Tips & Troubleshooting, Devices & connections) and README section.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)


---

**Release: Reolink Integration v1.6.25**
Set Spotlight can now change the brightness the light uses when motion turns it on.

**Problem:**
- On floodlight cameras, the level when motion turns the light on (**Light Alert** brightness in the Reolink app) is a separate setting from the manual and on-at-night brightness. **brightness only** changes just the manual level, so a rule had no way to set the motion level, for example full brightness when Away and dimmer when Home.

**The Fix:**
- New **motion brightness only** choice on **Set Spotlight** (1 to 100%). It changes only the motion level and leaves the camera's other motion settings as they are.
- New **spotlightMotionBrightness** attribute shows the camera's motion level. A change made in the Reolink app shows after a Refresh.
- Cameras without separate motion light settings log a warning and change nothing.
- Like the other brightness and mode settings, battery cameras behind a Home Hub can't change it yet.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)

Thanks to PJ ([@hubitrep](https://community.hubitat.com/u/hubitrep)) for the motion brightness code and for testing on an Elite Floodlight WiFi.

---

**Release: Reolink Integration v1.6.24**
More spotlight control for floodlight cameras: mode, schedule and brightness.

**Problem:**
- Set Spotlight could only turn the light on or off and switch Night Smart Mode on or off. Changing the light's mode, schedule or brightness meant opening the Reolink app.

**The Fix:**
- **Set Spotlight** now also offers **night smart**, **on at night** and **schedule** (with optional from and to times, HH:mm).
- New optional **brightness** (1 to 100%) on every Set Spotlight choice, plus a **brightness only** choice to change just the level.
- New **spotlightMode**, **spotlightSchedule** and **spotlightBrightness** attributes show the camera's settings. A change made in the Reolink app shows after a Refresh.
- Existing rules keep working. **Auto on** still brings back whichever mode the light last used.
- Battery cameras behind a Home Hub can't change mode, schedule or brightness yet. On and off work as before.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)

Thanks to PJ ([@iamtrep](https://github.com/iamtrep)) for the code and for testing on an Elite Floodlight WiFi.

---

**Release: Reolink Integration v1.6.23**
Cancel buttons are readable again in dark mode.

**Problem:**
- In dark mode, the **Cancel** button on the Edit connection, Add source, discovery and IP recovery pages showed dark text on a dark background, so it looked like a blank gray box. Light mode was fine.

**The Fix:**
- Those buttons now use the theme's own text color, so they read correctly in both light and dark mode.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)

Thanks to @USER for the screenshots.

---

**Release: Reolink Integration v1.6.22**
One doorbell press now gives one button event instead of several.

**Problem:**
- After a ring, the doorbell keeps reporting the press for several seconds. Every motion or person change during that time (someone walking up, setting a package down, walking away) fired another **pushed 1**, so one press could trigger a ring rule four or five times.

**The Fix:**
- The doorbell now sends **pushed 1** only when a new ring starts. It's ready for the next ring once the doorbell stops reporting the press, or after 60 seconds if that's missed.
- No Rule Machine debounce or virtual switch needed.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)


---

**Release: Reolink Integration v1.6.21**
Tips & Troubleshooting now jumps back to the top when you pick a topic.

**Problem:**
- Picking a topic near the bottom of the Tips & Troubleshooting list, or using **Next topic** at the end of an article, opened the new topic but kept the page scrolled down. You had to scroll back up to read it.

**The Fix:**
- The page now returns to the top each time a topic opens.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)

---

**Release: Reolink Integration v1.6.20**
Dashboard snapshot tiles now update on their own instead of showing the same picture forever.

**Problem:**
- The automatic snapshot refresh was skipped whenever a camera's real-time event connection was up, which is almost all the time. The saved image only changed when someone pressed **Take Snapshot**, so the Snapshot interval setting did nothing.
- The snapshot was served without telling the browser not to cache it. Even after a manual Take Snapshot, a browser or dashboard tile could keep showing the image it already had.
- The Tips page said the picture refreshed every Snapshot interval, which wasn't true.

**The Fix:**
- **Refresh when viewed:** when a dashboard tile or browser loads the snapshot URL and the saved image is older than the device's **Snapshot interval** (default 30s), the app gets a fresh one from the camera first. Cameras are only asked while something is actually showing the image, so there's no extra hub or camera load otherwise.
- **Battery devices:** an asleep battery device keeps its last image instead of being woken up for a snapshot.
- **Fallback polling:** while a source has fallen back to polling, images refresh at most every 5 minutes, same as before.
- **No caching:** snapshot replies now tell browsers not to cache the image.
- **Docs:** the Snapshot tiles topic in Tips & Troubleshooting and a new Dashboard snapshots section in the README walk through setup: run Take Snapshot once, add an Image tile with the snapshotUrl, and set the tile refresh to the Snapshot interval or longer.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)


---

**Release: Reolink Integration v1.6.19**
Login trouble is easier to understand, and the app no longer helps lock out a device after a password change.

**Problem:**
- After a password was changed on a device, the app kept retrying the old one. Each try used up one of the device's login attempts, which could lock the login for everyone, the Reolink app included.
- When the device locked its login because another app or device (an NVR or a Reolink client with an old password) kept failing, nothing pointed there.
- The source card flipped between "Last login OK" and "Login failed," which looked contradictory.
- Discovery said "No response" and suggested checking the IP and HTTPS port, even when the device answered and only rejected the login.
- The device page could show **connected** (the real-time event link) while snapshots and dashboards said unauthorized, with no sign of the login problem.

**The Fix:**
- **Wrong password:** the app stops logging in to that source until the password is saved again in its settings, with one quiet retry every 30 minutes. Saving the password retries right away.
- **Locked login:** when the device locks and Hubitat only made one or two of the failed attempts, the log and status say another app or device is failing to log in, and show when the app will try again.
- **Clearer status** under the password field and on the Device Bridge, for example "Login failed 12:41 PM: wrong username or password · waiting for the password to be saved again · last OK 12:30 PM." It also shows a lock countdown and the attempts left before the device locks, when the device reports them.
- **Discovery** now says the source answered but rejected the login, with the reason, instead of "No response."
- **New "login" attribute** on each Device Bridge: **OK** or **Failed: <reason>**, for dashboards and rules.
- New **Login problems** topic in Tips & Troubleshooting and the README.

**Action needed:**
- HPM users: update through HPM now
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware)


---

**Release: Reolink Integration v1.6.18**
Doorbells paired to some NVRs are now detected as doorbells instead of cameras.

**Problem:**
- Some NVR firmware (seen on an RLN8-410, firmware v3.5.1.368) doesn't report a paired doorbell's type. It sends no model, no doorbell ability and no visitor support for that channel.
- With nothing to go on, the app added the doorbell as a **Reolink Camera**, so it had no button (PushableButton) for doorbell presses.

**The Fix:**
- The app now also checks the doorbell light ability (**supportDoorbellLight**), which only doorbells report.
- As a last resort, a channel whose name contains "doorbell" is added as a doorbell. The name can only turn a channel into a doorbell, never into a camera, so Home Hubs that name a doorbell "Hub" are still handled correctly.
- A failed login during discovery no longer skips the remaining checks.
- Full logging now shows which check identified the channel.

**Action needed:**
- HPM users: update through HPM now.
- Built-in users: no action needed, fixes come with a future Hubitat platform update (possibly sooner on beta firmware).
- If your doorbell was already added as a Reolink Camera, delete that device, then turn its channel back on in the app so it's added again as a Reolink Doorbell. Rules and dashboards that used it will need the new device.

