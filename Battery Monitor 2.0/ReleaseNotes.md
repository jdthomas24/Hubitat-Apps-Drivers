**Release: Battery Monitor 2.0 v2.8.4**
Replacement history is easier to read, and you can log a new battery right from it.

**Problem:**
- Logging a replacement by hand was buried under Device management, then Device actions, then finding the device in the list.
- Replacement history listed every change, so a device showed up once for each battery it ever had.
- After a big jump in battery level, the app waits for a newer report (or up to 12 hours) before logging a replacement on its own. Logging it by hand during that wait didn't cancel it, so the same battery change could be logged twice.

**The Fix:**
- **Replacement history** now shows **one line per device**: its level now, when the battery went in, how long it's been in use, and how long the **last battery** lasted. Every entry is still kept, and **See every past battery for a device** above the list opens the full history.
- **Log or reset a battery** is at the top of the same page. Pick the device, then **Log replacement** (new battery) or **Reset drain history** (same battery, start its numbers over).
- Logging by hand clears the wait for that device, so the automatic entry no longer follows. This applies to the history page, Device actions and Bulk actions.
- A dead battery (5% or below) logged by hand before the device reports its new level is no longer logged again when that report comes in over the next 3 days.
- The same buttons are still in Device actions.

**Action needed:**
Update through HPM. No Done needed. If you already have a double entry, delete the newer one from the Replacement history page.

---

**Release: Battery Monitor 2.0 v2.8.0**
Cliff alerts now catch a Li-ion cell that crashes in a run of smaller drops, not just one big one.

**Problem:**
- Cliff detection only compared each reading to the one before it. A forum user's cell went from 100% to 1% in about 8 hours, but in steps of 20 to 32%, so the 40% threshold never fired.
- Failing Li-ion cells often bounce back up for a while after a drop (that cell went from 69% back to 98%), which reset the starting point for the next comparison.
- A cliff that kept falling could send an alert every hour.

**The Fix:**
- New **Slide** check: an urgent alert when a cliff-enabled device falls a set amount below its **highest reading in a recent window**. Default 50% within 12 hours. Because it measures from the high point, a bounce can't reset it. On the reported readings it would have alerted at 5:44 PM, about 6 hours before the battery hit 1%.
- The existing check is now called **Step** and works the same (default 40% between two readings).
- **One alert per cliff.** The device stays quiet while it keeps falling, and re-arms once the level holds 90% or more for 12 hours (a new or recharged cell) or after 7 days.
- Step, Slide and the slide window (6, 12 or 24 hours) are under **Device management → Auto-detection**.
- The **Li-ion cliff alerts** tip explains both checks, the bounce, and how to tune them.

**Action needed:**
Update through HPM. Slide detection is on for every cliff-enabled device with the defaults. No Done needed.

Thanks to @USER for sharing the readings that showed the gap.

---

**Release: Battery Monitor 2.0 v2.7.6**
Choose your date format and clock.

**Problem:**
- Dates were always shown as MM/DD/YYYY, which reads backwards in the UK and much of the world, and times mixed 12 and 24-hour formats.

**The Fix:**
- New **Dates and times** section on the Scan interval & dates page:
  - **Date format:** MM/DD/YYYY (US), DD/MM/YYYY (UK, EU) or YYYY-MM-DD.
  - **Clock:** 12-hour or 24-hour.
- Applies to the replacement history, notifications, the snooze time and the web portal.
- Display only: your existing history is kept as is and shows in the new format right away.
- Nothing changes until you pick a format. The Battery Summary notification now follows the clock setting too (12-hour unless you choose 24-hour).

**Action needed:**
Update through HPM. To change the format, open **Scan interval & dates**.

Thanks to @USER for the suggestion.
