**Release: Device Health Monitor v1.8.4**
DHM now knows when you've disabled a device in Hubitat.

**Problem:**
- A device you disabled on purpose, like holiday lights or something waiting on a repair, ended up as Offline under **Needs attention**.

**The Fix:**
- **New label.** It now says **Disabled in Hubitat** instead of Offline, Poor or any other rating, on every page, in the web portal and in messages.
- **New setting.** Turn off **Monitor disabled devices** in **Settings, General** to leave them alone. They stay in your list, but aren't checked, counted as issues or put in messages.
- **Fresh start.** When you enable a device again, the time it was disabled doesn't count against it.
- **Banner.** The counts now have colors. If you have disabled devices, it shows how many and where the setting is.

**Action needed:**
Update through HPM. No Done needed.

Disabled devices are still monitored unless you change it. If you don't want them under **Needs attention**, turn off **Monitor disabled devices** in **Settings, General**.

Thanks to [@John_Land](https://community.hubitat.com/u/john_land) for the suggestion.

---

**Release: Device Health Monitor v1.8.3**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting was mostly long paragraphs, so the part you needed was easy to miss.

**The Fix:**
- **Colored labels.** Each tip shows the same labels you see in the app, like Quiet, Poor, Verified and No answer, with a short explanation next to each one.
- **One takeaway.** Most tips have a colored box with the main thing to know, including when there's nothing to do.
- **Less to read.** The finer points are still there, under **More detail**.
- All 15 topics are updated, and they match the new tips in Battery Monitor 2.0.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed. Monitoring, settings and history are the same.

---

**Release: Device Health Monitor v1.8.2**
Fixed the hub radio check reporting Z-Wave devices as no answer when they had answered.

**Problem:**
- Deep Verification and scans showed "hub radio check, 0 answered" even when Hubitat's Z-Wave Details showed the devices replying.
- The hub sends its radio times without a time zone (for example 2026-11-21T05:59:18.088), and DHM only read times that included one. Every Z-Wave answer was missed.
- After 3 missed checks in a row, a working mains device could be marked Offline. Devices could also sit at Pending because the radio check never confirmed them.

**The Fix:**
- DHM now reads the hub's radio times with or without a time zone, with or without fractions of a second.
- Misses counted before 1.8.2 were false, so they're cleared on their own the first time the app runs after updating.
- Devices that answer the next radio check move to Verified, and anything marked Offline by those false misses is rated again on the next scan.

**Action needed:**
Update through HPM. No Done needed. To confirm right away, run Deep Verification. The hub radio check line should now show answers.

Thanks to @REPORTER for the detailed report and for pinpointing the time format.
