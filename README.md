# Run Tracker

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26-blue)
![targetSdk](https://img.shields.io/badge/targetSdk-34-blue)
![Version](https://img.shields.io/badge/version-1.5.0-orange)
![License](https://img.shields.io/badge/license-MIT-green)

**An offline-first GPS run tracker for Android, with a dark live map, timer, stopwatch and alarms.**

Run Tracker records your runs with GPS, shows them on a dark live map, and keeps your history, records and weekly goal on your phone. It also includes a stopwatch, countdown and interval timers, and alarms. It is written in Kotlin with Jetpack Compose and Material 3.

> **Status:** version 1.5.0. The project builds and its 136 unit tests pass. The app has not yet been verified on many devices, so GPS, background tracking, alarm timing and offline map downloads still need hands-on testing. See [Known limitations](#known-limitations).

## Table of contents

- [Download](#download)
- [Features](#features)
- [Tech stack](#tech-stack)
- [Architecture and project structure](#architecture-and-project-structure)
- [Permissions](#permissions)
- [Maps and tiles](#maps-and-tiles)
- [Privacy](#privacy)
- [Build and run](#build-and-run)
- [Running the tests](#running-the-tests)
- [Continuous integration](#continuous-integration)
- [Known limitations](#known-limitations)
- [Roadmap](#roadmap)
- [Changelog](#changelog)
- [Contributing](#contributing)
- [License](#license)
- [Acknowledgements](#acknowledgements)

## Download

Download the latest debug APK: [apk/run-tracker-v1.5.0-debug.apk](https://github.com/raja-lab500/run-tracker/raw/main/apk/run-tracker-v1.5.0-debug.apk). It is a debug build, so to sideload it, allow installs from unknown sources on your phone when Android asks.

Debug APKs for sideloading:

- Version 1.5.1 (latest build): https://drive.google.com/file/d/1Lnv8Y3saWmxPv8kUKjqrWAwbLN4U0A8b/view?usp=drivesdk
- Version 1.5.0 (version code 10, matches the source in this repository): https://drive.google.com/file/d/1nCqABVbWulEOz5vRFwOEcFf1-utzoeeM/view?usp=drivesdk

To install, open the file on your Android phone and allow installs from the app you opened it with when Android asks. This is a debug build that is not signed for the Play Store.

The GitHub Actions workflow in this repository also builds the same debug APK on every push to `main` and uploads it as a build artifact (see [Continuous integration](#continuous-integration)).

## Features

### Run tracking

- A foreground service records your route while the screen is off, and shows a live run notification with Pause, Resume and Finish actions.
- GPS comes from the Google Play services fused location provider.
- Poor fixes are ignored: a fix with an accuracy worse than 25 m is not used, and a jump that implies a speed above 9 m/s is rejected.
- Auto-pause stops the clock after about 10 seconds of standing still and resumes when you move. It can be turned off in Settings.
- The Run screen shows live distance, elapsed time, average pace, current pace, speed, elevation gain and an energy (calorie) estimate based on your weight.
- A GPS chip shows the signal state: "Searching for GPS…", "GPS ready ±N m" (with the current accuracy), or "GPS weak". The chip reports no fix once the last position is more than 15 seconds old.
- The map shows your position with an accuracy circle, and a Follow option keeps you centred.
- Each kilometre split can be announced out loud (voice coaching, optional).
- An unfinished run can be recovered from the Run screen.
- A very short run (under 10 m, or under 20 seconds with no GPS points) asks "Discard or save?" instead of being saved silently.

### Map

- A built-in, pure Compose tile map. It needs no native map SDK and no API key.
- Four map looks: **Dark** (default), **Street**, **Satellite** and **Terrain**. The choice is in Settings.
- The route is drawn as a glowing line, with start and current position markers.
- Zoom in and zoom out buttons on the Run map.
- Save an area of the map for offline use. Each saved area is capped at 1,200 tiles and saves go up to zoom 15, with up to 8 saved areas kept at once.

### Route planning

- On the Run screen, search for a destination, set a start point, add stops, and pick a point on the map.
- Plan a walking or running route, with an optional pace setting.
- Plan a loop of a length you choose.
- Save routes to reuse them, and share a route.

### History and run detail

- A list of past runs, including unfinished ones.
- A run detail screen with distance, duration, average pace, top speed, climb, energy, splits and a pace-per-kilometre chart.
- Share a run summary, export a run as a GPX file, or delete a run.
- A Stats tab shows kilometres per day for the week, kilometres for the last four weeks, and personal records (for example, the fastest pace).

### Home

- A greeting, a weekly progress ring against your weekly goal, your totals, your last run, and a "Start run" button.
- A daily run streak, which still counts from yesterday if you have not run yet today.
- A weather card with the current temperature and conditions, near your last known location. It is hidden when there is no permission, no location fix or no network.

### Timers and stopwatch

- **Stopwatch**: start, stop and record laps.
- **Countdown**: set a time and get a notification and alert when it ends.
- **Intervals**: set work time, rest time and the number of rounds, and follow the phases with a total time.

### Alarms

- Alarms can repeat on chosen days or ring once, with a label.
- Choose a snooze length, then snooze or dismiss the alarm.
- The ring screen appears over the lock screen.
- Alarms are set again after the phone restarts.

### Settings and backup

- Your name, body weight and height (used for the energy estimate).
- Metric or imperial units.
- Weekly distance goal.
- Auto-pause, voice coaching and keep-screen-on for runs.
- Accent colour (four choices).
- Map look.
- Backup: save your data to a JSON file, and restore it from a file. Restoring replaces the current data after you confirm.

## Tech stack

| Area | What is used |
| --- | --- |
| Language | Kotlin 1.9.24, Kotlin serialization 1.6.3 |
| UI | Jetpack Compose (BOM 2024.06.00), Material 3, Navigation Compose 2.7.7, lifecycle 2.8.2 |
| Data | Room 2.6.1 with KSP, SharedPreferences for settings |
| Location | Google Play services location 21.3.0 (fused provider) |
| Networking | OkHttp 4.12.0 for map tiles, routing, search and weather |
| Concurrency | Kotlin coroutines 1.8.1 |
| Build | Android Gradle Plugin 8.5.2, Gradle 8.7 wrapper, compileSdk 34 |
| Tests | JUnit 4.13.2 |

## Architecture and project structure

The app has a pure-Kotlin logic layer in `core/` that does not depend on Android UI, a data layer built on Room, a foreground service for tracking, and a Compose UI.

```
app/src/main/java/com/example/runtracker/
├── RunTrackerApp.kt        Application class (crash reporter and map diagnostics setup)
├── core/                   Pure logic: tracking engine, distance and pace maths, splits,
│                           stats, GPX, interval plan, alarm maths, tile maths and sources,
│                           route planning and geometry, weather parsing, GPS status, units
├── data/                   Room database (entities, DAOs, migrations), repository,
│                           settings store, JSON backup, saved routes, weather client
├── tracking/               Foreground RunService, GPS location feed and hub, shared run
│                           state, run notifications
├── alarm/                  Alarm scheduling, alarm receiver, ring screen, boot receiver
├── timer/                  Countdown timer scheduling and receiver
├── net/                    Route planner (search, routing and route state)
└── ui/
    ├── MainActivity.kt, AppRoot.kt   Entry point and navigation
    ├── ViewModels.kt, ToolsVm.kt     View models
    ├── Perms.kt, Format.kt           Permission helpers and formatting
    ├── VoiceCoach.kt                 Text-to-speech for splits
    ├── CrashReportScreen.kt          Shows and shares a saved crash report
    ├── components/                   Shared UI components
    ├── map/                          Tile map, tile store (memory and disk cache), map style chooser
    ├── screens/                      Home, Run, History, Run detail, Tools, Alarms, Settings,
    │                                 route sheet, directions card
    └── theme/                        Colours and Material 3 theme
```

Unit tests live in `app/src/test/java/com/example/runtracker/`.

## Permissions

These are the permissions declared in `app/src/main/AndroidManifest.xml`, and why each one is there.

| Permission | Why it is needed |
| --- | --- |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Read your GPS position to record a run and show your position on the Run screen. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` | Keep run tracking going in a foreground service with the location type while the screen is off. |
| `POST_NOTIFICATIONS` | Show the live run notification, and alarm and timer alerts (Android 13 and later). |
| `INTERNET` | Load map tiles, search and route planning, and the weather card. |
| `ACCESS_NETWORK_STATE` | Declared in the manifest. The app's own code does not read network state. |
| `VIBRATE` | Let run, alarm and timer notifications vibrate. |
| `RECEIVE_BOOT_COMPLETED` | Set alarms again after the phone restarts. |
| `SCHEDULE_EXACT_ALARM`, `USE_EXACT_ALARM` | Ring alarms and end timers at the exact time. On Android 12 and later, you can allow exact alarms in system settings. |
| `USE_FULL_SCREEN_INTENT` | Show the alarm ring screen over the lock screen. |

The GPS hardware feature is declared as optional, so the app can be installed on devices without GPS.

## Maps and tiles

- **Dark (default)**: Esri World Dark Grey Base. If those tiles cannot be reached, OpenStreetMap tiles are used and darkened on screen.
- **Street**: OpenStreetMap standard tiles, with Esri Dark Grey as a fallback.
- **Satellite**: Esri World Imagery.
- **Terrain**: Esri World Topographic Map.
- **Offline**: tiles are cached on the phone as you view them. You can save an area for offline use, capped at 1,200 tiles per area. Offline saves use the first source of the current map look.
- Each request identifies the app with a user agent that includes the app name and version.

Map credits, as required by the tile providers:

> Tiles © Esri — HERE, Garmin, FAO, NOAA, USGS; © OpenStreetMap contributors

The credit line for each map look is shown in Settings, under the map style. Esri and OpenStreetMap usage rules apply to the tiles.

## Privacy

- Your runs, routes, alarms, settings and goals are stored only on your phone, in the app's local database and settings.
- Backups are files you save yourself. The app does not upload them.
- Crash reports are saved on the phone. The app shows them only when you choose to share one.
- The app contacts these services, and only these:
  - **Map tiles** from Esri and OpenStreetMap servers, when a map is shown or an area is saved offline.
  - **Route search and planning** from OpenStreetMap-based services (Photon, Nominatim and a public foot-routing server), only when you use route planning.
  - **Weather** from Open-Meteo. The request sends your position rounded to four decimal places (about 10 m).

## Build and run

Requirements:

- JDK 17
- Android SDK with platform 34
- Internet access for the first Gradle download

**Android Studio:** open the project folder, let Gradle sync, then choose Run.

**Command line:**

```
./gradlew assembleDebug
```

On Windows, use `gradlew.bat assembleDebug`.

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it with Android Studio, or with `adb install app/build/outputs/apk/debug/app-debug.apk`.

Android Studio creates a `local.properties` file with your SDK path. That file is never committed.

## Running the tests

```
./gradlew testDebugUnitTest
```

The suite has **136 unit tests** in 12 test files. They cover:

- distance, pace, calories, splits, streaks and goals
- the tracking engine: accuracy filter, GPS jump filter, pause, auto-pause and elevation
- GPX output
- alarm scheduling and snooze, and timers
- the interval plan
- GPS status labels and the short-run rule
- tile maths, tile sources and map maths
- route planning and route geometry
- the weather parser
- a Room database migration test

## Continuous integration

`.github/workflows/build-apk.yml` runs on pushes to `main` (and `master`) and can be started by hand. It:

1. sets up JDK 17,
2. runs `./gradlew testDebugUnitTest assembleDebug`,
3. uploads the debug APK as the artifact `run-tracker-v1.5.0-debug-apk`, kept for 30 days.

## Known limitations

- **Not yet verified on many devices.** GPS accuracy, background tracking, alarm timing, the full-screen alarm screen, notifications, restart behaviour and offline map downloads need hands-on checks on a range of phones.
- **Phone restrictions.** Some phone makers limit background apps, which can delay alarms or interrupt a run. Exact-alarm permission is needed for exact alarm times.
- **Weather** depends on a recent last known location and network access. It may be missing or a little out of date.
- **Map servers.** Tiles come from Esri and OpenStreetMap servers, so the map depends on their availability and usage rules.
- **Route planning** uses public OpenStreetMap-based services. Results can be slow, or unavailable at times.
- **Voice coaching** uses the text-to-speech voice installed on the phone.
- **Map credit on the map.** Since 1.5.0 the credit line is shown in Settings under the map style, not on the map itself.
- **Build type.** Only a debug build is published here. Release signing is not configured.

## Roadmap

Small, realistic next steps:

- Test on a range of Android phones and emulators, and record the results.
- Show the map credit on the map again.
- Add screenshots to this README.
- Set up signed release builds.
- Run Android lint in continuous integration.

## Changelog

See [CHANGELOG.md](CHANGELOG.md) for what changed in each version.

## Contributing

Bug reports, feature requests and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md) first. For security issues, see [SECURITY.md](SECURITY.md).

## License

Released under the [MIT License](LICENSE). Copyright (c) 2026 raja-lab500.

## Acknowledgements

- [Esri](https://www.esri.com/) for the World Dark Grey Base, World Imagery and World Topographic Map tiles.
- [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, and the OpenStreetMap tile servers.
- The OpenStreetMap-based search and routing services used for route planning (Photon, Nominatim and the public foot router).
- [Open-Meteo](https://open-meteo.com/) for the weather data.
- The Android, Kotlin, Jetpack Compose, Room, OkHttp and kotlinx teams, whose libraries this app is built on.
