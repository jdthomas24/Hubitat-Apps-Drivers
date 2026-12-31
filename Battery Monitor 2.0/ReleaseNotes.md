**Release: Battery Monitor 2.0 v2.8.9**
Battery Monitor now knows when you've disabled a device in Hubitat, the same as Device Health Monitor 1.8.4.

**Problem:**
- A device you disabled on purpose, like holiday lights or something waiting on a repair, ended up as Stale under **Needs attention**.

**The Fix:**
- **New label.** It now says **Disabled in Hubitat** instead of Stale, on every page, in the web portal and in messages.
- **New setting.** Turn off **Monitor disabled devices** in **Settings, General** to leave them alone. They stay in your list with their last battery level, but aren't counted as issues or put in messages.
- **Better drain numbers.** The time a device is disabled no longer counts toward its drain.
- **Banner.** The counts now have colors. If you have disabled devices, it shows how many and where the setting is.
- **Scan interval & dates** is now called **General**. Nothing in it moved.

**Action needed:**
Update through HPM. No Done needed.

Disabled devices are still monitored unless you change it, and can still show **Low** or **Dead**. If you don't want them under **Needs attention**, turn off **Monitor disabled devices** in **Settings, General**.

Thanks to [@John_Land](https://community.hubitat.com/u/john_land) for the suggestion.

---

**Release: Battery Monitor 2.0 v2.8.8**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting was mostly long paragraphs, so the part you needed was easy to miss.

**The Fix:**
- **Colored labels.** Each tip shows the same labels you see in the app, like Normal, High, Learning and Low, with a short explanation next to each one.
- **One takeaway.** Most tips have a colored box with the main thing to know, including when there's nothing to do.
- **Less to read.** The finer points are still there, under **More detail**.
- All 13 topics are updated.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed. Monitoring, settings and history are the same.

---

**Release: Battery Monitor 2.0 v2.8.7**
Easier to read, and easier to log a new battery.

**Problem:**
- Good, Fair and Poor were used for both the battery level and its health, so one battery could be "Good" and "Poor" at once.
- Logging a battery by hand was hard to find, and could end up in the history twice.
- After a battery change, nothing showed that the app had noticed it.

**The Fix:**
- **Plain words.** The level is a colored percentage. **Health** is now **Drain**, and it's either **Normal** or **High** (take a look). New devices show **Learning**. **Time left** has its own column.
- **Draining faster lately** replaces Moderate Drain and Heavy Drain. It was fine before, and something changed.
- **New batteries show up right away.** The device moves to the top of the history with a **New battery detected, will log automatically** tag, so you know the app saw it.
- **Replacement history** shows one line per device, with how long the last battery lasted. Tap the days to see older ones.
- **Log a replacement** or **reset drain history** at the top of that same page. Logging by hand no longer creates a second entry.
- **Auto-detection** is now under **Settings** on the main page.
- The tips, notifications and web portal use the same words.

**Action needed:**
Update through HPM. No Done needed. Your settings and history carry over, and the same devices count as high drain.
If a rule reads the text of Battery Monitor's notifications, check it. Poor, Fair, Good and Excellent now read "Low (25% or less)", "26 to 70%", "71 to 99%" and "Full (100%)".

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
