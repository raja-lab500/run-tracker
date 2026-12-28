# Contributing to Run Tracker

Thanks for taking the time to help. This is a small app, so small, focused changes are the easiest to review.

## Before you start

- For a bug, open an issue first (use the bug report template) so we can agree on what is wrong.
- For a new feature, open a feature request first. Features that are not already in the app are discussed before any code is written.

## Development setup

- JDK 17
- Android SDK with platform 34
- Android Studio, or the command line with `./gradlew`

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

## Guidelines

- Keep the pure logic in `core/` free of Android types, so it can be covered by unit tests in `app/src/test/`.
- Add or update a unit test for any change to distance, pace, timing, alarm, tile or route logic.
- Keep one topic per pull request, and describe what you changed and how you tested it.
- Follow the existing Kotlin style and the Compose and Material 3 patterns in `ui/`.
- Do not commit build outputs, APKs, keystores or `local.properties`.

## Pull requests

1. Fork the repository and create a branch from `main`.
2. Make your change and run `./gradlew testDebugUnitTest` until it passes.
3. Open a pull request and fill in the template.

By contributing, you agree that your contributions are licensed under the MIT License (see [LICENSE](LICENSE)).
