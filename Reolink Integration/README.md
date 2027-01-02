# Reolink Integration for Hubitat

Local control of Reolink cameras, doorbells, NVRs and Home Hubs from a Hubitat Elevation hub. No cloud and no Reolink account, just the device's local IP and login.

**[Try the interactive demo](https://jdthomas24.github.io/Hubitat-Apps-Drivers/Reolink%20Integration/reolinkdemo.html)**: click through adding a Home Hub, live detections, device controls and recording presets. No hub needed.

**Install:** Hubitat Package Manager, search "Reolink Integration".
**Discussion and support:** [Hubitat Community thread](https://community.hubitat.com/t/165352)

This integration is also becoming Hubitat's built-in Reolink integration. This repo stays the source of truth, and HPM installs remain available.

## Features

- **Real-time detections.** Motion, person, vehicle, pet, package and doorbell press arrive within a second over a live event connection. If that connection drops, the app falls back to polling and switches back on its own.
- **Perimeter protection.** A motion sensor for each line and zone (line crossing, zone intrusion, zone loitering) drawn under Perimeter Protection in the Reolink app, with `person`, `vehicle` and `pet`. Turn on **Devices for lines and zones** on the camera's device page.
- **Last motion.** `lastMotionTime` and `lastMotionType` for rules and dashboards.
- **Online or offline.** `healthStatus` on every camera and doorbell, for rules and dashboards. A sleeping battery device still counts as online.
- **Doorbell press** as a standard button (pushed 1), so Rule Machine treats it like any doorbell.
- **Snapshots and live video.** Cached snapshots for dashboard tiles, plus RTSP live streaming through Hubitat's video stream service on supported hubs.
- **Camera controls.** PTZ moves, presets and calibration; spotlight on/off, auto on/off, mode (night smart, on at night, schedule), brightness and motion brightness; night vision; siren; PIR on/off for battery devices.
- **Battery devices.** Battery level, charging status (charging / plugged in / not charging) and a one-line Battery Wired summary. Wired devices never show battery values.
- **Manual recording.** Start a recording now from a rule (for example on motion), for a set number of seconds.
- **NVR recording control.** A master record switch, plus named per-channel schedule presets that Hubitat modes or rules can load (for example "Away" and "Home").
- **Capability detection.** A `supportedFeatures` attribute per device, read from the camera, shows what that model can actually do.
- **Logging levels.** Errors Only (default), Normal or Full. Full turns itself off after 60 minutes.

## Device commands

Commands are grouped into dropdowns so each device page stays short.

| Command | Options |
|---|---|
| Check | battery, abilities, ptz calibration, recording schedule |
| Set Interval | poll or snapshot, plus seconds |
| Ptz | Left, Right, Up, Down, ZoomInc, ZoomDec, Stop, Calibrate |
| Ptz Preset | go to or save here, plus preset ID |
| Set Spotlight | on, off, auto on, auto off, night smart, on at night, schedule, brightness only, motion brightness only; plus optional brightness (1 to 100%) and schedule from/to (HH:mm) |
| Set Night Vision | auto, on, off |
| Set Siren | on, off |
| Set Pir | on, off |
| Manual Record | on or off, plus optional seconds (1 to 600) |
| Take Snapshot | |

Doorbells have Check, Set Interval, Set Pir, Manual Record and Take Snapshot. Hubitat shows every command on every device, so check `supportedFeatures` to see what a given model supports. Rules written before 1.6.8 with the older command names (Pir Off, Ptz Go To Preset, Spotlight On and so on) keep working.

The Device Bridge has Recording (the master record switch, same as On/Off), Push and Load Preset for recording presets, and Event Connection (restart, start, stop).

## How it works

- **Sources.** A source is anything with its own IP and login: a standalone camera, an NVR or a Home Hub. A Hub or NVR has one channel per paired camera; a standalone camera has one channel.
- **Reolink Device Bridge.** Each source gets a bridge device that holds its live event connection and is the parent of its camera and doorbell devices, so they group together in the Devices list. Standalone cameras' bridges group under a single "Reolink Standalone Devices" device.
- **The app** (ParentApp.groovy) handles login, discovery, polling and every camera command. The camera and doorbell drivers are thin and pass everything to the app.
- **Hub health.** One central scheduler times all polling and skips any source with a healthy event connection. While a source falls back to polling, each device polls at most every 30 seconds and refreshes its snapshot at most every 5 minutes; a source with event mode turned off uses its own intervals. Event connections start one at a time, and if the hub limits the app for load, it pauses polling for a few minutes instead of retrying into it. Battery devices poll slowly by default, since polling harder doesn't get fresher data and only costs battery.

## Installation

**Hubitat Package Manager (recommended):** Install, search "Reolink Integration". HPM installs the app and all five drivers.

**Manual:** add these in order, then add the app under Apps, Add User App:
1. Drivers Code: ReolinkDeviceBridge.groovy, StandaloneDevices.groovy, CameraDriver.groovy, DoorbellDriver.groovy, ZoneDriver.groovy
2. Apps Code: ParentApp.groovy

## Setup

1. **On the camera, Hub or NVR first:** enable HTTP, HTTPS and ONVIF under Network > Advanced (or Server) settings. They are often off by default, and this is the most common reason a source won't connect. On a Home Hub, these toggles are only in the Reolink desktop Client. Once a camera is paired to a Hub, manage these settings on the Hub.
2. Open the app and add a source with its IP address or hostname, port (default 443), username and password.
3. Discovery lists the channels. Turn on the ones you want and apply.
4. The live event connection uses port 9000. If a firewall blocks it, the source still works by polling.

To change a source's address or login later, use **Edit connection settings** on its page. There's no need to remove and re-add it.

The in-app **Tips & Troubleshooting** page covers device quirks, polling, battery behavior, PTZ, spotlight and recording presets, and is kept current with each release.

## Compatibility

| Device | Status |
|---|---|
| Home Hub Pro | ✅ Working, with multiple paired cameras on one event connection |
| Reolink NVRs (e.g. RLN16-410) | ✅ Working, confirmed by community users, including recording control |
| E1 Pro, E1 Zoom, Trackmix | ✅ Working, PTZ confirmed |
| RLC-1240A, Duo 3V PoE | ✅ Working |
| RLC-410W | ✅ Working (older model, motion only, no AI detection) |
| E1 Outdoor | ✅ Working. Some ~2021 firmware units give false "asleep" reports (see Tips) |
| Video Doorbell WiFi (wired) | ✅ Working, package detection confirmed |
| Argus 4 Pro and other battery cameras/doorbells | ✅ Working behind a Home Hub or NVR. ❌ Not standalone (see below) |
| Base E1, Lumus | ❓ Untested. Check the camera's own network settings for HTTP/HTTPS |

Other PoE and WiFi cameras outside the battery line are expected to work standalone.

## Known limitations

- **Battery-class devices need a Home Hub or NVR.** Confirmed on real hardware: a standalone Argus 4 Pro refuses both the HTTP API and the event port, even on a DC adapter. Add the Hub or NVR as the source and the device shows up as one of its channels.
- **Many standalone cameras.** Each standalone camera keeps its own connection to the hub. Past roughly 10, a Home Hub or NVR is the better setup: one connection and one login for every channel.
- **Recording control is NVR/Hub only**, and the master record switch applies to every channel at once (a Reolink API limitation). Use presets to control individual channels.
- **Spotlight auto in Hubitat** updates right away when changed from Hubitat. A change made in the Reolink app shows after a Refresh (read at most every 10 minutes) or Check > abilities.
- **Spotlight mode, schedule, brightness and motion brightness** use the normal API only, so battery cameras that refuse light changes over it (behind a Home Hub Mini) can't change them from Hubitat.

## Online or offline

**healthStatus** on each camera and doorbell is `online` or `offline`. A battery device that's asleep still counts as online.

- **Behind a Home Hub or NVR:** the app asks the hub which cameras are online, one request every 5 minutes for all of them. A camera shows offline after two checks a minute apart, usually within about 7 minutes. While one is offline the app checks every minute, so it shows online soon after it's back. If the Hub or NVR itself is down, all its cameras show offline.
- **Standalone:** follows the camera's own connection, usually within about 5 minutes, with no extra requests.
- **In a rule:** use a Custom Attribute trigger, `healthStatus` = `offline`. A camera restarting can show offline for a moment, so for alerts, have the rule wait until it has stayed offline for a few minutes.

The app's main page and the source's channel list also show which cameras are offline.

## Dashboard snapshots

1. On the camera's device page, run **Take Snapshot** once. This creates the **snapshotUrl** attribute.
2. On the dashboard, add a tile with the **Image** template and paste that URL.
3. Set the tile's refresh to the device's **Snapshot interval** or longer (default 30 seconds).

When a tile loads the image and the saved one is older than the Snapshot interval, the app gets a fresh one from the camera first, so cameras are only asked while something is showing the image. A battery device that's asleep keeps its last image instead of being woken, and while a source has fallen back to polling its images refresh at most every 5 minutes.

## Login problems

- **Wrong password:** after the device rejects the password, the app stops logging in to that source until you save the password again (or tries once every 30 minutes), so it doesn't use up the device's login attempts.
- **Locked login:** Reolink devices lock their login for a few minutes after several failed attempts. The app waits it out and shows when it will try again. If Hubitat made only one or two of the failed attempts, something else is logging in with an old password: an NVR the device was added to, the Reolink app or desktop client, or another integration. Adding a device to an NVR can change its password to the NVR's own.
- The login result shows under each source's password field and as the **login** attribute on its Device Bridge.

## Security

The source password is stored only in the app on your hub. It is never written to logs, and the Device Bridge page shows only "Password: Saved, N characters" plus the last login result. Like most Hubitat apps, credentials live in the app's own settings, which are included in hub backups.

## Contributing and testing

Testing on more hardware helps, especially:
- A true external or accessory floodlight
- Newer battery doorbell firmware, including whether any battery model now exposes a local API

The `Tests - Groovy RAW` folder has standalone tools for dumping a device's raw API data. Reports and logs are welcome in the community thread.
