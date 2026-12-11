# Tech-stack upgrade program — design

**Date:** 2026-12-11
**Status:** Draft for approval

## Intent and why

Seriee's stack choices (native Kotlin/Compose, small dependency surface, Room
hybrid storage, pure-Kotlin rule layer) are sound, but the toolchain and a few
layers have aged into risk:

- Coroutines are imported in ~25 files but only arrive transitively via lifecycle.
- The Compose BOM is pinned to `2024.09.00` because Compose 1.10+ requires
  AGP 9.1 + compileSdk 37; the project meanwhile runs Kotlin 2.4.21 / Gradle
  9.5.1 on AGP 8.13.2 — a mixed-age toolchain with a lint check disabled as a
  consequence.
- `SerieeViewModel` (2,171 lines) and `SerieeApp` (1,900 lines) are god files
  where every feature lands; recent race/desync fixes are symptoms.
- Network JSON is hand-parsed with untyped `org.json` (854-line
  `MetadataRepository`), producing a steady stream of edge-case bundles.
- Settings live in `SharedPreferences` JSON values; secrets in
  EncryptedSharedPreferences (`security-crypto 1.1.0`).

The chosen order (**Approach A: toolchain early**, picked over
refactors-first and spike-first alternatives) isolates the big-bang toolchain
risk first, then builds each later step once on the modern stack. Items land
one at a time, each as its own PR (branch from `dev` per CONTRIBUTING.md),
green on `./gradlew lintDebug testDebugUnitTest assembleDebug`.

## Goals

1. Explicit coroutines dependency; no transitive-only direct usage.
2. AGP 9.1+, compileSdk 37, current Compose BOM; remove the lint disable the
   old BOM forced; baseline profile regenerated for the new stack.
3. Network JSON parsed with typed kotlinx.serialization; persistence/backup
   JSON byte-compatible and unchanged in this program.
4. `SerieeViewModel` / `SerieeApp` split by feature with behavior preserved.
5. Settings on DataStore Preferences; secrets Keystore-encrypted (AES256-GCM)
   with one-time migration from EncryptedSharedPreferences.

## Non-goals and anti-goals

- No backup-format change, no user-data loss, no library/progress semantics
  change in any step. Anti-goal: a step that "works on the emulator" but
  migrates real user data wrongly.
- No DI framework, no navigation library, no relational Room remodel.
- No Coil 3 jump bundled into the toolchain step (separate follow-up).
- No `targetSdk` behavior jump bundled with compileSdk 37 (see below).
- No app version bump inside the program; versioning stays with releases.

## Constraints

- Existing protections stay: HTTPS-only, network size caps, JSON depth caps,
  encrypted/excluded secret storage, Auto Backup exclusion rules.
- Backup files written by old versions must restore identically; files written
  by new versions must restore on the previous release where they did before.
- Each step independently revertible (its own PR/commit).

## Item 1 — Explicit coroutines dependency (hygiene, first)

- Add a direct `kotlinx-coroutines-android` dependency at a version aligned
  with lifecycle 2.8.6's transitive one; no behavior change.
- Verify: `grep` shows no other undeclared direct coroutines usage; full
  lint/test/debug build green.

## Item 2 — Toolchain: AGP 9.1+, SDK 37, current Compose BOM

- Upgrade AGP to the latest 9.1+ (exact patch chosen at implementation time
  from AGP release notes), `compileSdk = 37`, Compose BOM to the latest
  current release (Compose 1.10+ line), and align Kotlin Compose compiler,
  KSP, Room, and the baselineprofile plugin versions per their compatibility
  matrices. Gradle wrapper stays 9.5.1 unless AGP 9 requires newer.
- **Builder's call:** keep `targetSdk = 36` in this step. compileSdk 37 is
  forced by Compose; raising targetSdk changes runtime behavior and gets its
  own follow-up after device testing, so regressions stay attributable.
