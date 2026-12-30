# Privacy Policy

**Last updated: 30 December 2026**

Seriee is a local-first Android app. There is no Seriee account, server, ads, or
analytics, and the project does not receive your data.

## What is stored on your device

- Your library (titles, progress, ratings, tags, descriptions, poster URLs or
  local poster files, streaming links, and episode file references).
- Your watch history: a compact log of episode timestamps recorded when you
  advance or jump episodes.
- App settings (theme, custom colours, background image copy, view mode,
  language, Neo-Brutalism tone) and streak history.
- Optional TMDB and OMDb API keys that you enter yourself, an
  optional AniList access token if you connect AniList sync, and your
  own Trakt Client ID plus Simkl Client ID and access token if you use
  those imports.

This data is stored in the app's private storage: the library and watch

history in a local Room database, settings in DataStore preferences, and
poster/background images as local files. API keys, the AniList token,
and the Trakt/Simkl credentials are kept in a separate encrypted store
(AES-GCM with an Android Keystore key) that is excluded from backups.
Nothing is uploaded to the project.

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
  reads the public anime list in pages. The username is not stored after
  the import. Separately, if you choose to connect **AniList sync**, you
  paste an AniList access token that Seriee stores in the encrypted
  secret store and sends only to `graphql.anilist.co` as a Bearer token
  to push your progress/status/score for linked titles.
- **MyAnimeList import** reads the `.xml` or `.xml.gz` file you choose directly
  on your device. The file and its contents are never uploaded.
- **Trakt import** sends the public username you type and your own
  Trakt Client ID to `api.trakt.tv` and reads the public watched,
  watchlist, and ratings lists. The username is not persisted to disk.
  No Trakt account is connected and nothing is written back.
- **Simkl import** sends your own Simkl Client ID and access token to
  `api.simkl.com` and reads your lists once, when you tap import.
  Nothing is synced back, and there is no background polling.

### AI assistant (optional, off by default, your own key)

If you enable the assistant and save an API key for Gemini, OpenAI,
Claude, OpenRouter or a custom OpenAI-compatible endpoint, your chat
message, recent chat turns and any media you attach are sent to that
provider. A compact library snapshot (title, type, status, rating,
progress, tags), the screen context and your remembered preferences
are included only while "Share library snapshot" is on; episode
notes, file paths, poster URLs and the key itself are never sent as
content. Keys are stored per provider in the encrypted secret store,
endpoints must be HTTPS (plain HTTP only for a loopback local model),
and redirects are refused so a key cannot be bounced to another host.
Scheduled checks send their text to the provider when they run in the
background and notify you; they never apply changes without your
approval. Voice commands are transcribed by your device's speech
recognizer, which may be an external service — Seriee itself does not
request the microphone permission. AI audit history, remembered
preferences and scheduled checks are kept on this device only,
excluded from Android Auto Backup and device transfer, and can be
cleared in the assistant.

Other requests the app itself makes:

- **Discover** asks AniList for trending/seasonal titles (no account data).
- **Airing refresh** looks up the AniList/TVMaze IDs of titles already in
  your library to update next-episode dates.
- **Update check** asks GitHub (`api.github.com`) whether a newer Seriee
  release exists; no library data is sent.

Opening a streaming link or an external video player hands the URL to the
app you choose.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Posters, metadata, Discover, AniList/Trakt/Simkl import and AniList sync, update check, streaming links |
| `POST_NOTIFICATIONS` | Release reminders (Android 13+) |
| `SCHEDULE_EXACT_ALARM` | Exact reminder timing |
| `VIBRATE` | Vibration for reminders |
| `RECEIVE_BOOT_COMPLETED` | Re-arm reminders and widget refresh after reboot or app update |

`POST_NOTIFICATIONS` is asked once, after the splash, welcome slides, and
What's New dialog finish; a denial is not re-asked on every launch. Exact
alarms cannot be forced; without them reminders fall back to inexact
delivery, which may arrive slightly late. The optional app lock uses the
system biometric prompt (fingerprint/face or device credential) — no
separate runtime permission.

The app does not request location, contacts, or broad storage access.
Camera is requested only for the theme QR scanner, and the microphone
is never requested directly (voice input uses the system speech
recognizer, which handles its own permission). Files you pick are accessed through Android's system picker.

## Backups

- **Exported backups** are created only when you ask for them and stay
  wherever you save them. They include your library, streak, and watch
  history, but not API keys, the AniList token, or the Trakt/Simkl
  credentials.
- **Automatic backup** (optional, off unless you enable it and pick a
  folder) periodically writes the same backup JSON into the folder you
  chose via Android's system picker.
- **Android Auto Backup / device transfer** may include your library, watch
  history, and settings, but the secret store (API keys, AniList token,
  Trakt/Simkl credentials),
  debug logs, device-local trust settings (approved poster hosts,
  app-lock flag) and AI audit/memory/scheduled data are explicitly
  excluded. You can disable system backup
  in Android settings.

## Bug reports

**Report Bug** (overflow menu) creates a zip containing the in-app log buffer
and basic device details (app version, Android version, device model, locale,
log count). Log entries are sanitized before storage: absolute file paths,
URL query strings, and credential-looking values are redacted. It never
includes your library, watch history, API keys, or background image. The zip is written to app storage and handed to the system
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

## Deep links and shares

Web pages and other apps can open Seriee's `seriee://quick-add` link or share
text/images to Seriee. This only pre-fills the add form (or queues poster OCR)
for your confirmation; it never adds, changes, or sends anything by itself,
and it is deferred while the app lock is on.
