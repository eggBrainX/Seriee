# 🎬 Seriee

**A watch-progress tracker** for series, anime, and movies — a native Android app built with **Kotlin + Jetpack Compose + Material 3** (no WebView).

![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/UI-Material%203-6750A4)
![Version](https://img.shields.io/badge/version-0.5.0-blue)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
[![CI](https://github.com/eggBrainX/Seriee/actions/workflows/ci.yml/badge.svg)](https://github.com/eggBrainX/Seriee/actions/workflows/ci.yml)

Seriee is free software under the [Apache License 2.0](LICENSE). It is local-first: no account, no server, no ads, no analytics.

---

## ✨ Features

**Progress** — episode cards with completion percentage across seasons; search and filters for **All / Watching / Completed / Plan to Watch / Coming Soon / On Hold / Dropped** with live counts; the **`+`** button advances an episode and marks the last one *Completed*; a daily streak with flame badge, 7-day strip, best record, and reset.

**Library** — title search plus type, status, and sort dropdowns (counts live in the menus), adaptive grid or list view with 2:3 posters, pinned favorites first, star ratings, and tag/genre badges.

**Insights** — a third tab with episodes watched, estimated watch time (24 minutes per episode), completion rate, series/movie counts, and average rating; stacked status breakdown, star-rating bars, top genres, an accessible 12-week activity heatmap, and a recent watch timeline. Clearing history never touches the library, progress, or streak.

**Manage media** — add, edit, and delete titles (title, type, status, poster, season, progress, description, release date). Six statuses, duplicate guard, multi-season tracking, per-episode local video files, and posters from URL or device storage.

**Metadata** — one search auto-fills title, poster, description, genres, year, seasons, and dates from **AniList** and **TVmaze** (no key) plus optional **TMDB** and **OMDb** keys. Season numbers are detected from titles/queries; failed sources are skipped.

**Reminders** — release date/time with presets, countdown (`D-3`, "2 days 5 hours left"), exact-alarm notification with an inexact fallback, **Test Alarm Now**, and past reminders skipped.

**Watch** — streaming links (Netflix, Bilibili, YouTube presets) opened in-app or in a browser, and local episode files opened in VLC, MX Player, or any installed player. Seriee hosts, scrapes, and provides no copyrighted video.

**Backup & restore** — JSON export (format version 4) with merge or replace import; library, streak history, and watch history are restored and reminders rescheduled. Older formats still import. TMDB/OMDb keys are configured in the same sheet.

**Collection import** — bring an existing list from **AniList** (public username, no token) or a **MyAnimeList** `.xml`/`.xml.gz` export. Preview new/updated/unchanged counts, merge without losing local edits, or replace after confirmation. Entries match by source ID, then normalized title and type; IDs use `anilist-…` / `mal-…`.

**Themes & language** — a palette button in the top bar offers appearance (**Follow system / Light / Dark**) and style (**Classic, AMOLED, Frost Glass, Liquid Glass, Material You on Android 12+, Neo-Brutalism, or Custom**). Custom opens the **Theme Studio**: per-token colours for text, cards, borders, and status accents; a background photo with overlay, blur (Android 12+), and card-opacity controls; solid or gradient backgrounds; eight accent presets and artwork-sampled accents; and copy/paste theme codes. Neo-Brutalism ships six pop tones. Extras include a **Reduce transparency** switch and an optional **AMOLED in battery saver** mode. Plus System default, English, and Bahasa Indonesia. Theme, accent, background, view mode, language, and API keys persist on-device.

**Onboarding** — six skippable welcome slides on first run; permission prompts wait until the slides finish, and the welcome is not shown again on later launches.

**Changelog & About** — a What's New dialog once per version (reopenable from the overflow menu), an About screen with version, data-source credits, privacy policy, license, and repository links, and **Report Bug**, which shares a zip of the in-app logs and device details (never library data).

---

## 🛠️ Tech Stack

| Component | Version / Library |
|---|---|
| Language | Kotlin `2.0.20` |
| UI | Jetpack Compose + Material 3 (BOM `2024.09.00`) |
| Architecture | Single-Activity, `AndroidViewModel` + unidirectional state (`lifecycle-viewmodel-compose` `2.8.6`) |
| Images | [Coil](https://coil-kt.github.io/coil/) `2.7.0` |
| Storage | Room (library + watch history); `SharedPreferences` (settings) |
| Networking | `HttpURLConnection` + `org.json` |
| AGP / Gradle / Java | `8.13.2` / wrapper `9.5.1` / `17` |
| SDK | min `26` (Android 8.0), target & compile `36` (Android 16) |
| Minification | R8 + resource shrinking (release) |

No DI framework or navigation library: state lives in one `SerieeViewModel` and screens are plain Composables. Room backs the library and watch-history store; settings stay in `SharedPreferences`.

---

## ✅ Requirements

Android Studio (current stable) or a command-line SDK setup, JDK 17, Android SDK Platform 36 with build tools, and a device or emulator on Android 8.0 (API 26)+.

---

## 📲 Install

Signed builds are published on [GitHub Releases](https://github.com/eggBrainX/Seriee/releases/latest). Each release ships `Seriee-v<version>.apk`, `SHA256SUMS.txt`, and `signing-certificate.txt`:

```bash
sha256sum -c SHA256SUMS.txt
```

Debug APKs are contributor build artifacts only — they use the public AOSP debug key and are not an install channel.

> **Upgrading from 0.2.x:** 0.3.0 changed the application ID from `com.aistudio.seriee.twvpmz` to `com.seriee.app`, so Android treats it as a new app. Export a backup first, install, then **Backup & Restore → Merge**.

---

## 🔨 Build

Open the project in Android Studio and run the `app` configuration, or use the checked-in wrapper:

```bash
./gradlew assembleDebug        # debug APK
./gradlew assembleRelease      # minified release APK (signing: docs/RELEASING.md)
./gradlew lintDebug            # Android lint
./gradlew testDebugUnitTest    # unit tests
./gradlew installDebug         # build + install on a connected device
```

| Build | Path |
|---|---|
| Debug | `app/build/outputs/apk/debug/app-debug.apk` |
| Release | `app/build/outputs/apk/release/app-release.apk` |

Release signing and publishing are maintainer tasks; see [docs/RELEASING.md](docs/RELEASING.md). The version has a single source of truth in [`app/build.gradle.kts`](app/build.gradle.kts):

```kotlin
versionCode = 15
versionName = "0.5.0"
```

Both values reach Kotlin through `BuildConfig` for the changelog and About UI — never hardcode them elsewhere.

---

## 🔎 Metadata Sources & API Keys

Configure keys via overflow menu → **Backup & Restore**. Keys stay on-device and are excluded from exports and Android system backups.

| Source | Key | Adds |
|---|---|---|
| **AniList** (GraphQL) | No | Anime titles, covers, genres, episode counts, air schedule |
| **TVmaze** | No | Western TV details and exact next-episode airtimes |
| **TMDB** | Yes — [themoviedb.org](https://www.themoviedb.org/settings/api) | Movie/TV metadata and streaming-provider links (region `ID` by default) |
| **OMDb** | Yes — free at [omdbapi.com](https://www.omdbapi.com/apikey.aspx) | IMDb-backed movies/series (1,000 requests/day free) |

Search tolerates partial failures; if every source fails, the app falls back to manual entry.

> **Privacy:** metadata queries send only the typed title to the selected providers; library data stays on-device. See [PRIVACY.md](PRIVACY.md). **Attribution:** TMDB requires the in-app notice, and watch-provider data must credit JustWatch — see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) before publishing a fork.

---

## 💾 Data, Storage & Backup

| Data | Location |
|---|---|
| Library and watch history | Room database `seriee.db` (one row per title / watch event) |
| Theme settings (mode/style, accent, gradient, per-token colours, Neo tone), background tuning, view mode, language, onboarding flag, streak | `SharedPreferences` file `seriee` (JSON values) |
| Theme background image | `filesDir/theme/background-<timestamp>.jpg` (downscaled copy) |
| TMDB / OMDb API keys | `SharedPreferences` file `seriee_secrets` (excluded from system backup) |
| Uploaded posters | `filesDir/posters/` (`posters/<id>_<timestamp>.<ext>`) |
| Remote posters | URLs loaded and cached by Coil |

Backups are JSON (version 4) containing items, streak history, and the capped watch history (newest 500 events, 365-day retention). Older formats — a bare array, version 1–3 objects, or objects without streak/history fields — are still accepted, and imports are validated defensively. **Merge** unions watch history and de-duplicates exact events; **replace** uses the file's history (or clears it when the file has none). Local poster files and the Theme Studio background image are **not embedded**: `posters/…` and `theme/…` paths will not resolve on a new device, so re-upload covers or pick the photo again. API keys are deliberately never exported.

Uninstalling removes private storage; export a backup first. Android Auto Backup is enabled (`android:allowBackup="true"`) but should not replace an explicit export.

---

## 🏗️ Architecture

```
MainActivity
  └── SerieeTheme / SerieeApp (Compose UI)
        ├── ProgressScreen · LibraryScreen · InsightsScreen
        ├── MediaFormDialog · DetailDialog          (bottom sheets)
        ├── BackupRestoreDialog · ImportSheet       (bottom sheets)
        ├── ThemeMenu · ThemeStudio · WelcomeScreen
        ├── ChangelogDialog · AboutDialog · DebugOverlay
              │ state + actions
              ▼
        SerieeViewModel (AndroidViewModel)
              ├── SerieeRepository    → Room + SharedPreferences
              ├── WatchHistoryRules   → capped, pruned event log
              ├── InsightsCalculator  → pure aggregates for the Insights tab
              ├── MetadataRepository  → AniList / TVmaze / TMDB / OMDb
              ├── AniListListClient   → public collection import
              ├── MalXmlParser        → on-device MAL export import
              ├── PosterStore         → local poster files
              ├── AppLogger           → log ring buffer + bug-report zip
              └── ReminderScheduler   → AlarmManager + notifications
```

- **Single source of truth:** `SerieeViewModel.items` is a `mutableStateOf` list; every mutation commits to memory and persists immediately through `SerieeRepository`.
- **Swipe tabs:** `SerieeApp` hosts a `HorizontalPager` with Progress, Library, and Insights; the nav pill interpolates `currentPage + currentPageOffsetFraction`, so drags reach the pager.
- **Filters:** Library shows type, status, and sort as compact dropdowns beside the view toggle; Progress shows one status dropdown. Both read the shared `statusFilters` list from `StatusFilters.kt`, keep counts in the menu, and ellipsize long labels to a single line.
- **Custom themes:** `CustomThemeExtras` stores optional per-token ARGB overrides plus background-image tuning. `ThemeBackdropImage` paints the imported copy behind the UI, and theme codes carry colours and tuning but never the image file.
- **Concurrency:** metadata search, collection import, and background-image import are the only suspending work and run on `Dispatchers.IO`; there are no coroutines in the UI layer.
- **Reminders:** stateless broadcasts — an `AlarmManager` alarm with a `PendingIntent` keyed by `item.id.hashCode()`, rebuilt on app start and after import.
- **Import mapping is pure Kotlin:** `ImportMapper` handles mapping, previews, merge, and replace without Android APIs, so the full matrix runs as JVM tests.
- **Movies vs series:** series count progress over seasons; a movie is one unit showing *Watched / Not watched*.
- **Localization:** strings live in `res/values/strings.xml` and `res/values-in/strings.xml`; switching uses `AppCompatDelegate.setApplicationLocales` (empty list = System default).

---

## 📁 Project Structure

```
Seriee/
├── .github/                      # CI, CodeQL, releases, issue/PR templates, Dependabot
├── app/
│   ├── build.gradle.kts          # config, dependencies, signing, R8
│   └── src/
│       ├── main/
│       │   ├── res/values/       # English strings + changelog entries
│       │   ├── res/values-in/    # Indonesian strings
│       │   └── java/com/seriee/app/
│       │       ├── MainActivity.kt · SerieeViewModel.kt
│       │       ├── data/         # models, repository, history, insights, metadata, import, posters
│       │       ├── debug/        # log ring buffer, crash capture, bug-report zip
│       │       ├── reminder/     # scheduler + receiver
│       │       └── ui/           # screens, sheets, theme menu/studio, onboarding, design system
│       └── test/                 # JVM unit tests
├── gradle/wrapper/               # checked-in wrapper
├── docs/RELEASING.md             # maintainer release and repository guide
├── CHANGELOG.md · CONTRIBUTING.md · CODE_OF_CONDUCT.md
├── SECURITY.md · PRIVACY.md · THIRD_PARTY_NOTICES.md
└── LICENSE · NOTICE · metadata.json
```

---

## 🛡️ Permissions

| Permission | Purpose |
|---|---|
| `INTERNET` | Posters, metadata, AniList import, streaming links |
| `POST_NOTIFICATIONS` | Release reminders (Android 13+) |
| `SCHEDULE_EXACT_ALARM` | Exact reminder timing |
| `VIBRATE`, `WAKE_LOCK` | Vibration and wake-up for reminders |

`POST_NOTIFICATIONS` is requested on first launch on Android 13+. Exact alarms cannot be forced; without them `ReminderScheduler` falls back to `setAndAllowWhileIdle`, which may deliver slightly late. Seriee requests no location, contacts, camera, microphone, or broad storage access — files come through Android's system picker.

---

## 🔒 Security & Privacy

- [PRIVACY.md](PRIVACY.md) — what stays on-device, what a query sends, and how to delete your data.
- [SECURITY.md](SECURITY.md) — private vulnerability reporting and scope.
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) — libraries, data sources, and attribution.

Cleartext HTTP is disabled app-wide (`res/xml/network_security_config.xml`); API keys live in a preferences file excluded from cloud backup and device transfer. The only exported component under app control is the launcher activity — the reminder receiver is not exported and uses immutable `PendingIntent`s, while AndroidX's `ProfileInstallReceiver` is protected by the system-only `DUMP` permission. Release keystores are git-ignored and supplied to CI through encrypted secrets; release builds are minified with R8 and published with SHA-256 checksums and the signing certificate.

---

## ⚙️ CI / CD

Every push and pull request to `main` runs lint, unit tests, a debug build, and dependency review; CodeQL analyses Kotlin sources weekly. Releases from `v*` tags use a two-job workflow: an unprivileged build-and-test job, then a manually approved job that signs the APK and attaches `SHA256SUMS.txt` and `signing-certificate.txt`. Maintainer procedures are in [docs/RELEASING.md](docs/RELEASING.md).

---

## 🩺 Troubleshooting

- **Reminders don't fire** — allow notifications (Android 13+), allow *Alarms & reminders* (Android 12+), exempt the app from OEM battery savers, and make sure the date is in the future with **Reminder Alarm** on. Verify with **Test Alarm Now**.
- **Posters don't load** — remote posters need internet and an `https://` URL; cleartext `http://` is blocked. Locally uploaded files disappear if app data is cleared or the app is uninstalled.
- **Restore lost local posters** — the JSON backup stores paths, not image bytes. Re-upload covers or use URLs.
- **Theme background missing on a new device** — the background photo is copied into app storage, not into backups or theme codes; pick it again in **Theme Studio → Image**.
- **Bug report won't attach** — **Report Bug** writes `seriee-bug-report-<timestamp>.zip` (logs plus device info, no library data) and opens the share sheet; install a file-capable share target if none is available.
- **Metadata search finds nothing** — check the spelling; TMDB/OMDb need keys, AniList and TVmaze do not. Failed sources are skipped, so partial results are normal.
- **"SDK location not found"** — set `sdk.dir` in `local.properties` or open the project once in Android Studio; install SDK Platform 36.
- **`./gradlew` is not executable** — run `chmod +x gradlew`.
- **Unsigned release APK or R8 failure** — maintainers create `keystore.properties` per [docs/RELEASING.md](docs/RELEASING.md); never disable minification, add a targeted rule to `app/proguard-rules.pro` instead.

---

## 📝 Notes

- Remote posters load through Coil and need an internet connection.
- All data is local. Use **Backup & Restore** before switching phones or uninstalling.
- Watch history is a compact log of explicit watch actions only: advancing or jumping episodes. Manual edits, collection imports, and restored pre-0.5 progress are not backfilled, so activity starts with the first episode watched on 0.5 or later.
- Collection import is explicit: AniList receives only the username you type at `graphql.anilist.co`, and a MyAnimeList export is parsed entirely on-device.
- Application ID and Kotlin namespace are both `com.seriee.app`; the pre-0.3.0 ID was `com.aistudio.seriee.twvpmz`, and both versions can coexist.

---

## 🤝 Contributing

Pull requests and suggestions are welcome — start with [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md); report security issues privately via [SECURITY.md](SECURITY.md).

- Keep strings localized in both `values/strings.xml` and `values-in/strings.xml`.
- Update the `changelog_*` entries and `CHANGELOG.md` for user-visible changes.
- Run `./gradlew lintDebug testDebugUnitTest assembleDebug` before opening a PR.
- Update `THIRD_PARTY_NOTICES.md` and the About screen when adding a source or library.
- Sign off commits with `git commit -s` (DCO).

---

## 🙏 Credits

- **TMDB** — this product uses the TMDB API but is not endorsed or certified by TMDB.
- **JustWatch** — watch-provider data.
- **AniList** — anime metadata, covers, and public collection import.
- **MyAnimeList** — the user-initiated XML export format used for import.
- **TVmaze** — TV metadata and episode schedules.
- **OMDb / IMDb** — additional movie and TV metadata.
- **Kotlin, AndroidX, Jetpack Compose, Coil** — Apache-2.0.

Posters and metadata remain the property of their rights holders and are shown for identification only. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the full list and attribution requirements.

---

## 📄 License

Copyright 2026 The Seriee contributors.

Licensed under the [Apache License, Version 2.0](LICENSE), including its patent grant and attribution requirements. See [NOTICE](NOTICE) for project and third-party attribution.

Seriee is an independent project and is not affiliated with Netflix, Bilibili, YouTube, TMDB, JustWatch, AniList, TVmaze, OMDb, or IMDb.
