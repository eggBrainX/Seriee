# Privacy Policy

**Last updated: 16 November 2026**

Seriee is a local-first Android app. There is no Seriee account, server, ads, or
analytics, and the project does not receive your data.

## What is stored on your device

- Your library (titles, progress, ratings, tags, descriptions, poster URLs or
  local poster files, streaming links, and episode file references).
- Your watch history: a compact log of episode timestamps recorded when you
  advance or jump episodes.
- App settings (theme, custom colours, background image copy, view mode,
  language, Neo-Brutalism tone) and streak history.
- Optional TMDB and OMDb API keys that you enter yourself.

This data is stored in the app's private storage using `SharedPreferences` and
local files. It is not uploaded to the project.

## Network requests

When you use **Fetch metadata**, the title you type (and nothing else) is sent to
the providers you have enabled:

| Provider | When | Data sent |
|---|---|---|
| AniList | Always | Search title |
| TVmaze | Always | Search title |
| TMDB (optional key) | When a key is configured | Search title, your key, region code |
| OMDb (optional key) | When a key is configured | Search title, IMDb ID, your key |

The selected provider returns metadata and poster URLs. Poster images are then
loaded from the provider's image CDN. Requests use HTTPS; cleartext HTTP is
blocked by the app. Each provider has its own privacy policy and terms.

### Collection import

- **AniList import** sends the username you type to `graphql.anilist.co` and
  reads the public anime list in pages. No OAuth token is requested, and the
  username is not stored after the import.
- **MyAnimeList import** reads the `.xml` or `.xml.gz` file you choose directly
  on your device. The file and its contents are never uploaded.

No other network requests are made. Opening a streaming link or an external
video player hands the URL to the app you choose.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Posters, metadata, Discover, AniList import/sync, update check, streaming links |
| `POST_NOTIFICATIONS` | Release reminders (Android 13+) |
| `SCHEDULE_EXACT_ALARM` | Exact reminder timing |
| `VIBRATE`, `WAKE_LOCK` | Vibration and wake-up for reminders |
| `RECEIVE_BOOT_COMPLETED` | Re-arm reminders and widget refresh after reboot or app update |

`POST_NOTIFICATIONS` is asked once, after the splash, welcome slides, and
What's New dialog finish; a denial is not re-asked on every launch. Exact
alarms cannot be forced; without them reminders fall back to inexact
delivery, which may arrive slightly late. The optional app lock uses the
system biometric prompt (fingerprint/face or device credential) — no
separate runtime permission.

The app does not request location, contacts, camera, microphone, or broad
storage access. Files you pick are accessed through Android's system picker.

## Backups

- **Exported JSON backups** are created only when you ask for them and stay
  wherever you save them. They include your library, streak, and watch history,
  but not API keys.
- **Android Auto Backup / device transfer** may include your library, watch
  history, and settings, but the API-key preferences file is explicitly
  excluded. You can disable system backup in Android settings.

## Bug reports

**Report Bug** (overflow menu) creates a zip containing the in-app log buffer
and basic device details (app version, Android version, device model, locale,
log count). It never includes your library, watch history, API keys, or
background image. The zip is written to app storage and handed to the system
share sheet only when you choose where to send it.

## Children

The app is not directed at children and collects no personal data.

## Removing your data

Uninstalling the app removes its private storage. Export a backup first if you
want to keep it. Local poster files and the Theme Studio background image are
also removed. You can delete watch history at any time from **Insights → Clear
history**; this does not affect your library, progress, or streak.

## Changes

Material changes to this policy will be noted in `CHANGELOG.md` and in the
release notes.

## Contact

Open an issue at <https://github.com/eggBrainX/Seriee/issues> or use the
repository's Security tab for private reports.
