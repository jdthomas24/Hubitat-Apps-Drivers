# Roborock Integration for Hubitat

> **Status: v1.1.6.** Local control of Roborock vacuums. After a one-time sign-in, Hubitat talks straight to the vacuum on your network.

## What you get

One device per vacuum with:
- **Status:** state, mission (in progress or complete), battery, error, dock error, current room, clean time, area and percent, fan power, mop mode, mop water mode, consumables
- **Commands:** Vacuum Control (Start, Pause, Resume, Dock), Dock Control (empty the bin, wash the mop), clean selected rooms (with optional mop water level), run a Roborock scene, raw commands
- **Connection:** healthStatus, IP and the local protocol in use

Attribute names match bloodtick's Roborock driver, so dashboards carry over. Command names are different (see **Moving from bloodtick's driver** below).

## Confirmed models

| Model | Local protocol |
|---|---|
| Qrevo Curv X | L01 |
| Qrevo Curv 2 Flow | L01 |
| Qrevo 2 Pro | L01 |
| Saros 10R | L01 |
| S8 MaxV Ultra | L01 |
| Qrevo MaxV | 1.0 |
| Q5 Max+ | 1.0 |

Other models that use L01 (newer: Qrevo, Saros, S8 MaxV) or 1.0 (older: S5 to S8, earlier Qrevo and Q Max) should work too. If yours isn't listed, post its **Diagnostics** report in the forum thread so it can be added.

**Not supported:** Dyad, Zeo and the newer Q7 / Q10 models that use the B01 protocol (older models like the Q7 Max work). China-market units used outside China may refuse local status (error -10002).

## Install

**HPM:** Install → Search by Keywords → **Roborock Integration**. Or Install → From a URL:
`https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Roborock%20Integration/packageManifest.json`

**By hand:** add `VacuumDriver.groovy` and `CloudHelper.groovy` in **Drivers Code** and `ParentApp.groovy` in **Apps Code**.

## Set up

1. Open **Integrations** (or **Apps**) and add **Roborock Integration**.
2. Enter your Roborock account email (leave Region on **Auto** unless you know your server), tap **Email me a sign-in code**, enter the code, then tap **Sign in**.
3. Your vacuums appear. Enter each one's **IP address** (set a DHCP reservation in your router so it doesn't change).
4. Tap **Done**. Each vacuum gets a device and connects within a few seconds (`healthStatus: online`).

The vacuum's **MAC** shows on its card and device page once connected. Set a DHCP reservation for it in your router. If the IP changes anyway and you're signed in, the app finds the new one through Roborock's cloud and reconnects.

## Local vs cloud

| Local (works with the internet down) | Needs Roborock's cloud |
|---|---|
| All status: state, room, area, time, percent, battery, errors, modes, consumables | Sign-in and **Rescan** (vacuums, local keys, room names, scenes) |
| Commands from Hubitat: Vacuum Control, Vacuum Rooms, Dock Control, fan and mop settings through Execute | **Vacuum Scene** (scenes live in your Roborock account) |
| | **Room names and scenes**: re-read once a day (automatic) |
| | **IP recovery**: finds a vacuum's new IP if it changes (automatic, only when it can't be reached) |
| | Jobs started from the Roborock app (Hubitat still tracks them locally once they start) |

Signing out doesn't stop local control: the banner reads **Signed out**, room names stay as last known, and scenes wait until you sign in again. If the app's banner says **Sign in again**, Roborock stopped accepting the saved sign-in: sign out and back in. The same table is on the app's **Tips & Troubleshooting** page.

## How it stays up to date

The vacuum doesn't send updates on its own, so the driver checks it:
- every **20 seconds** while it's cleaning, returning or at work on the dock
- every **2 minutes** while docked (**Docked poll** setting: 1, 2 or 5 minutes)
- **3 seconds** after any command

Clean area shows as **cleanArea (sq ft)** or **cleanArea (sq m)**. The **Area unit** preference on the vacuum device follows the hub by default: square meters when the hub uses Celsius, square feet when it uses Fahrenheit. Pick one there to override it. Changing it renames the attribute, so update any rules that use it.

A job started from the Roborock app or a schedule shows up within the docked poll time. A small keepalive every 30 seconds keeps the connection open.

**error** and **dockError** use Roborock's own wording (code list from python-roborock, the library behind Home Assistant's integration). For alerts, trigger a rule on **error** changing to anything but *no error*, rather than on one message. Unknown codes show as *error* plus the number.

**switch** is on while the vacuum is working (cleaning, returning, washing or emptying at the dock) and off when it's docked, paused or idle. **Refresh** checks right away and logs one line, for example "Refreshed, no changes".

### Finished or recharging

On a big job the vacuum can dock to recharge and then finish. While it charges, **state** reads *charging* and **switch** is off, the same as after a finished clean. **mission** tells them apart:
- **in progress:** a job is open, including charging partway through it or washing the mop mid-job
- **complete:** no job open; it changes once, when the job actually ends

