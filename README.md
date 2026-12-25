# ONCF Widget

Live ONCF departures on your Android home screen. Choose a station pair, see direct trains and reported delays, and keep a countdown in view.

**[Download the signed APK · v1.3](releases/oncf-widget-v1.3.apk)**

Android 13 or newer. This is an unofficial project and is not affiliated with ONCF.

## Screenshots

| Home-screen widget | App | Widget settings |
| --- | --- | --- |
| <img src="docs/screenshots/home-widget.png" width="230" alt="Compact ONCF widget showing departures and countdowns"> | <img src="docs/screenshots/app-home.png" width="230" alt="App screen with saved widgets"> | <img src="docs/screenshots/widget-settings.png" width="230" alt="Widget settings with live preview and appearance controls"> |

## Install

1. Download the APK above and open it on your phone.
2. If Android asks, allow your browser or file manager to install apps from that source.
3. Open **ONCF Widget** and tap **Add widget to home screen**, or add it from your launcher’s widget picker.

The default route is Kénitra → Salé Ville. Existing installations signed with the project key can update in place.

## Using the widget

- **Scroll** the departure list to see upcoming direct trains. A Tomorrow divider separates the next day’s departures.
- **Swap** the route with the arrows in the header.
- **Refresh** with the circular arrow. Current entries stay visible while the app checks for changes.
- **Configure** from the app’s Edit button, the widget’s gear, or the launcher’s long-press Settings action. The gear is hidden on narrow widgets.

Resize the widget down to two columns. In settings, choose stations, filter train types, and adjust the theme and opacity. The preview shows changes before you save.

## Departure information

Each row shows the expected departure, train number and a live countdown. Delays of at least two minutes appear in amber with the scheduled time. The list contains up to 12 direct departures and can include tomorrow’s trains.

The app combines ONCF’s timetable and live departure board. It retries through the configured mirror if the official host is unavailable. If a refresh fails, the last available list for the route stays visible with an update warning.

The widget checks manually on refresh and schedules one silent check five minutes after the next expected departure. Android may delay that check. There is no periodic polling.

## Build from source

Use JDK 17 or newer and Android SDK Platform 35. CI uses JDK 21.

~~~sh
./gradlew testDebugUnitTest
./gradlew assembleRelease
~~~

On Windows, use `gradlew.bat`. Set the SDK location in your local `local.properties` if needed. The release APK is written to `app/build/outputs/apk/release/app-release.apk`.

The repository currently contains the signing keystore and its configuration. Because this repository is public, the signing key is exposed and cannot establish the authenticity of future updates. Use a new private signing key for public distribution. Changing keys requires a fresh install for devices using the old key.

## Release

The checked-in [v1.3 APK](releases/oncf-widget-v1.3.apk) is a signed release build.

SHA-256

~~~text
41ec4e325329a0d1901c9ca75e01ae842dfb06c012708296aad56857c8d8dba8
~~~

GitHub Actions also runs the unit tests and uploads a signed APK as the `oncf-widget-apk` artifact on pushes to main or manual runs.

## Project guide

- `app/src/main/java/.../data/` handles API requests, station search, parsing and departure planning.
- `app/src/main/java/.../widget/` manages widget rendering, refresh jobs, saved snapshots and departure checks.
- `app/src/main/java/.../ui/` contains the app, station picker and settings preview.
- `app/src/test/` contains unit tests and captured ONCF response fixtures.

Timetable times are interpreted in the `Africa/Casablanca` time zone.
