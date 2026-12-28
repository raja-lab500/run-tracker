# Run Tracker

An Android app for tracking runs with GPS, with a dark map, run history, timers and alarms. Written in Kotlin with Jetpack Compose (Material 3).

Important: the app has been built and unit tested, but it has **not been run on a real phone or emulator**. GPS, alarms, notifications and tile downloads are untested on a device. See "Not yet verified" below.

## Features in the code

- **Run tracking**: a foreground service records the route with GPS while the screen is off. It uses the fused location service when Google Play services is present, otherwise the phone's GPS.
- **Smoothing and guards**: ignores poor-accuracy fixes and sudden GPS jumps, auto-pauses when you stop moving (can be turned off), and handles elevation gain.
- **Run screen**: live distance, time, pace and a map. Pause, resume and stop. Announces each kilometre split (optional voice coaching). Recovers an unfinished run if the app was closed.
- **GPS on the Run screen**: location starts when you open the Run screen, before any run. A pulsing green pin shows your exact spot with an accuracy circle, and the map centres on the first fix at zoom 17. Follow keeps the pin in view; dragging the map turns Follow off. The GPS chip reads "Searching for GPS…", "GPS ready ±8 m", "GPS weak ±45 m", "Location off — turn on location" (with a button to the location settings) or "Permission needed" (with a grant button). Start is always available. The timer starts on Start, and distance only counts fixes with an accuracy of about 25 m or better. Until the first fix the stats card shows "Acquiring GPS…".
- **Short runs**: a run under 10 m, or under 20 s with no GPS points, asks "Discard or save?" instead of saving silently.
- **Map**: Esri dark grey basemap (the OpenStreetMap standard style when dark map is off; OpenStreetMap tiles drawn dark when the Esri tiles cannot be reached), with the route drawn as a glowing green line, start and current markers, and the attribution "Tiles © Esri — HERE, Garmin, FAO, NOAA, USGS; © OpenStreetMap contributors" shown on the map. Offline download of an area, with the tile count shown first and a cap of 1,200 tiles per area.
- **History and run detail**: list of past runs, a detail screen with a pace chart and splits, and GPX export of a run.
- **Stats**: totals, records (best pace, longest run) and a weekly goal with a streak count.
- **Stopwatch**: start, stop, and laps.
- **Countdown timer**: set a time and get a notification when it ends.
- **Interval timer**: work and rest rounds (default 30 s work, 30 s rest, 8 rounds).
- **Alarms**: repeating or one-time alarms with a label, snooze and dismiss. Alarms are set again after a phone restart.
- **Home screen**: greeting, weekly progress ring, totals, last run, and a "Start run" button. A weather card shows the current temperature and conditions near your last known location, if available.
- **Settings**: units (metric or imperial), accent colour, weight (used for calorie estimates), auto-pause, voice coaching, and a backup export and import of your data.
- **Weather**: uses Open-Meteo. If there is no location permission, no location fix, or no network, the card is simply not shown.

## Install (sideload the debug APK)

1. Copy `run-tracker-debug.apk` to the phone and open it. Allow "install unknown apps" for the app you opened it from when Android asks.
2. Open Run Tracker and grant location access. Choose **"While using the app"**. Background tracking is handled by the foreground service.
3. Allow notifications when asked (Android 13 and later). Run and alarm notifications need this.
4. For alarms to ring at the exact minute, allow **exact alarms** in the system settings when the app asks. Without it, alarms can be a few minutes late.

## Build

Requirements: JDK 17, Android SDK with platform 34, and internet access for the first Gradle download.

```
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Unit tests:

```
./gradlew testDebugUnitTest
```

## Privacy

- Your runs, routes, alarms, settings and goals are stored on the phone only, in the app's local database. Nothing is uploaded to any server by the app.
- The network is used only for two things: map tiles from Esri and OpenStreetMap tile servers (when the map is shown, or when you save an area for offline use; the app sends its own user agent, "RunTrackerApp/1.2.3 (Android; contact: arpit.runtracker@example.com)"), and the weather request to Open-Meteo. The weather request sends your approximate coordinates (rounded to about 10 m) to Open-Meteo.
- Backups are files you export yourself. The app does not send them anywhere.

## Tests

51 unit tests cover the pure logic: distance, pace, calories, splits, streaks and goals, GPX output, alarm scheduling and snooze, timers, the interval plan, the tracking engine (accuracy, GPS jumps, pause, auto-pause, elevation), the GPS status labels and the short-run rule, and the weather parser. All 51 pass with `./gradlew testDebugUnitTest`.

## Build status

- `./gradlew assembleDebug`: builds (debug APK, version 1.1.0, version code 2, about 17.7 MB).
- `./gradlew testDebugUnitTest`: 51 of 51 pass.
- Lint was not run. Release builds were not made.
- Build warnings are for deprecated icons and a few unused variables. None of them stop the build.

## Limitations

- Not tested on a real device or emulator. GPS accuracy, background tracking, alarm timing, full-screen alarm screens, boot restart, notifications and offline map downloads all need a manual check.
- Alarms rely on exact-alarm permission. Some phone makers also restrict apps in the background, which can delay alarms or runs.
- Weather depends on having a recent last known location and network access. It may be missing or a little out of date.
- Map tiles come from Esri's basemap servers and OpenStreetMap tile servers. The attribution "Tiles © Esri — HERE, Garmin, FAO, NOAA, USGS; © OpenStreetMap contributors" is shown on the map. Esri and OpenStreetMap usage rules apply, and offline saves are capped at 1,200 tiles per area. Version 1.2.3 clears the older tile cache and saved offline areas once, because they held watermarked tiles.
- The live tile servers were not reached during this build, so the map and the GPS pin have not been seen on a device.
- Debug build only. Not signed for the Play Store.
- Voice coaching uses the phone's text-to-speech and depends on the voice installed on the phone.

## Download

Debug APK (v1.5.0, version code 10), for sideloading. Not tested on a real device yet:

https://drive.google.com/file/d/1nCqABVbWulEOz5vRFwOEcFf1-utzoeeM/view?usp=drivesdk
