**Release: Apple TV Integration v1.2.7**
The tips are easier to read.

**Problem:**
- Tips & Troubleshooting had long paragraphs and tables, so the part you needed was easy to miss, especially when an Apple TV wouldn't show up or pair.

**The Fix:**
- Setup is now numbered steps, one action each, tagged **HUBITAT** or **APPLE TV** so you know where to do it.
- Replaces 1.2.6, which some hubs wouldn't install.
- **Pairing problems** and **Apple TV not found** start with what to try first.
- **Scenes and rules** now covers opening an app and controlling playback.
- All 13 topics have short explanations, and most have a colored box with the main thing to know. The finer points are under **More detail**.

**Action needed:**
Update through HPM. No Done needed. Only the tips changed.

---

**Release: Apple TV Integration v1.2.5**
transportStatus now shows paused in every app that reports it, and backing out of an app goes straight to stopped.

**Problem:**
- In the TV app and Plex, pausing never changed transportStatus. It stayed playing, because those apps keep both Play and Pause available while paused, and transportStatus only looked at which controls were available.
- Backing out of an app could briefly show paused before stopped.

**The Fix:**
- transportStatus now follows the playback state the app itself reports (playing, paused or stopped). This works in the TV app, Plex and YouTube.
- Leaving an app or the Apple TV going to sleep sets stopped right away, and it stays stopped until something actually starts playing.
- Apps that don't report a playback state, like Netflix, work the same as before.

**Action needed:**
Update through HPM. No Done needed.

Thanks to [@MichaelB](https://community.hubitat.com/u/michaelb) for the detailed logs across the TV app, YouTube and Plex that made this possible.
