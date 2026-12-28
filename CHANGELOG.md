# Changelog

All notable changes to Run Tracker are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

Only changes that can be confirmed from the project history and source are listed. Earlier versions are not itemised here.

## [1.5.0] - 2026-12-28

Version code 10.

### Added
- Zoom in and zoom out buttons on the Run map.
- A GitHub Actions workflow that runs the unit tests, builds the debug APK, and uploads it as a build artifact.

### Changed
- The built-in tile map is now the only map view. The optional MapLibre vector map (off by default in 1.4.0) and its native libraries have been removed from the project.
- The map credit line for each map look is shown in Settings, under the map style.
- The Run map is taller when a planned route is shown.
- The app identifies itself to map servers as version 1.5.0.

### Removed
- The credit label drawn on the map itself. The credit is now shown in Settings (see above).

## [1.4.0]

### Added
- Route planning on the Run screen: destination search, stops, walking or running routes, loop routes, saved routes and route sharing.
- Four map looks: Dark, Street, Satellite and Terrain.
- An optional MapLibre vector map, off by default. The built-in tile map was used by default.

## [1.2.3]

### Changed
- Clears the older map tile cache and saved offline areas once, because those tiles carried a watermark.

## [1.1.0]

### Fixed
- Map tile loading.
- Distance calculation.
