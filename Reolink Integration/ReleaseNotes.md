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

Thanks to @USER for the detailed screenshots and logs.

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

