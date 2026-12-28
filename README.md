# ONCF Widget

**Les prochains trains sur l’écran d’accueil Android.**

Choisissez deux gares pour voir les prochains trains directs, les retards signalés et le temps restant avant le départ. J’ai créé ce widget indépendant en parallèle de mes études en mécatronique à l’ENSA de Kénitra, avec l’aide de Codex et d’OpenCode.

**[Télécharger l’APK signé v1.8](https://github.com/juiceweird/oncf-widget/releases/download/v1.8/oncf-widget-v1.8.apk)** · [Voir la version GitHub](https://github.com/juiceweird/oncf-widget/releases/tag/v1.8)

<img src="docs/screenshots/home-widget.png" width="300" alt="Widget Android affichant les trains de Kénitra à Salé Ville, leurs horaires et le temps restant avant chaque départ">

## Installation

1. On **Android 13 or newer**, open the signed APK. If Android asks for permission, allow installs from the browser or file manager you used to open it.
2. Open **ONCF Widget**, choose your language, and tap **Show me** for the guided setup. Pick your departure and arrival stations, tap **Add widget**, then confirm in Android.

Install over v1.4 or later to keep your widgets and settings. For older versions, uninstall the old app first. This clears its saved settings and widgets.

<details>
<summary>Installation en français</summary>

1. Sur **Android 13 ou version ultérieure**, téléchargez et ouvrez l’APK signé. Si Android le demande, autorisez l’installation depuis le navigateur ou le gestionnaire de fichiers utilisé.
2. Ouvrez **ONCF Widget**, choisissez votre langue, puis touchez **Montrez-moi**. Sélectionnez vos gares de départ et d’arrivée, touchez **Ajouter**, puis confirmez sur votre téléphone.

Si vous utilisez la version 1.4 ou une version ultérieure, installez la mise à jour par-dessus pour conserver vos widgets et vos réglages. Pour une version plus ancienne, désinstallez-la d’abord. Cette opération efface ses widgets et ses réglages.

</details>

## Feature Highlights

- **Built for frequent trips.** Browse direct departures, reverse your route with one tap, and choose train numbers or the train’s final station when ONCF provides it.
- **Preview before adding.** Choose train types, a Light or Dark widget, and the level of transparency. Scroll through the preview and resize the widget after placing it.
- **Step-by-step setup.** The walkthrough highlights the departure station, arrival station, and Add button in order. Reopen it from **Help**. The app supports larger system text and offers French by default, with English available at any time.
- **Departures stay visible during refresh.** If a request fails, the widget keeps the last available departures and shows the status of the update.

![French first-widget walkthrough with the departure station, arrival station, and Add button highlighted in order](docs/screenshots/widget-walkthrough.png)

## How It Was Made

The app uses Kotlin and Android’s built-in widget tools. It matches the timetable with ONCF’s departure board to display reported delays and train destinations. If the official feed is unavailable, an optional community mirror can handle station and date queries. The backup can be switched off from the dashboard. [Departure planner](app/src/main/java/io/github/juiceweird/oncfwidget/data/DeparturePlanner.kt)

The widget redraws the departure list when its visible entries change. Android also schedules a follow-up check around five minutes after the next expected departure, so the widget can catch a newly reported delay. [Widget updates](app/src/main/java/io/github/juiceweird/oncfwidget/widget/WidgetViews.kt) · [Scheduled check](app/src/main/java/io/github/juiceweird/oncfwidget/widget/RecheckScheduler.kt)

GitHub Actions tests the app with saved train data and builds a signed APK. For a local debug build, use JDK 17 or later and Android SDK 35, then run `./gradlew assembleDebug` or `gradlew.bat assembleDebug` on Windows. [Tests](app/src/test) · [Build workflow](.github/workflows/build.yml)
