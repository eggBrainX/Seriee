# Architecture & technical reference

**Audience:** contributors and maintainers. End users only need the
[README](../README.md); [CONTRIBUTING](../CONTRIBUTING.md) covers day-to-day
development and [RELEASING](RELEASING.md) covers releases.

This document holds the technical reference that used to live in the README:
the app architecture, the project structure, where data is stored and how
backups work, and the metadata sources with their API-key setup.

---

## Tech stack

Versions follow the build files (`build.gradle.kts`, `app/build.gradle.kts`, wrapper).

| Component | Version / Library |
|---|---|
| Language | Kotlin `2.4.21` |
| UI | Jetpack Compose + Material 3 (BOM `2026.12.00`), Lottie `6.7.1` |
| Architecture | Single-Activity, `AndroidViewModel` + unidirectional state (`lifecycle-viewmodel-compose` `2.8.6`) |
| Images | [Coil](https://coil-kt.github.io/coil/) `2.7.0` (HTTPS-only, known-host poster policy) |
| Storage | Room `2.8.5` via KSP (library + watch history, `seriee.db`); DataStore Preferences `1.3.0` (settings; secrets AES-GCM encrypted in a separate DataStore file) |
| Auth | AndroidX Biometric `1.4.0` (optional app lock) |
| Networking | `HttpURLConnection` + typed kotlinx-serialization DTOs (`kotlinx-serialization-json` `1.13.0`), size/depth-bounded parsing |
| Coroutines | `kotlinx-coroutines` `1.8.1` |
| Performance | Baseline Profile (`:macrobenchmark` module, profile installer `1.4.1`) |
| AGP / Gradle / Java | `9.5.3` / wrapper `9.6.0` / `17` |
| SDK | min `26` (Android 8.0), target `36` (Android 16), compile `37.2` |
| Minification | R8 + resource shrinking (release) |

No DI framework or navigation library: state lives in one `SerieeViewModel` (a composition root delegating to feature holders) and screens are plain Composables. Room backs the library and watch-history store; settings and secrets live in DataStore behind synchronous snapshot facades. JVM unit tests (including Robolectric) live under `app/src/test/`.

---

## Architecture

```
MainActivity
  └── SerieeTheme / SerieeApp (Compose UI)          [app-lock gate when locked]
        ├── ProgressScreen · LibraryScreen · InsightsScreen
        ├── CalendarScreen · DiscoverScreen
        ├── MediaFormDialog · DetailDialog          (bottom sheets)
        ├── BackupRestoreDialog · ImportSheet · ApiKeysDialog
        ├── ThemeMenu (Look & Feel) · ThemeStudio · WelcomeScreen
        ├── ChangelogDialog · AboutDialog · DebugOverlay · WatchHistoryScreen
              │ state + actions
              ▼
        SerieeViewModel (AndroidViewModel)
              ├── SerieeRepository    → Room (seriee.db) + SharedPreferences
              ├── SerieeDao           → media_items / watch_history rows
              ├── WatchHistoryRules   → capped, pruned event log
              ├── InsightsCalculator  → pure aggregates for the Insights tab
              ├── MetadataRepository  → AniList / TVmaze / TMDB / OMDb
              ├── AniListListClient   → public collection import
              ├── AniListSyncClient   → outbound progress/score push (OAuth token)
              ├── MalXmlParser        → on-device MAL export import
              ├── BackupArchive       → full (.zip) backup/restore
              ├── PosterStore         → local poster files (EXIF-stripped)
              ├── SecretStore         → encrypted TMDB/OMDb/AniList keys
              ├── AiringRefresher     → next-episode schedules (AniList/TVmaze)
              ├── UpdateChecker       → GitHub Releases check
              ├── AppLogger           → log ring buffer + bug-report zip
              └── ReminderScheduler   → AlarmManager + notifications
        Widgets (13 providers) · BootReceiver (re-arm after reboot/update)
```

- **Single source of truth:** `SerieeViewModel.items` is a `mutableStateOf` list; every mutation commits to memory and persists immediately through `SerieeRepository`. Room stores one row per title (full JSON payload plus indexed projection columns) and one row per watch event, so an edit rewrites one row instead of the whole library; the pre-Room preferences payload is migrated once on first launch, and a damaged entry is skipped and quarantined with a recovery banner instead of wiping the collection.
- **Swipe tabs:** `SerieeApp` hosts a `HorizontalPager` with Progress, Library, Insights, Calendar, and Discover; the nav pill interpolates `currentPage + currentPageOffsetFraction`, so drags reach the pager, and the tab state resyncs to the settled page. A **start tab** setting picks the opening tab (last used, or a fixed one).
- **Filters:** Library combines type, status, sort, tag, and list dropdowns with rating/year sliders beside the view toggle; Progress shows one status dropdown. Both read the shared `statusFilters` list from `StatusFilters.kt`, keep counts in the menu, and ellipsize long labels.
- **Custom themes:** `CustomThemeExtras` stores optional per-token ARGB overrides plus background-image tuning. `ThemeBackdropImage` paints the imported copy behind the UI, and theme codes carry colours and tuning but never the image file.
- **Concurrency:** metadata search, collection import, airing refresh, and image handling run off the main thread; Room writes go through a background writer that merges bursts. Network responses and imported files are size-capped while reading and JSON depth-capped before parsing.
- **Reminders:** stateless broadcasts — an `AlarmManager` alarm with a `PendingIntent` keyed by `item.id.hashCode()`, rebuilt on app start, after import/restore, on reboot/update (`BootReceiver`), and re-armed for the next episode after firing.
- **Import mapping is pure Kotlin:** `ImportMapper` handles mapping, previews, merge, and replace (including season-aware attribution) without Android APIs, so the full matrix runs as JVM tests.
- **Movies vs series:** series count progress over seasons; a movie is one unit showing *Watched / Not watched*.
- **Localization:** strings live in `res/values/strings.xml` and `res/values-in/strings.xml`; switching uses `AppCompatDelegate.setApplicationLocales` (empty list = System default).

---

## Project structure

```
Seriee/
├── .github/                      # CI, CodeQL, releases, issue/PR templates, Dependabot
├── app/
│   ├── build.gradle.kts          # config, dependencies, signing, R8, baseline profile
│   └── src/
│       ├── main/
│       │   ├── res/values/       # English strings + changelog entries
│       │   ├── res/values-in/    # Indonesian strings
│       │   └── java/com/seriee/app/
│       │       ├── MainActivity.kt · SerieeViewModel.kt
│       │       ├── data/         # models, Room store, history, insights, metadata, import, posters, secrets
│       │       ├── debug/        # log ring buffer, crash capture, bug-report zip
│       │       ├── reminder/     # scheduler, receiver, boot re-arm
│       │       ├── widget/       # 13 home-screen widget providers
│       │       └── ui/           # screens, sheets, look & feel, theme studio, onboarding, design system
│       └── test/                 # JVM (incl. Robolectric) unit tests
├── macrobenchmark/               # baseline-profile generator (:app:generateBaselineProfile)
├── gradle/wrapper/               # checked-in wrapper
├── docs/ARCHITECTURE.md          # this document
├── docs/RELEASING.md             # maintainer release and repository guide
├── CHANGELOG.md · CONTRIBUTING.md · CODE_OF_CONDUCT.md
├── SECURITY.md · PRIVACY.md · THIRD_PARTY_NOTICES.md
└── LICENSE · NOTICE · metadata.json
```

---

## Data, storage & backup

| Data | Location |
|---|---|
| Library and watch history | Room database `seriee.db` (`media_items` + `watch_history` tables; each title's full JSON payload plus indexed status/type/pinned/updated columns) |
| Theme settings (mode/style, accent, gradient, per-token colours, Neo/Metro/Cyber accents), background tuning, view mode, language, onboarding flag, streak, display size, start tab, immersion switches | DataStore file `datastore/settings.preferences_pb` (typed preferences; migrated once from the legacy `seriee` SharedPreferences file, still read through the same synchronous facade) |
| Theme background image | `filesDir/theme/background-<timestamp>.jpg` (downscaled copy) |
| TMDB / OMDb keys, AniList token | DataStore file `datastore/secrets.preferences_pb`, AES-GCM encrypted under a Keystore-held key (plaintext fallback with in-app warning if the Keystore is unavailable; excluded from system backup) |
| Uploaded posters | `filesDir/posters/` (`posters/<id>_<timestamp>.<ext>`), EXIF-stripped and downscaled at import |
| Remote posters | URLs loaded and cached by Coil, only from known metadata CDNs or hosts you entered yourself |
| Logs, bug reports, shared exports, restore staging | App cache directory (never backed up, system-purgeable) |

Backups are JSON (version 4) containing items, streak history, and the capped watch history (newest 500 events, 365-day retention). Older formats — a bare array, version 1–3 objects, or objects without streak/history fields — are still accepted, and imports are validated defensively. **Merge** unions watch history and de-duplicates exact events; **replace** uses the file's history (or keeps the current one when the file has no history field). A **full (.zip) backup** additionally embeds local poster files, the theme background image, and a `theme_preset.txt` entry so the theme itself restores on a fresh install; a plain JSON backup stores poster/theme paths only, so re-upload covers or pick the photo again after a JSON-only restore. CSV and PDF exports are one-way snapshots for spreadsheets/print, not restores. API keys are deliberately never exported.

Uninstalling removes private storage; export a backup first. Android Auto Backup is enabled (`android:allowBackup="true"`) but should not replace an explicit export.

---

## Metadata sources & API keys

Configure keys via the settings (gear) menu → **API keys**. Keys stay on-device and are excluded from exports and Android system backups.

| Source | Key | Adds |
|---|---|---|
| **AniList** (GraphQL) | No (OAuth token only for optional progress sync) | Anime titles, covers, genres, episode counts, air schedule, Discover feed |
| **TVmaze** | No | Western TV details and exact next-episode airtimes |
| **TMDB** | Yes — [themoviedb.org](https://www.themoviedb.org/settings/api) | Movie/TV metadata and streaming-provider links (watch-provider region follows the device region, `US` when unknown) |
| **OMDb** | Yes — free at [omdbapi.com](https://www.omdbapi.com/apikey.aspx) | IMDb-backed movies/series (1,000 requests/day free) |

Search tolerates partial failures; if every source fails, the app falls back to manual entry.

> **Privacy:** metadata queries send only the typed title to the selected providers; library data stays on-device. See [PRIVACY](../PRIVACY.md). **Attribution:** TMDB requires the in-app notice, and watch-provider data must credit JustWatch — see [THIRD_PARTY_NOTICES](../THIRD_PARTY_NOTICES.md) before publishing a fork.
