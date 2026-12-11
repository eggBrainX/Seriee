# 🎬 Seriee

**A watch-progress tracker** for series, anime, and movies — a native Android app built with **Kotlin + Jetpack Compose + Material 3** (no WebView).

![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/UI-Material%203-6750A4)
![Version](https://img.shields.io/badge/version-0.6.0-blue)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
[![CI](https://github.com/eggBrainX/Seriee/actions/workflows/ci.yml/badge.svg)](https://github.com/eggBrainX/Seriee/actions/workflows/ci.yml)

Seriee is free software under the [Apache License 2.0](LICENSE). It is local-first: no account, no server, no ads, no analytics. Optional features that talk to a provider (metadata search, Discover, AniList import/sync, update checks) send only what that feature needs — see [PRIVACY.md](PRIVACY.md).

The app has five tabs: **Progress · Library · Insights · Calendar · Discover**.

---

## ✨ Features

**Progress** — episode cards with completion percentage across seasons; search and filters for **All / Watching / Completed / Plan to Watch / Coming Soon / On Hold / Dropped** with live counts; **`+`/`−` steppers** (with an Undo snackbar and a lock toggle that freezes them while you browse); a daily streak with flame badge, 7-day strip, best record, reset, and an in-card weekly episode goal. While scrolling, a small floating pill keeps search, filter, and the progress lock reachable.

**Library** — title search plus type, status, sort, tag, and custom-list filters (counts live in the menus), rating and release-year range sliders, an adaptive grid or list view with 2:3 posters, pinned favorites first, star ratings, quick status change (long-press a card), and tag/genre badges.

**Insights** — episodes watched, watch time (real episode durations when the source provides them, otherwise 24 minutes per episode), completion rate, series/movie counts, and average rating; stacked status breakdown, star-rating bars, top genres, an accessible 12-week activity heatmap, and a recent watch timeline that opens the full stored history (up to 500 events over 365 days, grouped by day). A shareable stats card sums it up. Clearing history never touches the library, progress, or streak.

**Calendar** — today and upcoming airings/releases grouped by day; elapsed dates drop off instead of piling up, and "today" follows the clock across midnight and time-zone changes.

**Discover** — trending and this-season anime from AniList, cached per tab (six hours) with pull-to-refresh, an explicit empty state, and one-tap Add.

**Manage media** — add, edit, and delete titles (title, type, status, poster, season, progress, description, release date). Six statuses, duplicate guard, multi-season tracking with per-season and per-episode star ratings and notes, rewatch counts, custom lists on top of the built-in statuses, per-title notification muting, and posters from URL or device storage. The detail view has a single-column layout with a pager for episode buttons, a share card (eight styles, poster-sampled colours), and quick status switching.

**Metadata** — one search auto-fills title, poster, description, genres, year, seasons, dates, alternate titles, and episode durations from **AniList** and **TVmaze** (no key) plus optional **TMDB** and **OMDb** keys. Season numbers are detected from titles/queries; failed sources are skipped and partial results still show.

**Reminders & notification centre** — release and next-episode alarms with presets, countdowns (`D-3`, "2 days 5 hours left"), exact-alarm delivery with an inexact fallback, re-arming after reboot/update and after each firing, cancellation when a title completes/drops/mutes, **Test Alarm Now**, and a notification centre listing upcoming airings and shows untouched for over three weeks.

**Watch** — streaming links (Netflix, Bilibili, YouTube presets) opened in-app or in a browser, and local episode files (with an offline episode picker that recognises renamed/release-group files) opened in VLC, MX Player, or any installed player. Seriee hosts, scrapes, and provides no copyrighted video.

**Home-screen widgets** — thirteen widgets, all following the active theme: Watching (with +1), Airing Today, Countdown, Weekly Stats, Random Pick (with a re-roll button), Continue Watching, Quick Actions, Catch-Up, Mini Calendar, Backlog, Weekly Goal, On This Day, and Poster Wall. They refresh at local midnight and show nothing while the app lock is on.

**Backup, export & restore** — JSON backup (format version 4) with merge or replace import; a **full backup (.zip)** that also packs custom posters, the theme background image, and the theme preset itself; **CSV** and **PDF** exports of the collection; and optional automatic backups (daily or weekly) to a folder you choose, keeping the newest seven. Library, streak history, and watch history are restored and reminders rescheduled. Older JSON formats still import. API keys are never exported.

**Collection import & AniList sync** — bring an existing list from **AniList** (public username, no token) or a **MyAnimeList** `.xml`/`.xml.gz` export, with a preview of new/updated/unchanged counts and a season-aware merge that never loses local edits. With your own AniList OAuth token you can also **push progress and scores back** to your AniList account. Entries match by source ID, then normalized title and type; IDs use `anilist-…` / `mal-…`.

**Themes, language & settings** — the **Look & Feel** popup offers appearance (**Follow system / Light / Dark**) and nine styles (**Classic, AMOLED, Frost Glass, Liquid Glass, Material You on Android 12+, Neo-Brutalism, Metro, Cyber, or Custom**; Metro is the default on first install). Custom opens the **Theme Studio**: per-token colours for text, cards, borders, and status accents; a background photo with overlay, blur (Android 12+), and card-opacity controls; solid or gradient backgrounds; eight accent presets and artwork-sampled accents; and copy/paste theme codes. Neo-Brutalism ships six pop tones, Metro twenty accents, and Cyber is a neon terminal look with a grid backdrop and CRT pass. Extras include **Reduce transparency**, **Reduce motion**, **AMOLED in battery saver**, a **display size** slider (85–125%), a **start tab** choice, **haptics** toggle, **hide status/navigation bar** and **keep screen on** switches, six **add-button** styles (the animated cat "Mungkis" by default), and an experimental **120 Hz** request. Plus System default, English, and Bahasa Indonesia. All of it persists on-device.

**App lock** — optional biometric/device-credential lock on open, re-engaging immediately or after 30 seconds, 1 minute, or 5 minutes in the background. While locked, recents/screenshots are blocked, widgets show nothing, and reminder notifications hide titles.

**Onboarding & updates** — six skippable welcome slides and an animated Lottie splash on first run; permission prompts wait until onboarding finishes and are asked at most once. A daily (or on-demand) check against GitHub Releases offers newer versions with release notes.

**Changelog & About** — a What's New dialog once per version (reopenable from the menu), an About screen with version, contributors, data-source credits, privacy policy, license, and repository links, and **Report Bug**, which shares a zip of the in-app logs and device details (never library data).

---

## 🛠️ Tech Stack

| Component | Version / Library |
|---|---|
| Language | Kotlin `2.4.21` |
| UI | Jetpack Compose + Material 3 (BOM `2024.09.00`), Lottie `6.7.1` |
| Architecture | Single-Activity, `AndroidViewModel` + unidirectional state (`lifecycle-viewmodel-compose` `2.8.6`) |
| Images | [Coil](https://coil-kt.github.io/coil/) `2.7.0` (HTTPS-only, known-host poster policy) |
| Storage | Room `2.8.5` via KSP (library + watch history, `seriee.db`); `SharedPreferences` (settings); EncryptedSharedPreferences (secrets) |
| Auth | AndroidX Biometric `1.4.0` (optional app lock) |
| Networking | `HttpURLConnection` + `org.json`, size/depth-bounded parsing |
| Performance | Baseline Profile (`:macrobenchmark` module, profile installer `1.4.1`) |
| AGP / Gradle / Java | `8.13.2` / wrapper `9.5.1` / `17` |
| SDK | min `26` (Android 8.0), target & compile `36` (Android 16) |
| Minification | R8 + resource shrinking (release) |

No DI framework or navigation library: state lives in one `SerieeViewModel` and screens are plain Composables. Room backs the library and watch-history store; settings stay in `SharedPreferences`. JVM unit tests (including Robolectric) live under `app/src/test/`.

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

> **Upgrading from 0.2.x:** 0.3.0 changed the application ID from `com.aistudio.seriee.twvpmz` to `com.seriee.app`, so Android treats it as a new app. Export a backup first, install, then **Backup & Restore → Merge**. Upgrades from 0.3.0 onward install in place; the pre-Room library is migrated automatically on first launch.

---

## 🔨 Build

Open the project in Android Studio and run the `app` configuration, or use the checked-in wrapper:

```bash
./gradlew assembleDebug        # debug APK
./gradlew assembleRelease      # minified release APK (signing: docs/RELEASING.md)
./gradlew lintDebug            # Android lint
./gradlew testDebugUnitTest    # unit tests
./gradlew installDebug         # build + install on a connected device
./gradlew :app:generateBaselineProfile   # refresh the shipped baseline profile (API 33+ device/emulator)
```

| Build | Path |
|---|---|
| Debug | `app/build/outputs/apk/debug/app-debug.apk` |
| Release | `app/build/outputs/apk/release/app-release.apk` |

Release signing and publishing are maintainer tasks; see [docs/RELEASING.md](docs/RELEASING.md). Release builds stay unsigned until `keystore.properties` exists (see `keystore.properties.example`). The version has a single source of truth in [`app/build.gradle.kts`](app/build.gradle.kts):

```kotlin
versionCode = 18
versionName = "0.6.0"
```

Both values reach Kotlin through `BuildConfig` for the changelog and About UI — never hardcode them elsewhere.

---

## 📚 Documentation

Technical details live in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md):

- [Architecture](docs/ARCHITECTURE.md#architecture) — how the UI, ViewModel, Room store, widgets, and reminders fit together
- [Project structure](docs/ARCHITECTURE.md#project-structure)
- [Data, storage & backup](docs/ARCHITECTURE.md#data-storage--backup) — where everything is stored, backup formats, merge/replace rules
- [Metadata sources & API keys](docs/ARCHITECTURE.md#metadata-sources--api-keys) — AniList, TVmaze, TMDB, and OMDb setup

Maintainer guides: [Releasing](docs/RELEASING.md) · [Git workflow](docs/GIT-WORKFLOW.md) · [Contributing](CONTRIBUTING.md)

---

## 🛡️ Permissions

| Permission | Purpose |
|---|---|
| `INTERNET` | Posters, metadata, Discover, AniList import/sync, update check, streaming links |
| `POST_NOTIFICATIONS` | Release reminders (Android 13+) |
| `SCHEDULE_EXACT_ALARM` | Exact reminder timing |
| `VIBRATE`, `WAKE_LOCK` | Vibration and wake-up for reminders |
| `RECEIVE_BOOT_COMPLETED` | Re-arm reminders and widget refresh after reboot or app update |

`POST_NOTIFICATIONS` is asked once, after the splash, welcome slides, and What's New dialog finish; a denial is not re-asked on every launch. Exact alarms cannot be forced; without them `ReminderScheduler` falls back to `setAndAllowWhileIdle`, which may deliver slightly late. The optional app lock uses the system biometric prompt (fingerprint/face or device credential) — no separate runtime permission. Seriee requests no location, contacts, camera, microphone, or broad storage access — files come through Android's system picker.

---

## 🔒 Security & Privacy

- [PRIVACY.md](PRIVACY.md) — what stays on-device, what a query sends, and how to delete your data.
- [SECURITY.md](SECURITY.md) — private vulnerability reporting and scope.
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) — libraries, data sources, and attribution.

Cleartext HTTP is disabled app-wide (`res/xml/network_security_config.xml`); posters load HTTPS-only and only auto-fetch from known metadata CDNs (AniList, TMDB, TVmaze, MyAnimeList, OMDb/IMDb) or hosts you explicitly entered. Picked posters have EXIF metadata stripped at import. TMDB/OMDb keys and the AniList token live in an EncryptedSharedPreferences store (Keystore-wrapped), excluded from cloud backup and device transfer; imported episode-file URIs and AniList linkage from backups are distrusted until re-confirmed in-app. The exported components are the launcher activity and the widget providers (for `APPWIDGET_UPDATE` only) — reminder, boot, and widget-action receivers are not exported and use immutable `PendingIntent`s, while AndroidX's `ProfileInstallReceiver` is protected by the system-only `DUMP` permission. Release keystores are git-ignored and supplied to CI through encrypted secrets; release builds are minified with R8 and published with SHA-256 checksums and the signing certificate.

---

## ⚙️ CI / CD

Every push and pull request to `main` runs lint, unit tests, and a debug build (plus dependency review on pull requests); CodeQL analyses Kotlin sources weekly. Releases from `v*` tags use a two-job workflow: an unprivileged build-and-test job, then a manually approved job that signs the APK and attaches `SHA256SUMS.txt` and `signing-certificate.txt`. Maintainer procedures are in [docs/RELEASING.md](docs/RELEASING.md).

---

## 🩺 Troubleshooting

- **Reminders don't fire** — allow notifications (Android 13+), allow *Alarms & reminders* (Android 12+), exempt the app from OEM battery savers, and make sure the date is in the future with **Reminder Alarm** on. Verify with **Test Alarm Now**. Reminders for muted titles and for completed/dropped shows are cancelled by design.
- **Widgets are blank or show no titles** — while the app lock is on, widgets deliberately receive no library content. Turn the lock off to bring them back; widgets also refresh at local midnight.
- **App keeps locking** — adjust the re-lock delay (immediately / 30 seconds / 1 / 5 minutes) in the settings menu → **Biometric lock**. Authentication falls back to your device PIN/password.
- **Posters don't load** — remote posters need internet and an `https://` URL from a known metadata CDN (or a host you entered in the form); cleartext `http://` is blocked. Locally uploaded files disappear if app data is cleared or the app is uninstalled.
- **Restore lost local posters or theme background** — a plain JSON backup stores paths, not image bytes. Use a **full (.zip) backup** for those, or re-upload covers and pick the photo again. Backups made before the theme entry existed restore the library but leave the theme as-is.
- **Theme background missing on a new device** — the background photo is copied into app storage, not into JSON backups or theme codes; pick it again in **Theme Studio → Image** (full backups do bundle it).
- **Discover is empty or stale** — it needs internet and AniList results; pull to refresh. Results are cached for six hours per tab.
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
- Collection import is explicit: AniList receives only the username you type at `graphql.anilist.co` (plus your token, only if you enable sync), and a MyAnimeList export is parsed entirely on-device.
- Application ID and Kotlin namespace are both `com.seriee.app`; the pre-0.3.0 ID was `com.aistudio.seriee.twvpmz`, and both versions can coexist.

---

## 🤝 Contributing

Pull requests and suggestions are welcome — start with [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md); report security issues privately via [SECURITY.md](SECURITY.md).

- Keep strings localized in both `values/strings.xml` and `values-in/strings.xml`.
- Update the `changelog_*` entries and `CHANGELOG.md` for user-visible changes.
- Run `./gradlew lintDebug testDebugUnitTest assembleDebug` before opening a PR.
- Refresh the baseline profile (`./gradlew :app:generateBaselineProfile`) when the startup journey changes.
- Update `THIRD_PARTY_NOTICES.md` and the About screen when adding a source or library.
- Sign off commits with `git commit -s` (DCO).

---

## 🙏 Credits

- **TMDB** — this product uses the TMDB API but is not endorsed or certified by TMDB.
- **JustWatch** — watch-provider data.
- **AniList** — anime metadata, covers, Discover, and public collection import/sync.
- **MyAnimeList** — the user-initiated XML export format used for import.
- **TVmaze** — TV metadata and episode schedules.
- **OMDb / IMDb** — additional movie and TV metadata.
- **Kotlin, AndroidX, Jetpack Compose, Coil, Lottie** — Apache-2.0.
- **eggBrainX and Xyzerk** — project contributors (see the in-app About screen).

Posters and metadata remain the property of their rights holders and are shown for identification only. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the full list and attribution requirements.

---

## 📄 License

Copyright 2026 The Seriee contributors.

Licensed under the [Apache License, Version 2.0](LICENSE), including its patent grant and attribution requirements. See [NOTICE](NOTICE) for project and third-party attribution.

Seriee is an independent project and is not affiliated with Netflix, Bilibili, YouTube, TMDB, JustWatch, AniList, TVmaze, OMDb, or IMDb.
