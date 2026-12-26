# ONCF Widget

**Live train departures for Morocco, on your Android home screen.** Pick two stations to see the next direct trains, reported delays, and a countdown to departure.

**[Download the signed APK](https://github.com/juiceweird/oncf-widget/releases/download/v1.5/oncf-widget-v1.5.apk)** · [v1.5 release notes](https://github.com/juiceweird/oncf-widget/releases/tag/v1.5) · [Installation en français](#installation-en-français)

Android 13+ · Kotlin · French by default, with English available

| Departures on the home screen | Set up the widget before adding it |
| :---: | :---: |
| <a href="docs/screenshots/home-widget.png"><img src="docs/screenshots/home-widget.png" width="270" alt="Home screen widget showing the Kénitra to Salé Ville route, with departures, countdowns, and a divider for tomorrow"></a> | <a href="docs/screenshots/widget-setup.png"><img src="docs/screenshots/widget-setup.png" width="240" alt="Widget setup showing a live preview, Light and Dark themes, opacity, and station controls before placement"></a> |
| Scroll through upcoming trains, reverse the route, or refresh in place. | Choose stations, train types, and appearance in the preview, then confirm placement. |

## Engineering highlights

| Challenge | Implementation |
| --- | --- |
| **Turn two feeds into a route-specific departure list** | Fetch the route timetable and the origin station’s live board in parallel with Kotlin coroutines and OkHttp. Match trains by number and scheduled time, sort by expected departure, and keep tomorrow’s runs separate from today’s delays. [Departure planner](app/src/main/java/io/github/juiceweird/oncfwidget/data/DeparturePlanner.kt) |
| **Refresh without rebuilding the widget** | Compare visible fields and give each departure a stable row ID. Use a partial `RemoteViews` update for status and replace the list only when visible rows change. [Widget rendering](app/src/main/java/io/github/juiceweird/oncfwidget/widget/WidgetViews.kt) · [Row comparison](app/src/main/java/io/github/juiceweird/oncfwidget/widget/DepartureDiff.kt) |
| **Keep the widget useful when the network fails** | Save the last successful departures for each widget. A failed refresh keeps matching departures visible with a stale-data warning. A response for an old route is discarded if the route changes during the fetch. [Refresh job](app/src/main/java/io/github/juiceweird/oncfwidget/widget/RefreshWorker.kt) |
| **Schedule work around departures** | Use `JobScheduler` for refreshes and an inexact `AlarmManager` alarm for a follow-up five minutes after the next expected departure. Android can defer the alarm, and there’s no fixed polling interval. [Recheck scheduler](app/src/main/java/io/github/juiceweird/oncfwidget/widget/RecheckScheduler.kt) |

GitHub Actions runs JVM tests against [captured timetable and departure board fixtures](app/src/test/resources/fixtures), runs Android release lint, and builds a signed APK. The tests cover parsing, midnight rollover, departure ordering, and the refresh row comparison. [Build workflow](.github/workflows/build.yml) · [v1.5 CI run](https://github.com/juiceweird/oncf-widget/actions/runs/51871612803)

## Try it on Android

1. Download and open the [signed APK](https://github.com/juiceweird/oncf-widget/releases/download/v1.5/oncf-widget-v1.5.apk). If Android asks, allow your browser or file manager to install it.
2. Open **ONCF Widget** and choose French or English. Select **Add widget to home screen** to preview a route, train filters, and Light or Dark glass with adjustable opacity.
3. Confirm placement. Long-press the widget to resize it, or edit its route and appearance from the app. The default route is **Kénitra → Salé Ville**.

**Updating?** Install v1.5 over v1.4 to keep your settings and widgets. Versions older than v1.4 used a different signing key and must be uninstalled first, which clears the old settings and widgets.

### Installation en français

1. Sur Android 13 ou version ultérieure, téléchargez [l’APK signé](https://github.com/juiceweird/oncf-widget/releases/download/v1.5/oncf-widget-v1.5.apk) et ouvrez-le. Si Android vous le demande, autorisez votre navigateur ou votre gestionnaire de fichiers à l’installer.
2. Ouvrez **ONCF Widget**. Le français est sélectionné par défaut. Touchez **Ajouter le widget à l’écran d’accueil**, choisissez vos gares, les types de trains et l’apparence, puis confirmez l’ajout dans Android.
3. Pour redimensionner le widget, appuyez dessus de façon prolongée. Pour modifier le trajet ou l’apparence, ouvrez les réglages depuis l’application.

**Mise à jour.** Installez la version 1.5 directement par-dessus la version 1.4. Si vous utilisez une version antérieure à la 1.4, désinstallez-la d’abord. La désinstallation efface les réglages et les widgets existants.

## Build from source

Open the project in Android Studio with JDK 17 or newer and Android SDK Platform 35. Set `sdk.dir` in `local.properties` if Gradle cannot find your SDK.

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

On Windows, use `gradlew.bat`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. For a signed release build, use `assembleRelease` with your own signing credentials. See [the Gradle signing configuration](app/build.gradle.kts) and [the CI workflow](.github/workflows/build.yml) for the supported inputs.

<details>
<summary>Verify the v1.5 APK</summary>

| Check | SHA-256 |
| --- | --- |
| APK file | `6329133e73a7694cbba18a31ba453f7be6f82dd0c72a7719ebf42358a7799f1d` |
| Signing certificate | `2d17d621b6a5196c5bf302f826335a98938824ebfd1aeb5bbfe3fa614975e596` |

</details>

ONCF Widget is an independent project and is unaffiliated with ONCF. Departure information comes from ONCF’s timetable and live departure board and can lag behind conditions at the station.
