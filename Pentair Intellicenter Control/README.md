# Pentair IntelliCenter for Hubitat

> **Status: v1.9.3.** Local control of a Pentair IntelliCenter pool controller. No cloud, no account: Hubitat talks straight to the controller on your network.

## What you get

| Device | What it does |
|---|---|
| **Pool / Spa** (Body) | On/off (runs the pump), water temperature, set point, heat source, Heat Lock, dashboard tile |
| **Pool / Spa with heat** | Optional switch that starts the pool or spa with heat, when it has a heater |
| **Pool Switch / Spa Switch** | Optional plain on/off switches for Google Home |
| **Pump** | RPM, GPM and watts (when the pump reports them), running body's water temperature, speed control, dashboard tile |
| **Circuits, features and groups** | A switch for each (lights, waterfalls, cleaner, blower, light shows, circuit groups) |
| **Sensors** | Air and solar temperature |
| **Chlorinator** | IntelliChlor salt level, pool and spa output %, superchlorinate (read-only, when the controller reports one) |

You choose which of these Hubitat creates on the app's **Equipment** page.

## Requirements

- IntelliCenter firmware 1.064 or later, including 3.x
- The controller and the hub on the same network
- Hubitat 2.3.0 or later

**Firmware note:** the 2.x firmware line was withdrawn by Pentair and isn't supported. If your panel is on 2.x, update it to the current 3.x release first. Heat control was reworked in 1.8.0 for 3.x panels and confirmed on 3.014 with a gas heater.

## Install

**Hubitat Package Manager (recommended):** Install → From a URL, and paste:
`https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Pentair%20Intellicenter%20Control/packagemanifest.json`

**By hand:** add the four drivers in **Drivers Code** (Bridge, Body, Pump, Chlorinator) and the app in **Apps Code**, from this folder.

## Set up

1. Open **Integrations** in the left menu and add **Pentair IntelliCenter**.
2. Enter the controller's IP address. Leave the port at **6680** (some IntelliCenter 2 systems use **6681**).
3. Tap **Done**. The Bridge connects and adds your equipment in about 20 seconds.
4. Open the app again and tap **Equipment** to turn off anything you don't want in Hubitat.

## With or without heat

> ⚠️ **Turning the pool or spa on can start the heater.** If a heat source is selected for it on the controller, a plain **On** heats it to its set point. Heat Lock doesn't prevent this. To choose each time, turn on the **with heat** switch below.

When a heater is assigned to the pool or spa, the app's **Equipment** page lists one extra switch for it, such as **Spa with heat**. It's off by default. Once you turn it on:

| Device | What On does |
|---|---|
| **Spa** | Turns the heat source off and runs the spa with no heat |
| **Spa with heat** | Runs the spa and heats to the set point, with the selected heater or the last one used |

- Don't see **Spa with heat**? Pick the heater for the spa once in the Pentair app. Some controllers list the heater under the wrong body, so the integration also goes by what's been selected.
- Turning either one off stops the spa. If it's already running with heat, turning on **Spa** again leaves the heat on.
- After a start with no heat, the heat source stays off on the controller until you pick one again, or use **Spa with heat** or **Heat And Start**.
- The Pentair app, the panel, schedules, and any circuit, feature or group that starts the pool or spa use whatever heat source is already selected.

The Equipment page and the dashboard tile show what's happening: **Running with heat** (red), **Running, no heat** (green) or **Off** (gray). With no heater assigned, it just says **Running**.

**Google Home:** Hubitat's built-in Google Home app doesn't accept the Pool and Spa devices. Turn on **Pool Switch** or **Spa Switch**, in the **For Google Home** section at the bottom of the Equipment page, and share that instead. They do the same thing as Pool and Spa.

The app's **Tips & Troubleshooting** page (under Help & Support) covers setup, supported firmware, heat control, rules and common problems.

**Finding the IP:** your router's device list (look for IntelliCenter or Pentair), or the Pentair app under Settings → Status → Network. A DHCP reservation keeps it from changing.

