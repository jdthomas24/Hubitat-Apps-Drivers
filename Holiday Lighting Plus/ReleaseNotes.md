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

