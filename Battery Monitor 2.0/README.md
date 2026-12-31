# Battery Monitor 2.0 for Hubitat

> **Status: v2.8.9.** Tracks battery levels, drain and replacements for the devices you pick, with Li-ion cliff-drop alerts and an optional web portal. Companion to [Device Health Monitor](../Device%20Health%20Monitor), which watches connectivity.

## What it does

- **Level and drain** for every monitored device. Drain is how fast the battery goes down, so a failing battery is caught while its level still looks fine.
- **Draining faster lately** shows when a battery that was fine starts dropping faster. It's often the first sign of trouble.
- **Replacements detected automatically** from a confirmed upward jump, with a history of every battery and how long it lasted.
- **Li-ion cliff-drop alerts** for rechargeable cells that fail suddenly instead of draining slowly.
- **Notifications** on a schedule you choose, with snooze for when you're away.
- **Web portal** with every device on one page, for any phone, tablet or computer (optional).
- **Light and dark mode** that follow your hub's theme.

## Install

**Hubitat Package Manager (recommended):** Install → Search for **Battery Monitor 2.0**. Or Install → From a URL:
`https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Battery%20Monitor%202.0/packageManifest.json`

**By hand:** Apps Code → New App → Import, paste
`https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Battery%20Monitor%202.0/BatteryMonitor2.0.groovy`
then Save.

## Set up

1. Apps → **Add User App** → **Battery Monitor 2.0**.
2. Open **Monitored devices** and pick your battery devices.
3. Tap **Done**. That's required before the reports fill in.
4. Optional: set up **Notifications**, **General** (scan timing, date format and 12/24-hour clock), **Auto-detection**, and battery types under **Device management**.

New devices take about a week. Drain shows **Learning** until it has 5 readings over 5 days (7 for locks, smoke and CO detectors). A replacement battery starts from the last battery's drain instead, so drain shows right away as long as the old battery was tracked for at least a week. It says **From last battery** under it until the new battery has about a week of its own readings.

## Reading the report

| Battery | Level |
|---|---|
| Green | over 70% |
| Orange | 26 to 70% |
| Red | 25% or less, replace soon |
| Dead | 0%, confirmed after 3 readings |

| Drain | What it means |
|---|---|
| Normal | Nothing to do |
| High | Draining faster than it should, take a look. Starts at about 1.5% a day (about 2% for locks, 1.6% for motion, contact, smoke and CO sensors) |
| Learning | Not enough data yet |

- **Drain** is the average pace since the battery was replaced or last stepped down, so batteries that report in steps (1%, or 10% chunks) don't read as fast drain. If the level keeps setting new lows over several days, the faster recent pace takes over.
- **Time left** is the current level divided by drain, up to 365 days.
- **Stale** means no activity past the stale threshold (default 24 hours, under Settings, General).
- **Disabled in Hubitat** means you turned the device off with Hubitat's own Disable control. To leave those devices out of issues and messages, turn off **Monitor disabled devices** under Settings, General.
- Smoke and CO detectors often show **<0.01%/day**. That's normal.

## Replacements

A new battery is logged on its own when the level jumps by at least the minimum (default 30%), is confirmed by a newer battery report within 48 hours (or holds for 12 hours), and the device has some history (or the old battery was at 5% or below). Detections are at least 12 hours apart. If a battery change isn't listed (a smaller jump, an integrated battery, an unreliable reporter), add it at the top of **Replacement history**. Logging by hand clears any automatic detection still waiting on that device.

The page shows one line per device: its level now, when the battery went in, how long it's been in use, and how long the last one lasted. Tap the days under **Last battery** to see older ones. Every entry is kept.

**New battery detected, will log automatically** means the app sees the new battery and is making sure it's real. It shows at the top of the list right away, and you don't need to do anything.

The first time you change a device's battery, the days count from when the app started watching that device, so the old battery may have been in longer.

You can also reset a device's drain history from this page. If a replacement was logged by mistake, delete that device's newest history entry: the previous battery's data comes back with it.

## Li-ion cliff alerts

Li-ion cells hold a flat charge, then can drop to near dead within hours. Two checks run on every reading from a cliff-enabled device, and either one sends an urgent alert:

- **Step** (default 40%): the drop from one reading to the next, however far apart. Catches a cell that falls off in one report.
- **Slide** (default 50% within 12 hours): the drop from the highest reading in the window. Catches a cell that crashes in a run of smaller steps (for example 100, 69, 66, 46, 25 over a few hours), even when a failing cell bounces back up for a while after a drop.

You get **one alert per cliff**. It re-arms once the level holds 90% or more for 12 hours (a new or recharged cell), or after 7 days. Step, Slide and the window (6, 12 or 24 hours) are under **Settings → Auto-detection**. A healthy Li-ion cell loses a few percent a week, so the defaults leave plenty of room.

- **On automatically** for LIR2016, LIR2032, LIR2430 and LIR2450.
- **Off until you turn it on** for 18650, RCR123A and RCR2 (the same sizes come as LiFePO4).
- Set per device on **Battery Types** or **Device actions**. Assign the battery type first; it sets the default.
- Cliff alerts bypass notification snooze by default.

## Web portal

1. **Apps Code** → open Battery Monitor 2.0 → **OAuth** (top right) → **Enable OAuth in App** → **Update**.
2. Back in the app, tap **Done**. Cloud and Local links appear under **Settings → Web portal**.

Add either link to a dashboard Link tile for one-tap access. The portal refreshes every 2 minutes. It's dark by default: pick Light or Follow device under **Portal theme**, or tap the ◐ button on the portal, which each browser remembers.

## Troubleshooting

**Readings look wrong.** Battery Monitor reports what each device sends. Check the device's own page: some drivers report rarely, round heavily, or estimate from voltage, and rechargeable cells can misread in devices built for alkaline.

**High drain right after install.** Reset that device's drain history on the **Replacement history** page.

**Is it scanning?** Each scan logs a start and finish line at info level. Info logging (bottom of the main page) is on by default and can be turned off to keep logs quiet; warnings and errors still log. Debug logging adds detail and turns itself off after 30 minutes.

The app's **Tips & Troubleshooting** page covers all of this in more detail.

## Support

[Hubitat Community thread](https://community.hubitat.com/t/release-battery-monitor-2-0/162329) · [Buy Me a Coffee](https://paypal.me/jdthomas24?locale.x=en_US&country.x=US)