For a "vacuum done" rule, trigger on **mission** changing to *complete*. For a recharge stop, use state *charging* while mission is *in progress*. A job paused and sent to the dock stays *in progress* until it's resumed or cancelled in the Roborock app.

Behind it is the vacuum's `in_cleaning` status field. A Qrevo MaxV charging partway through a 3-hour job reported `state 8` (charging), `in_cleaning 1` and `clean_percent 76`; after a finished clean `in_cleaning` reads 0. Home Assistant's Roborock library reads the same field.

## Rooms and scenes

- Each vacuum's card on the app's main page lists its rooms and scenes with their IDs. A green dot marks the room it's cleaning now. Signed out, rooms show as last known and scenes are greyed out.
- **roomsList** shows each room as `( Room name: ID )`. Use the IDs with **Vacuum Rooms**, e.g. `16, 17`.
- **tile:** turn on **Dashboard tile** on the vacuum device, then add an **Attribute** tile on a dashboard with the attribute `tile`. It shows the vacuum's status, battery, online or offline, any error, the last or current clean, and progress while cleaning, or filter and brush life while docked. It updates at most once a minute. A 2 x 2 tile fits the card. Dashboards cut a tile off at 1,024 characters, so keep the vacuum's device name to 40 characters or fewer (the logs warn if the card goes over). Coming from bloodtick's driver with the xxTile card, point that dashboard tile at this vacuum's `tile` attribute.
- **scenesList** shows your Roborock scenes. **Vacuum Scene** runs one through the Roborock cloud (the only command that does). Give it the scene's **name** (e.g. `After Dinner`, not case-sensitive) or its **ID**. A name survives rebuilding the scene (which gives it a new ID), an ID survives renaming it. Keep scene names unique.
- **Room names and scenes stay current by themselves:** both are re-read from Roborock once a day (early morning). Scenes also refresh when you tap **Refresh** or **Initialize** on the vacuum (at most once every 5 minutes), and after a scene fails to run (usually a deleted one). Room names only change on the daily read or a Rescan, since Roborock limits how often they can be read. Needs you to be signed in; signed out, the last known names stay.
- Renamed a room? It catches up overnight, or tap **Rescan vacuums and rooms** in the app to update it now (it refreshes scenes too). Roborock limits how often home data can be read, so Rescan waits 5 minutes between scans. If Roborock says there were too many requests (9002), wait an hour.
- Multi-level homes: room IDs only cover the map the vacuum has loaded. Switch maps in the Roborock app and the room list follows within a few minutes, or tap Rescan to update it now.
- Rescan flags a vacuum that's no longer in your Roborock account (Not in your Roborock account on its card). Its device is kept until you turn off Include on its card and tap Done.
- **mopMode** and **mopWaterMode** show the vacuum's saved settings, not a one-time choice made in the Roborock app for a single run.
- Vacuums with a water flow slider (like the Saros) show the app's name in **mopWaterMode** and the slider number (1 to 30) in **mopWaterLevel**.

### After a remap

Remapping your home, or splitting and merging rooms, can give rooms new IDs. The integration updates its own list, but it can't change your rules.

1. **Rescan:** tap **Rescan vacuums and rooms** on the app's main page. If you don't, the app notices changed room IDs within about 6 hours and shows a banner with your vacuum's name.
2. **Compare the IDs:** check the rooms on the vacuum's card against the IDs in your rules.
3. **Update Hubitat:** fix any rule, button, dashboard or app that uses an old ID. The vacuum device's **In Use By** list shows where to look.
4. **Test one room** with **Vacuum Rooms** before your next scheduled clean.

A rule only stores the number. If 16 was Kitchen and is now Bedroom, that rule now cleans the Bedroom. Renaming a room doesn't change its ID, so your rules keep working.

## Buttons

Each vacuum is also a button device, for your own one-tap actions:

1. On the vacuum device, set **Set Number of Buttons** to how many you want and tap **Save Preferences**.
2. In **Button Controller** (or Rule Machine), pick the vacuum and add an action per button, for example button 1 pushed: **Vacuum Rooms** `16, 17`; button 2 pushed: **Vacuum Scene** with your scene's name or ID from **scenesList**.
3. Add the vacuum to a dashboard as a **Button** tile with the button number.

Pushing a button only sends the `pushed` event. Your rules decide what the vacuum does. Not using buttons? Leave it at 1.

## Dock Control

**Dock Control** runs a dock job while the vacuum is docked: **Empty Bin**, **Wash Mop**, **Stop Emptying** or **Stop Washing**. Your dock has to support the job (an auto-empty dock for Empty Bin, a mop-washing dock for Wash Mop). If the vacuum doesn't know the command, the log says so.

## Execute (advanced)

**Execute** sends a Roborock command straight to the vacuum. Type the command, and any parameters as JSON: a list like `[104]` or an object like `{"lock_status":0}` (leave blank if none). It works from Rule Machine custom actions too, for example to set fan power before a room clean.

