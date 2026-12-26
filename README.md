# ONCF Widget

Live ONCF departures on your Android home screen. Choose a station pair, see direct trains and reported delays, and keep a countdown in view.

**[Download the signed APK · v1.5](https://github.com/juiceweird/oncf-widget/releases/download/v1.5/oncf-widget-v1.5.apk)**

Android 13 or newer. This is an unofficial project and is not affiliated with ONCF.

The app is available in French and English. French is selected by default the first time you open it. Change the language from the main screen toolbar.

## Screenshots

| Home-screen widget | App | Widget settings |
| --- | --- | --- |
| <img src="docs/screenshots/home-widget.png" width="230" alt="Compact ONCF widget showing departures and countdowns"> | <img src="docs/screenshots/app-home.png" width="230" alt="App screen with saved widgets"> | <img src="docs/screenshots/widget-settings.png" width="230" alt="Widget settings with live preview and appearance controls"> |

## Install

1. Download the APK above and open it on your phone.
2. If Android asks, allow your browser or file manager to install apps from that source.
3. Open **ONCF Widget** and tap **Add widget to home screen**. Choose your route and appearance, then confirm placement in Android. You can also add it from your launcher’s widget picker.

The default route is Kénitra → Salé Ville. Version 1.4 introduced the current signing key. Version 1.5 updates version 1.4 in place. If you have a version older than 1.4, uninstall it before installing version 1.5. Uninstalling clears the old app settings and widgets.

## Installation en français

1. Téléchargez [l’APK ONCF Widget v1.5](https://github.com/juiceweird/oncf-widget/releases/download/v1.5/oncf-widget-v1.5.apk) sur votre téléphone Android 13 ou version ultérieure.
2. Si Android affiche un avertissement, autorisez temporairement votre navigateur ou votre gestionnaire de fichiers à installer des applications. Ouvrez ensuite le fichier APK et confirmez l’installation.
3. Si vous avez une version antérieure à la 1.4, désinstallez-la avant d’installer la version 1.5. La désinstallation efface les réglages et les widgets enregistrés. Depuis la version 1.4, vous pouvez installer la mise à jour directement.
4. Ouvrez **ONCF Widget** et confirmez votre langue. Le français est sélectionné par défaut. Touchez **Ajouter le widget à l’écran d’accueil**, choisissez vos gares et l’apparence du widget, puis confirmez l’ajout dans Android. Vous pouvez changer de langue depuis le bouton **Langue** de l’écran principal.

Le trajet proposé par défaut est Kénitra → Salé Ville. Touchez l’icône d’actualisation pour charger les prochains départs. Modifiez les gares depuis l’application, le bouton des réglages du widget ou le menu **Settings** après un appui prolongé sur le widget.

## Using the widget

- **Scroll** the departure list to see upcoming direct trains. A Tomorrow divider separates the next day’s departures.
- **Swap** the route with the arrows in the header.
- **Refresh** with the circular arrow. Current entries stay visible while the app checks for changes.
- **Configure** from the app’s Edit button, the widget’s gear, or the launcher’s long-press Settings action. The gear is hidden on narrow widgets.

Long-press the widget after adding it to resize it down to two columns. In settings, choose stations, filter train types, and adjust the opacity of the Light or Dark theme. The preview shows changes before you save.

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

Release signing requires a private keystore. Local builds read `~/.oncf-widget-signing/signing.properties` when present. You can also supply `ONCF_KEYSTORE_PATH`, `ONCF_KEYSTORE_PASSWORD`, `ONCF_KEY_ALIAS` and optionally `ONCF_KEY_PASSWORD` as environment variables.

GitHub Actions reconstructs the keystore in the runner’s temporary directory using the encrypted `ONCF_KEYSTORE_BASE64`, `ONCF_KEYSTORE_PASSWORD` and `ONCF_KEY_ALIAS` secrets. The key password defaults to the store password. Keep a secure backup of the private keystore and password.

## Release

[ONCF Widget v1.5](https://github.com/juiceweird/oncf-widget/releases/tag/v1.5) adds French and English, widget setup before placement, and Light and Dark glass themes. It uses the signing key introduced in v1.4. The old key was publicly exposed in repository history and must never be used again.

APK SHA-256

~~~text
6329133e73a7694cbba18a31ba453f7be6f82dd0c72a7719ebf42358a7799f1d
~~~

Signing certificate SHA-256

~~~text
2d17d621b6a5196c5bf302f826335a98938824ebfd1aeb5bbfe3fa614975e596
~~~

GitHub Actions runs tests and uploads the signed `oncf-widget-apk` artifact on pushes to main or manual runs.

## Project guide

- `app/src/main/java/.../data/` handles API requests, station search, parsing and departure planning.
- `app/src/main/java/.../widget/` manages widget rendering, refresh jobs, saved snapshots and departure checks.
- `app/src/main/java/.../ui/` contains the app, station picker and settings preview.
- `app/src/test/` contains unit tests and captured ONCF response fixtures.

Timetable times are interpreted in the `Africa/Casablanca` time zone.
