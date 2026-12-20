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

`HolidayApp.groovy` is only needed when updating from v1.0.7 or earlier, where each holiday was its own app, and HPM no longer installs it. If you're on v1.0.7 or earlier, you already have it; opening the app once moves those holidays inside it.


## Holidays and your own rules

Holiday lights borrow your lights for their hours, then hand them back. If Room Lighting or Rule Machine also runs those lights, a few settings let your automation wait during the holiday and take over when it ends.

**In this app:** turn on **Advanced > Status switch** and turn off **Advanced > Restore lights**. **Holiday Lights Active** is on while holiday lights show and turns off when they stop.

**Sample:** exterior lights on at Sunset-10 and off at Sunrise-30, on a night a holiday runs Sunset to 11:00 PM. Lines marked `<- add` are what you add.

**Room Lighting: Lights - Exterior Night**

```
Means to Activate Lights
    Activate when time is Sunset-10 minutes
    Activate when Holiday Lights Active turns off              <- add

Activate Lights Options > Limit Activation under these Conditions
    [x] Switch is on: Holiday Lights Active                    <- add
    [x] To only between two times: Sunset-10 and Sunrise-30    <- add

Means to Turn Off Lights
    Turn Off when time is Sunrise-30 minutes
    Limit Turning Off: Switch is on: Holiday Lights Active     <- add
```

**Rule Machine: Lights - Exterior Night**

```
Select Trigger Events
    Certain Time: Sunset-10 minutes
    OR Holiday Lights Active turns off                         <- add

Select Actions to Run
    IF (Time between Sunset-10 and Sunrise-30
        AND Holiday Lights Active is off) THEN                 <- add
        On: Landscape Lights, Front Porch Light, Driveway Light
        Wait for Event: Certain Time: Sunrise-30 minutes
        Off: Landscape Lights, Front Porch Light, Driveway Light
    END-IF                                                     <- add
```

**What happens on a holiday night**

- **Sunset-10:** your automation is skipped. Holiday colors show.
- **11:00 PM:** the holiday ends, Holiday Lights Active turns off, and your lights come on.
- **Sunrise-30:** your lights turn off.
- **Other nights:** on at sunset, off at sunrise, as usual.

**Good to know**

- **Why the extra trigger:** an automation doesn't replay a sunset it skipped, so "Holiday Lights Active turns off" is what starts it when the holiday ends. The time check keeps lights from coming on in the morning if a holiday runs until sunrise.
- **Rule Machine: don't use a Required Expression for this.** Rule Machine checks it just before the trigger's change, so the "turns off" trigger would still see the holiday as on and be skipped. Put the check in the IF.
- **Motion rules** only need the wait (the limits in Room Lighting, or the IF check in Rule Machine). The next motion picks things back up.
- **Mixed lights:** if your automation also runs lights the holiday doesn't use, split it in two, or those lights skip their sunset turn-on on holiday nights too.
- **No rules at all:** set your normal dusk-to-dawn lighting in **Everyday lighting**. For lights powered by a smart switch, turn on **These switches power the lights** on the main page.
- **Hub variables:** **Advanced > Hub variables > Holiday lights showing** works the same as the status switch, in a Rule Machine IF.

## Setup

1. **Lights:** pick your RGB lights (and any switches to turn on during holidays) on the main page. Tap **Done** once so the app is saved.
2. **Holiday schedule:** the times holiday lights show (sunrise, sunset or a set time, with offsets), how often colors change, and built-in holiday lists to add.
3. **Add a holiday** (or tap one in the list to change it): one page in five steps. **1. Which holiday:** a built-in holiday (31 of them, dates worked out every year) or your own date. **2. When it shows:** its From and Until times (Sunset to 11:00 PM to start). **3. Colors:** tap **Change colors** to pick them, or type hex codes for other shades, then choose how they change and how long each blend takes. **4. Lights & switches:** all lights or some, and the app's switches, other ones, or none. Lights a holiday doesn't use are left alone. **5. Try it:** Test shows it for 60 seconds. **Use this holiday** at the top turns it off without losing its settings (it moves to a collapsed **Turned off** group), and **Remove this holiday** is at the bottom.
   Switches turn on before colors are sent. If a switch was off, the app waits (5 seconds by default, set on the main page) so lights it powers are ready.
4. **Everyday lighting** and **Advanced** are optional.

The status card at the top of the main page shows what's showing, what's next, or what's still missing. **Setup guide** and **Tips & Troubleshooting** on the main page cover the same steps and more, right in the app.

If two holidays overlap, the shorter one wins (Christmas Day beats the Christmas season). Single-day holidays can also show the evening before (like Christmas Eve), off by default.

## Holiday switch example

Christmas Day, holiday times 8:00 to 10:00 AM, holiday switch = Breakfast Light.

- Breakfast Light on at 8:30 on Christmas Day: holiday lights start.
- Breakfast Light off: holiday lights stop (and restore, if that's on).
- 10:00 AM: holiday lights turn off on schedule, even if the switch is still on. The app only watches the switch and never changes it, since it may be a light you use for something else.
- Any other day: the switch does nothing here.

The holiday switch is one you or your rules turn on, to allow holiday lights to show. **Holiday Lights Active** (Advanced > Status switch) is turned on and off by the app, to tell your rules a holiday is showing.

## Coming from Mike's Holiday Lighting

This is a separate app (namespace `jdthomas24`), so it installs next to the original without a conflict. Settings don't carry over.