| Command | Params | What it does |
|---|---|---|
| `find_me` | (blank) | The vacuum announces itself |
| `set_custom_mode` | `[104]` | Fan power: 101 Quiet, 102 Balanced, 103 Turbo, 104 Max, 105 Off (mop only), 106 Custom, 108 Max+, 110 Smart. Not every model has every level |
| `set_mop_mode` | `[301]` | Mop route: 300 Standard, 301 Deep, 302 Custom, 303 Deep+, 304 Fast, 306 Smart |
| `set_water_box_custom_mode` | `[202]` | Water flow on older models: 200 Off, 201 Low, 202 Medium, 203 High. Slider models like the Saros use other values, so read yours first with `get_water_box_custom_mode` |
| `app_start_collect_dust` / `app_stop_collect_dust` | (blank) | Empty the dust bin while docked, or stop (same as Dock Control) |
| `app_start_wash` / `app_stop_wash` | (blank) | Wash the mop while docked, or stop (same as Dock Control) |
| `app_set_dryer_setting` | `{"status":1,"on":{"dry_time":10800}}` | Mop dryer time in seconds (10800 = 3 hours). Read it with `app_get_dryer_setting` |
| `set_child_lock_status` | `{"lock_status":1}` | Lock the vacuum's buttons (0 unlocks) |
| `change_sound_volume` | `[60]` | Voice volume 0 to 100. `test_sound_volume` plays a sample |

**Read-only, no parameters** (the reply shows in the logs at Log level Normal): `get_clean_summary`, `get_custom_mode`, `get_mop_mode`, `get_water_box_custom_mode`, `get_child_lock_status`, `get_sound_volume`, `get_dnd_timer`, `get_multi_maps_list`. `get_status`, `get_consumable` and `get_room_mapping` update the device instead; **Diagnostics** shows them raw.

Nothing is checked before sending. A wrong command or parameter is rejected by the vacuum, and the reason shows in the logs. Read a setting with its `get_` command before changing it. Commands come from python-roborock (the library behind Home Assistant's integration); not every model supports every one.

## Moving from bloodtick's driver

Attributes are the same, apart from `rooms` and `scenes`, which are `roomsList` and `scenesList` here. Commands take the same parameters, but the names changed, so update your rules:

| bloodtick | Roborock Integration |
|---|---|
| appClean | Vacuum Control: Start |
| appDock | Vacuum Control: Dock |
| appPause | Vacuum Control: Pause |
| appRoomResume | Vacuum Control: Resume |
| appRoomClean | vacuumRooms |
| appScene | vacuumScene |
| execute | execute |

Both can run side by side while you move rules over. Hubitat's **Swap Device** doesn't list app devices, so:

1. Add the vacuum here first.
2. Open the old device. Its **In Use By** list (bottom of the device page) shows every rule, dashboard and app using it.
3. Re-point each one to the new device, switching commands as in the table.
4. Remove the old device once its In Use By list is empty.

**From 0.2.3 or earlier of this integration:** vacuumStart, vacuumPause, vacuumResume and vacuumDock are now **Vacuum Control** with a Start, Pause, Resume or Dock choice. Update rules and Maker API calls that used them (on and off still work). Metric hubs now get `cleanArea (sq m)` in place of `cleanArea (sq ft)` (0.2.5).

## Logging

One **Log level** in the app covers every vacuum. **Full** includes every request and turns itself off after 30 minutes.

## Diagnostics

Only needed when you're asking for help, and it doesn't change anything on the vacuum. Tap **Diagnostics** on the vacuum device. It logs one block (always shown, whatever the log level) with your model, model code, firmware, protocol and the raw status the vacuum reports. Copy everything from `DIAGNOSTICS` to `END` and post it in the forum thread along with any warnings or errors. It never includes your local key. If Model code or Firmware says "tap Rescan", tap **Rescan vacuums and rooms** in the app first.

## Troubleshooting

**Need help on the device?** Each vacuum device has a **help** link to the app's Tips & Troubleshooting page.

**healthStatus stays offline.** Check the IP in the app, and that the vacuum is on the same network as the hub. If it's powered and on Wi-Fi but stays offline, open the Roborock app and check it's still signed in (an expired app session can cut off local access). Set Log level to Full, tap **Initialize** on the device, and look for "HELLO" lines.

**Your sign-in and local keys are stored encrypted.** Since 1.1.0 the app keeps your Roborock sign-in and the vacuums' local keys encrypted on the hub, and the vacuum device keeps its key in memory with only a short fingerprint in State Variables. After restoring onto a new hub, the encrypted values can't be read there: sign in again in the app and tap **Rescan**.

**Commands are rejected.** The log shows the command and the vacuum's reply. Post it in the forum thread with your model.

## Roadmap

- **Local routines (testers wanted):** running Roborock routines step by step from Hubitat instead of through Roborock's cloud. If you use multi-step routines and want to help test, post in the forum thread.

## Credits

Protocol details from [python-roborock](https://github.com/Python-roborock/python-roborock) and the [Homebridge Roborock plugin](https://github.com/tasict/homebridge-roborock-vacuum) (L01 support). Sign-in flow and attribute names from bloodtick's Roborock driver.

## Support

[Buy Me a Coffee](https://paypal.me/jdthomas24?locale.x=en_US&country.x=US)
