# ONCF Widget

An Android home-screen widget showing live train times between **Kénitra** and **Salé Ville**
(or any other ONCF station pair), with the delays ONCF really knows about.

Private project — built in the cloud by GitHub Actions; the signed APK is attached to every run.

## What it does

- **4×2 resizable widget** with a vertically scrollable list of the next 12 direct trains.
  Sorted by expected departure. When today runs out, a **Tomorrow** divider tops the list up with
  the next day's first trains.
- **Swap button** flips the direction (Kénitra → Salé Ville ⇄ Salé Ville → Kénitra) and refreshes.
- **Real delays**: every row shows the expected departure time (in amber when delayed), a small
  `was 18:00 · +13 min` line, a live countdown (`in 12:34`, ticking in the launcher), and the
  train number with its brand dot — TNR `#4A20AA`, Al Atlas `#F87820`, Al Boraq `#E82030`.
- **Refresh only when you ask**: tapping the refresh icon is the only regular refresh. In addition
  the widget does **one silent check 5 minutes after the next train's expected departure** —
  ONCF often posts a delay a few minutes after the train should have left — and re-arms itself
  for the following train. No polling, no wake-on-unlock, no background service.
- **Any station pair**: both stations are picked from a bundled list of all 154 ONCF stations
  (shown with French accents, e.g. Kénitra, Salé Ville, Fès) and searched in French, English or
  Arabic. Each train type (TNR / Al Atlas / Al Boraq) can be hidden; unknown train types ONCF
  returns for other routes are always shown.
- **One UI frosted-glass look**: the widget is a translucent, rounded card with a soft top
  highlight and a hairline edge, so the wallpaper shows through like Samsung's own home-screen
  widgets in the screenshots above it. Text stays white, with the dynamic Material You accent on
  countdowns and an amber delay line, in both light and dark themes. The app screens use Material
  You dynamic colour.
- English UI, Android 13+ (API 33) only, no ads, no accounts, no proxy.

## Using it

1. Download the APK from the latest **Actions** run (artifact `oncf-widget-apk`) and copy it to the
   phone, then open it to install. Updates install in place: every build, debug or release, is
   signed with the same committed keystore.
2. Open **ONCF Widget** and tap **Add widget to home screen**, or long-press the home screen →
   Widgets → ONCF Widget. It immediately shows Kénitra → Salé Ville.
3. Tap the list to scroll; use the header buttons to swap direction, refresh, or open settings.
4. **Widget settings** (from the widget's gear or from the app's widget cards): choose the two
   stations, swap them, and tick which train types to show.

## How the data works

- Timetable: `POST https://www.oncf-voyages.ma/mobile/schedule` for today (and tomorrow when today
  has fewer than 12 trains left). Only single-segment itineraries between the two chosen stations
  are kept, so trains requiring a change never show up.
- Live delays: `POST https://www.oncf-voyages.ma/mobile/DepartingTrains` for the departure station,
  joined to the timetable by train number. A train counts as delayed when its rounded delay is
  ≥ 2 minutes (a one-minute wobble is treated as on time); delays over 6 hours are ignored as bad
  data.
- If the official host cannot be reached, the same requests are retried against
  `https://shortora.duckdns.org/oncf`, a mirror of the same API paths.
- A train stays listed for 5 minutes after its expected departure, and up to 30 minutes while
  ONCF's live board still lists it.
- Scheduling: a single `AlarmManager.setAndAllowWhileIdle` alarm per widget fires 5 minutes after
  the next expected departure and hands a refresh to WorkManager. It is re-armed by every
  refresh and after reboot / app update. Doze may delay it slightly; minute accuracy is not needed.
- If a refresh fails, the last good list for the same direction stays on screen with an amber
  "Update failed · updated HH:mm" note.

## Building

Requirements: JDK 17+ (CI uses 21) and the Android SDK with platform 35.

```sh
./gradlew testDebugUnitTest        # 45 unit tests against real captured ONCF responses
./gradlew assembleRelease          # signed APK → app/build/outputs/apk/release/app-release.apk
```

`./gradlew` on Windows is `gradlew.bat`. `local.properties` (SDK path) is machine-local and not
committed; CI sets up the SDK itself.

### Why is the keystore in the repository?

`keystore/oncf-widget.p12` and `keystore.properties` are committed on purpose. This is a private
repository and the whole point is that GitHub Actions can sign every build with the same key, so
each new APK installs over the previous one without uninstalling. The key is not used for
anything else and should never be reused for a public app.

## Project layout

```
app/src/main/java/io/github/juiceweird/oncfwidget/
  OncfApp.kt                 Material You dynamic colour for activities
  data/                      ONCF client and parsing (pure logic, unit-tested)
    OncfApi.kt               schedule + live board requests, official host then mirror
    ScheduleParser.kt        timetable JSON → direct legs
    BoardParser.kt           live board JSON → expected times, handles midnight rollover
    DeparturePlanner.kt      joins board to timetable, filters, grace period, Tomorrow divider
    Snapshot.kt              compact JSON model stored per widget
    StationCatalog.kt        154 stations, accent/Arabic-insensitive search
  widget/                    Android plumbing
    OncfWidgetProvider.kt    widget lifecycle
    RefreshReceiver.kt       refresh / swap button taps
    RefreshWorker.kt         WorkManager job: fetch, plan, save, repaint, re-arm
    RecheckScheduler.kt      the single 5-minutes-after-departure alarm
    TrainListService.kt      RemoteViews list rows and live countdown
    WidgetViews.kt           header, status line, buttons
    WidgetConfig.kt / WidgetStore.kt
    BootReceiver.kt          re-arms the alarm after reboot or app update
  ui/                        MainActivity, WidgetConfigActivity, StationPickerActivity
app/src/main/res/layout/     widget + app layouts
app/src/main/res/values*/    light and dark palette, strings, theme
app/src/main/assets/stations.json
app/src/test/                unit tests and captured ONCF fixtures
```

## Notes

- Unofficial project, not affiliated with ONCF. It uses the same public endpoints as the ONCF
  website and app; availability depends on them.
- The schedule payload carries a `+00:00` offset that ONCF does not actually mean: timetable
  times are treated as Morocco wall-clock time (`Africa/Casablanca`).
- Unit tests run against real payloads captured on 2026-12-20 (`app/src/test/resources/fixtures`).
