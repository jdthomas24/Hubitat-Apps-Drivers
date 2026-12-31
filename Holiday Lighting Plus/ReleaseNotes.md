**Release: Holiday Lighting Plus v1.1.2**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting was mostly paragraphs, and sharing lights with your own rules was one very long page.
- **Holiday dates** pointed to a separate Date page the app no longer has.

**The Fix:**
- Every topic now has labels or numbered steps with a short explanation next to each one. The finer points are under **More detail**.
- **Your own rules** is now three short topics: how to set it up, a Room Lighting sample and a Rule Machine sample.
- **Holiday dates** matches the holiday page.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed.

---

**Release: Holiday Lighting Plus v1.1.1**
HPM Match Up now finds Holiday Lighting Plus when it was installed by hand.

**Problem:**
- HPM listed the old per-holiday app (Holiday Lighting Plus - Holiday) as required. Anyone who installed the app by hand from v1.0.8 on doesn't have it, so Match Up couldn't find the package.
- New HPM installs also got that old app, which isn't used anymore.

**The Fix:**
- The old per-holiday app is removed from the HPM package. New installs get only Holiday Lighting Plus.
- HolidayApp.groovy stays in the GitHub folder for anyone updating from v1.0.7 or earlier, who already has it installed.

**Action needed:**
- Installed by hand: in HPM, run **Match Up** and pick Holiday Lighting Plus. Your holidays and settings stay as they are.
- HPM users: update through HPM.

---

**Release: Holiday Lighting Plus v1.1.0**
First public beta, with the setup guide built into the app.

**Problem:**
- The Setup guide link on the main page opened the README on GitHub, taking people out of the app.
- The Getting set up tip still described setting times in Holiday schedule, from before each holiday had its own times.

**The Fix:**
- **Setup guide** on the main page now opens the in-app Getting set up page.
- Getting set up is rewritten to match the app today: lights, adding a holiday, the five holiday steps, and the optional pages.
- Includes everything from 1.0.23: the Holidays and your own rules guide and Holiday Lights Active turning off after the holiday lights.

**Action needed:**
- HPM users: update through HPM.

Thanks to the testers who helped shape this version.

---

**Release: Holiday Lighting Plus v1.0.23**
A step-by-step guide for sharing lights with your own Room Lighting or Rule Machine automations, and a fix to the Rule Machine advice from 1.0.22.

**Problem:**
- The 1.0.22 Tips said to use Holiday Lights Active in a Rule Machine Required Expression. Rule Machine checks that just before the trigger's change, so the "Holiday Lights Active turns off" trigger was skipped and the rule never took over when the holiday ended.
- When a holiday ended, Holiday Lights Active could turn off before the app turned the holiday lights off, so an automation taking over could be switched right back off.
- The holiday switch tip said the app "never turns the holiday switch off," which read as if the schedule didn't end the show either.
- There were no samples showing what to change in an automation.

**The Fix:**
- New Tips topic **Holidays and your own rules** (and README section) with the same sample built in Room Lighting and in Rule Machine, the lines to add highlighted, and what happens on a holiday night.
- Rule Machine: no Required Expression. The holiday check goes in the IF, with "Holiday Lights Active turns off" as a second trigger.
- Holiday Lights Active (and the holiday hub variable) now turn off 2 seconds after the holiday lights are handled, so your automation always runs last.
- Clearer holiday switch wording, and a note on how it differs from Holiday Lights Active.

**Action needed:**
- If you set up a Rule Machine rule from the 1.0.22 Tips, remove the Required Expression and put "Holiday Lights Active is off" in the IF instead (see the new Tips topic).
- HPM users: update through HPM.

---

**Release: Holiday Lighting Plus v1.0.22**
Easier to share lights with your own rules, and power switches can stay on for everyday lighting.

**Problem:**
- Rules that run the same lights outside the holidays had no simple way to pause during a holiday and take over when it ends. The hub variable worked but was hard to find and needed setup in Settings.
- A rule paused during a holiday doesn't fire when the holiday ends, because its sunset trigger already passed.
- Lights powered by a smart switch lost power when a holiday handed over to everyday lighting, and everyday lighting never turned those switches on.

**The Fix:**
- New **Advanced > Status switch**: creates a **Holiday Lights Active** switch that's on while holiday lights show and off when they stop. Tests don't change it.
- New main page setting **These switches power the lights** (off by default): everyday lighting turns the switches on first and waits for the lights to power up, and they stay on at the handoff from a holiday. They turn off when the lights go off.
- New Tips topic **Working with your own rules**: letting everyday lighting take over, the rule setup (Required Expression plus a "turns off" trigger), and the hub variable option.

**Action needed:**
- Update through HPM. Nothing changes until you turn on the new options.

---

