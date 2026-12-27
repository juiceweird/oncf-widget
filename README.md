# ONCF Widget

See your next direct train, reported delays, and a live countdown on your Android home screen. An independent app for train travel in Morocco.

## Installation

1. On Android 13 or newer, [download the signed APK](https://github.com/juiceweird/oncf-widget/releases/download/v1.8/oncf-widget-v1.8.apk) and open it. If Android asks, allow your browser or file manager to install it.
2. Open **ONCF Widget** and choose your language. Tap **Show me** for a walkthrough, or use **Add widget** to pick your stations and confirm placement.

You can update directly from v1.4 or newer and keep your widgets and settings. If you still have a version older than v1.4, uninstall it first. That clears its saved settings and widgets. [Release notes](https://github.com/juiceweird/oncf-widget/releases/tag/v1.8)

## Feature Highlights

- **Your route at a glance.** Scroll through direct departures, see reported delays, and swap the origin and destination with one tap.
- **Train numbers or destinations.** Choose whether to show each train’s number or its final station when ONCF provides it.
- **Set it up before placing it.** Preview your route, train filters, and the widget’s Light or Dark theme with adjustable opacity. Long-press the widget after adding it to resize.
- **A guided first setup.** Follow the highlighted departure, arrival, and Add controls. Reopen the guide from **Help** anytime.
- **Departures stay visible while refreshing.** If the network fails, the widget keeps the last departures it fetched and shows that they may be out of date.
- **AMOLED black app screens.** The dashboard and setup adapt to larger text. Tap the French or UK flag to switch languages. French is selected by default on first launch.

<img src="docs/screenshots/home-widget.png" width="250" alt="ONCF home screen widget showing Kénitra to Salé Ville departures and countdowns">

## How It Was Made

The app is built in Kotlin with Android’s built-in widget tools. It matches ONCF’s timetable with the departure board to show delays on your route. If the official feed can’t be reached, the app can use a community mirror for station and date queries. You can turn the backup off in the app. [Departure planner](app/src/main/java/io/github/juiceweird/oncfwidget/data/DeparturePlanner.kt)

A refresh updates the status and changes the departure list only if something visible has changed. Android schedules a follow-up check about five minutes after the next train is expected to leave, in case ONCF posts a delay after the scheduled time. [Widget updates](app/src/main/java/io/github/juiceweird/oncfwidget/widget/WidgetViews.kt) · [Scheduled check](app/src/main/java/io/github/juiceweird/oncfwidget/widget/RecheckScheduler.kt)

GitHub Actions runs tests using saved train data and builds the signed APK. To build a debug copy, open the project in Android Studio with JDK 17+ and Android SDK 35, then run `./gradlew assembleDebug` or `gradlew.bat assembleDebug` on Windows. [Tests](app/src/test) · [Build workflow](.github/workflows/build.yml)
