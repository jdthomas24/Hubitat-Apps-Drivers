# Holiday Lighting Plus

Themed light shows on RGB lights for holidays, plus optional everyday lighting the rest of the year.

Based on [Holiday Lighting](https://github.com/MikeBishop/hubitat-holiday) by Mike Bishop, used under the MIT License (see `LICENSE`). This version adds:

- **Holidays inside one app.** Your holidays are listed on the main page in date order, each with its own page. Adding a whole list keeps your Apps page clean.
- **Self-contained.** Color tools and the color picker are built in. Nothing else to install.
- **One light list.** Pick all your RGB lights at once.
- **Restore lights afterward.** Each light's on/off, level and color are saved before the app changes it and put back when it's done. Off by default.
- **Holiday switch.** Holiday lights only show while the switch is on **and** it's inside the holiday schedule. Pick any switch, or let the app create one for Rule Machine. Off by default.


## Install

**HPM:** Install, then "From a URL", and paste:

```
https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Holiday%20Lighting%20Plus/packageManifest.json
```

**Manual:** add the app under Apps Code (Import with this URL), then Apps, Add User App, **Holiday Lighting Plus**.

```
https://raw.githubusercontent.com/jdthomas24/Hubitat-Apps-Drivers/main/Holiday%20Lighting%20Plus/ParentApp.groovy
```

`HolidayApp.groovy` is only needed when updating from v1.0.7 or earlier, where each holiday was its own app. Opening the app once moves those holidays inside it.


## Working with your own rules

- **Easiest:** set your normal dusk-to-dawn lighting in **Everyday lighting**. A holiday takes priority during its hours, then the same lights go back to everyday lighting.
- **Your own rules:** turn on **Advanced > Status switch**. **Holiday Lights Active** is on while holiday lights show. In your rule, use it as a Required Expression (is off), and add "Holiday Lights Active turns off" as a trigger with an "IF between sunset and sunrise" check, so the rule takes over when the holiday ends. Turn off **Restore lights**.
- **Hub variables:** **Advanced > Hub variables > Holiday lights showing** works the same way.
- **Smart-switch powered lights:** turn on **These switches power the lights** on the main page so everyday lighting keeps them on.
## Setup

1. **Lights:** pick your RGB lights (and any switches to turn on during holidays) on the main page. Tap **Done** once so the app is saved.
2. **Holiday schedule:** the times holiday lights show (sunrise, sunset or a set time, with offsets), how often colors change, and built-in holiday lists to add.
3. **Add a holiday** (or tap one in the list to change it): one page in five steps. **1. Which holiday:** a built-in holiday (31 of them, dates worked out every year) or your own date. **2. When it shows:** its From and Until times (Sunset to 11:00 PM to start). **3. Colors:** tap **Change colors** to pick them, or type hex codes for other shades, then choose how they change and how long each blend takes. **4. Lights & switches:** all lights or some, and the app's switches, other ones, or none. Lights a holiday doesn't use are left alone. **5. Try it:** Test shows it for 60 seconds. **Use this holiday** at the top turns it off without losing its settings (it moves to a collapsed **Turned off** group), and **Remove this holiday** is at the bottom.
   Switches turn on before colors are sent. If a switch was off, the app waits (5 seconds by default, set on the main page) so lights it powers are ready.
4. **Everyday lighting** and **Advanced** are optional.

The status card at the top of the main page shows what's showing, what's next, or what's still missing. **Tips & Troubleshooting** in the app covers the details.

If two holidays overlap, the shorter one wins (Christmas Day beats the Christmas season). Single-day holidays can also show the evening before (like Christmas Eve), off by default.

## Holiday switch example

Christmas Day, holiday times 8:00 to 10:00 AM, holiday switch = Breakfast Light.

- Breakfast Light on at 8:30 on Christmas Day: holiday lights start.
- Breakfast Light off: holiday lights stop (and restore, if that's on).
- 10:00 AM: holiday lights stop even if the switch is still on. The app never turns the switch off itself.
- Any other day: the switch does nothing here.

## Coming from Mike's Holiday Lighting

This is a separate app (namespace `jdthomas24`), so it installs next to the original without a conflict. Settings don't carry over.