- Handle AGP 9 breaking changes in build scripts (the implementation records
  each forced change); remove the `LocalContextGetResourceValueCall` lint
  disable if the new BOM makes it unnecessary.
- Regenerate the baseline profile (`:app:generateBaselineProfile`, API 33+
  device/emulator) and commit `app/src/main/baseline-prof.txt` in this step.
- Verify: lint/test/debug + release assembly; manual smoke on device —
  five-tab pager, every theme style renders, widgets refresh, reminders fire.

## Item 3 — Typed serialization for network JSON

- Scope is **network responses only**: `MetadataRepository` (AniList, TVmaze,
  TMDB, OMDb), `AniListListClient`, `AniListSyncClient`, `AiringRefresher`,
  `UpdateChecker`. Add the kotlinx.serialization plugin + `Json` configured
  to tolerate what the current `opt*` code tolerates (`ignoreUnknownKeys`,
  lenient defaults, explicit nullability per field).
- Keep the existing HTTP-layer guards (16 MiB read cap, depth cap) in front
  of the typed parser; they are transport protections, not parser details.
- Persistence/backup JSON in Room payloads and backup files stays `org.json`
  in this program to protect byte-compatibility; migrating it is a later,
  separate decision.
- Verify: existing parser tests pass against the same JSON fixtures;
  metadata search, Discover, AniList import/sync, airing refresh, and update
  check exercised end-to-end (emulator/device with network).

## Item 4 — Split the god files by feature

- Split `SerieeViewModel` (2,171 lines) into feature state holders
  (Progress, Library, Detail/tracking, Settings/themes, Backup/import,
  Discover/Calendar) over the existing `SerieeRepository`; split
  `SerieeApp`'s shell state (pager/tab handling, dialog hosting, add-button
  visibility) into a coordinator, leaving screens/sheets where they are.
- **Builder's call:** keep a thin delegating facade during the move so call
  sites compile throughout, then migrate call sites and delete the facade.
  Behavior-preserving: no repository API or UI change in this step.
- Verify: full test suite unchanged and green; manual pass over the flows
  the recent race fixes touched (widget +1 while app open, interrupted tab
  tap, rotation/process-death restoration).

## Item 5 — DataStore settings + Keystore secrets

- Move settings from `SharedPreferences` (`seriee`) to DataStore Preferences
  (separate files where backup-exclusion differs), with a one-time,
  idempotent migration on first launch preserving every current key and
  default — including today's wrong-typed-value fallback-to-default behavior.
- Replace EncryptedSharedPreferences in `SecretStore` with AES256-GCM values
  encrypted by a Keystore-held key, keeping the existing get/set API for
  TMDB/OMDb keys and the AniList token. One-time migration: decrypt old
  values, write new, wipe old file. If the Keystore is unavailable, keep the
  current plaintext-private-store fallback *with* the existing in-app
  warning; never lose keys.
- Update `data_extraction_rules` / `backup_rules` so the new secret/data
  files keep the same backup exclusions as today; add a test that the
  migrated values round-trip.
- Verify: upgrade-in-place test from a pre-migration install (old prefs →
  new stores, nothing lost); backup exclusion XML review; full suite green.

## Sequencing and landing

Order is fixed: 1 → 2 → 3 → 4 → 5 (Approach A). Each item is its own branch
and PR from `dev`; no item starts until the previous is merged and CI-green.
Item 2 is the only step expected to be large; if its spike-in-place (the
branch itself) reveals targetSdk/repository changes beyond build scripts,
stop and re-plan item 2 alone rather than absorbing them silently.

## What's left to the builder

- Exact patch versions (AGP 9.1+, BOM, coroutines, serialization, DataStore)
  following each library's compatibility matrix at implementation time.
- The concrete AGP 9 / SDK 37 breaking-change list from release notes.
- Device/emulator availability for baseline-profile generation and the
  item 2/3/5 manual checks; record what was and wasn't device-verified in
  each PR.