## Pool and spa commands

| Command | What it does |
|---|---|
| On / Off | Starts or stops the body (and its pump). On also heats if a heat source is selected. To choose, see [With or without heat](#with-or-without-heat) |
| Set Heating Setpoint | Changes the set point |
| Heat And Start | Sets the set point and heat source in one step (the last heater used, else the first one your panel lists) and turns the body on |
| Stop Heat | Turns heat off and leaves the pump running |
| Set Heat Source | Off, or any name in the device's **heatSources** list. Off stops heating and leaves the pump running |
| Set Heat Lock | **locked** blocks every heat change from Hubitat (set point, source, Heat And Start). Stop Heat still works |
| Refresh | Re-reads the body from the controller |

**heatSources** lists the heat choices your panel offers for that body, using your heater names (for example `Off, Solar Only, Solar Preferred, Gas Heater`). UltraTemp ETi hybrids also get Gas Only, Heat Pump Only, Hybrid and Dual. The 1.7.x names Heater, Heat Pump and Heat Pump Preferred still work in Set Heat Source.

**heaterMode** shows what the body is doing: **Heating**, **Idle** (heat is on but the heater isn't firing right now) or **Off**. **heatSource** shows the source that's selected.

Rules made with the 1.6.x command names (🔥 Heat and Start Pump, ⚙ Set Heat Source, and so on) keep working.

**Dashboard tile:** add the Pool, Spa or Pump device as an Attribute tile and pick the **tile** attribute.

## Pump

**Set Speed** changes the RPM of the running program (limits are in the pump's preferences). The pump runs with its body, so turn it on and off from the Pool or Spa device.

## Logging

One **Log level** in the app covers the app, the Bridge and every pool device, and all of it shows under the app in **Logs**, labeled by device:

- **Errors Only** (default): problems only, like the controller offline for 5 minutes (warning) or 30 minutes (error).
- **Normal**: plus connections, commands, equipment turning on and off, and devices added or removed.
- **Full**: everything, including every message to and from the controller. Turns itself off after 30 minutes.

## Troubleshooting

**No devices after setup.** Check the IP, and that the Bridge device shows **connectionStatus: Connected**. Set Log level to Full, tap **Initialize** on the Bridge, and check the logs.

**Bridge shows "Waiting for hub startup".** Normal right after a hub reboot. The Bridge waits 3 minutes so the hub can finish starting up, then connects on its own. Tap **Refresh** on the Bridge if you need it sooner.

**Controller offline.** The Bridge retries every 2 minutes and reconnects on its own if the controller goes quiet. Check the controller has power and network, and that nothing blocks port 6680.

**Short drops.** A controller on Wi-Fi or a wireless bridge can stop answering for a few seconds now and then. A drop that reconnects within 5 minutes logs at **Normal** level with a count for the day ("reconnected after a short drop, 4th today"). At **Errors Only** you only see a warning after 5 minutes offline and an error after 30.

**A device I deleted came back, or one is missing.** Use the app's **Equipment** page. Deleting a device from the Devices page turns it off there; turn it back on to recreate it.

**Heat commands do nothing.** Check Heat Lock is unlocked and the heater is assigned to that body in the Pentair app (Settings → Advanced Settings → Heaters). On 3.002 and later the heater type in the panel also has to match how it's wired, or it won't fire even from the Pentair app. If the controller turns a command down, the log shows exactly what was sent, so post those lines in the community thread.

**No chlorinator device.** The controller has to report the salt cell. If the Pentair app shows salt but Hubitat doesn't, set Log level to Full, tap Initialize on the Bridge, and post the lines with `CHEM` in the community thread.

## Removing

Remove the app from **Integrations**. That removes the Bridge and every pool device with it.

## Support

[Hubitat Community thread](https://community.hubitat.com/t/release-pentair-intellicenter-controller-beta/162876/31) · [Buy Me a Coffee](https://paypal.me/jdthomas24?locale.x=en_US&country.x=US)
