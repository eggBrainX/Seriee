# Tech-Stack Upgrade Program Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Modernize Seriee's aging toolchain and layers in five independently landable steps — explicit coroutines, AGP 9/SDK 37/current BOM, typed network serialization, god-file split, DataStore + Keystore secrets — without changing user-visible behavior or backup compatibility.

**Architecture:** Approach A from the spec (toolchain early). Each numbered phase is its own branch/PR from `dev` (per `docs/GIT-WORKFLOW.md`), lands green on lint + unit tests + debug build, and is independently revertible. Later phases build on the modern stack the toolchain phase establishes; interfaces that later phases depend on (`MetadataResult`, `SerieeRepository` API, `SecretStore` API) stay stable across phases.

**Tech Stack:** Kotlin 2.4.21, AGP 8.13.2 → 9.1+, Gradle wrapper 9.5.1, compileSdk 36 → 37 (targetSdk stays 36 in this program), Jetpack Compose BOM 2024.09.00 → current, Room 2.8.5 (KSP), Coil 2.7.0 (unchanged in this program), kotlinx-coroutines (new explicit dependency), kotlinx.serialization (Phase 3), DataStore Preferences (Phase 5).

**Spec:** `docs/superpowers/specs/2026-12-11-techstack-upgrade-design.md`

## Global Constraints

- One phase per PR from `dev`; no phase starts until the previous is merged and CI-green (`./gradlew lintDebug testDebugUnitTest assembleDebug`).
- Backup files written by old versions restore identically; files written by new versions restore on the previous release where they did before. No backup-format change in any phase.
- `targetSdk` stays **36** through Phase 2; raising it is a separate follow-up.
- Typed serialization (Phase 3) covers **network responses only**; Room payloads and backup files keep `org.json` byte-for-byte.
- No DI framework, no navigation library, no relational Room remodel, no Coil 3 jump in this program.
- Existing protections stay in every phase: HTTPS-only cleartext policy, 16 MiB network read cap, JSON depth cap, backup-exclusion rules for secrets.
- Baseline profile is regenerated and committed in Phase 2 (`app/src/main/baseline-prof.txt`); if no API 33+ device/emulator is available, the PR records that explicitly instead of skipping silently.
- Commit messages: concise Conventional Commits with DCO sign-off (`git commit -s`), per CONTRIBUTING.md.

## Review Focus

1. **Pre-migration installs on first launch** (Phases 2, 5): a user upgrading in place with existing SharedPreferences, EncryptedSharedPreferences secrets, and possibly a wrong-typed settings value must land on migrated/defaulted values — never a crash loop, blank library, or lost keys. Pinned by the Phase 5 migration test and Phase 2's in-place upgrade check.
2. **Malformed provider JSON** (Phase 3): missing/null fields, numeric-as-string, absent episode arrays must be tolerated exactly as today's `opt*` reads tolerate them, yielding partial results rather than failures. Pinned by ported parser fixture tests.
3. **Oversized or deeply-nested network payloads** (Phase 3): responses over the 16 MiB cap or past the depth cap — including gzip expansion — must be rejected at the transport layer before the typed parser sees them. Pinned by the existing `UntrustedInput` tests, which must keep passing unchanged.
4. **SDK 37 platform behavior** (Phase 2): a compile-only pass is not evidence; exact alarms, notifications, widgets, and the five-tab pager must be smoke-checked on a device/emulator. Pinned by the Phase 2 manual checklist recorded in the PR.
5. **Interrupted migration / process death** (Phases 4, 5): if the app is killed mid-migration or mid-rotation during the split, rerunning must be idempotent and form/scroll state restoration must behave as today. Pinned by existing rotation/restoration tests plus the Phase 5 rerun test.

---

## Phase 1: Explicit coroutines dependency

**Files:**
- Modify: `app/build.gradle.kts` (dependencies block, near line 144)

**Interfaces:**
- Consumes: lifecycle 2.8.6's transitive coroutines version (discovered in Step 1).
- Produces: a declared `kotlinx-coroutines-android` dependency matching the version already resolved transitively; no API change anywhere.

- [ ] **Step 1: Record the currently resolved transitive version**

Run: `./gradlew :app:dependencies --configuration debugRuntimeClasspath | grep -i coroutines`
Expected: a resolved `org.jetbrains.kotlinx:kotlinx-coroutines-android:<x.y.z>` line. Note `<x.y.z>` for Step 2. If none resolves, use the latest 1.x coroutines release compatible with Kotlin 2.4.21 and record the choice in the PR.

- [ ] **Step 2: Declare the dependency explicitly**

In `app/build.gradle.kts` dependencies, add `implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:<x.y.z>")` with the version from Step 1. No other file changes.

- [ ] **Step 3: Verify**

Run: `./gradlew lintDebug testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL; `git diff` touches only `app/build.gradle.kts` (plus `gradle.lockfile` only if the project uses one — it does not today).

- [ ] **Step 4: Commit**

```bash
git add app/build.gradle.kts
git commit -s -m "chore(build): declare coroutines dependency explicitly"
```

## Phase 2: Toolchain — AGP 9.1+, compileSdk 37, current Compose BOM

**Files:**
- Modify: `build.gradle.kts` (plugin versions), `app/build.gradle.kts` (compileSdk, BOM, lint block, baselineprofile), `macrobenchmark/build.gradle.kts` (compileSdk, plugin versions), `gradle/wrapper/gradle-wrapper.properties` (only if AGP 9 requires newer Gradle than 9.5.1)
- Modify: any `app/src/main/java/**` files only where the new BOM/AGP removes or changes an API (Step 3)
- Regenerate: `app/src/main/baseline-prof.txt`

**Interfaces:**
- Consumes: Phase 1 (green build on the old stack as the baseline).
- Produces: `compileSdk = 37` with `targetSdk` still **36**; current Compose BOM; the `LocalContextGetResourceValueCall` lint disable removed if the new BOM makes it pass; refreshed baseline profile. Unchanged: applicationId, versionCode/versionName, signing config, minSdk 26.

- [ ] **Step 1: Baseline capture on the old stack**

Run: `./gradlew lintDebug testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL. Record the green baseline in the PR description; every subsequent failure is attributable to this phase.

- [ ] **Step 2: Bump versions (build scripts only)**

In `build.gradle.kts`: AGP (`com.android.application`, `com.android.test`) to the latest 9.1+ patch per AGP release notes; baselineprofile plugin to the version AGP 9 requires; keep Kotlin/Kotlin-Compose at 2.4.21 and KSP aligned with Room per the KSP/Room compatibility matrix (record chosen versions in the PR). In `app/build.gradle.kts` and `macrobenchmark/build.gradle.kts`: `compileSdk = 37`, leave `targetSdk = 36` untouched; Compose BOM to the latest current release. Apply AGP 9's documented build-script breaking changes (e.g. built-in Kotlin Android plugin adjustments) exactly as its migration guide prescribes.
Expected after this step: configuration reaches compilation; source errors are collected for Step 3, not fixed inline here.

- [ ] **Step 3: Fix compile/lint breakage minimally**

Run: `./gradlew lintDebug testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL. Fix only what the new AGP/BOM removed or changed, behavior-preserving; if the `LocalContextGetResourceValueCall` lint disable is now unnecessary, delete it and confirm lint still passes. **Stop-and-replan trigger (from spec):** if fixes require changes beyond build scripts and removed/renamed Compose APIs — e.g. SDK 37 behavior-driven code changes — stop, record the list in the PR, and re-plan Phase 2 before continuing.

- [ ] **Step 4: Regenerate the baseline profile**

Run (API 33+ device/emulator connected, app uninstalled): `./gradlew :app:generateBaselineProfile`
Expected: `app/src/main/baseline-prof.txt` updated and committed with this phase. If no suitable device/emulator exists, state that in the PR and leave regeneration as an explicit follow-up task — do not skip silently.

- [ ] **Step 5: Verify**

Run: `./gradlew lintDebug testDebugUnitTest assembleDebug assembleRelease`
Expected: BUILD SUCCESSFUL (release may be unsigned without `keystore.properties`; it must still compile and minify).
Manual smoke on device/emulator, recorded in the PR: five-tab pager swipe + tab taps; one title per theme style renders; widgets refresh after lock/unlock; a test reminder fires via Test Alarm Now. Also verify an in-place upgrade from the previous install keeps the library (Review Focus #1/#4).

- [ ] **Step 6: Commit**

```bash
git add build.gradle.kts app/build.gradle.kts macrobenchmark/build.gradle.kts gradle/wrapper/gradle-wrapper.properties app/src/main/baseline-prof.txt app/src/main/java
git commit -s -m "chore(build): upgrade AGP 9.1, compileSdk 37, current Compose BOM"
```

## Phase 3: Typed serialization for network JSON

**Files:**
- Modify: `build.gradle.kts` (serialization plugin), `app/build.gradle.kts` (serialization dependency)
- Create: `app/src/main/java/com/seriee/app/data/NetworkJson.kt` (shared `Json` config + DTOs for the small clients)
- Modify: `app/src/main/java/com/seriee/app/data/MetadataRepository.kt`, `app/src/main/java/com/seriee/app/data/AniListListClient.kt`, `app/src/main/java/com/seriee/app/data/AniListSyncClient.kt`, `app/src/main/java/com/seriee/app/data/AiringRefresher.kt`, `app/src/main/java/com/seriee/app/data/UpdateChecker.kt`
- Test: existing parser tests under `app/src/test/**` for these files (ported fixtures, same assertions)

**Interfaces:**
- Consumes: the existing HTTP helpers and their guards (`UntrustedInput` size cap, `JsonDepth` depth cap) — unchanged, still in front of parsing.
- Produces: identical public results — `MetadataResult` and the mapper functions (`parseAniListPage` et al. keep names/signatures or are replaced by same-named typed equivalents) — with `org.json` removed from network files only. `SerieeRepository.kt`, `ThemePreset.kt`, Room payloads, and backup code keep `org.json` untouched.

- [ ] **Step 1: Add the plugin and shared config**

Add the Kotlin serialization plugin (version aligned with Kotlin 2.4.21) and `kotlinx-serialization-json`. Create `NetworkJson.kt` exposing one `Json` instance: `ignoreUnknownKeys = true`, `isLenient = true`, `explicitNulls` and numeric coercion set to match current `opt*` tolerance observed in `MetadataRepository`. Record any tolerance the old code had that the config cannot express; those fields get explicit DTO defaults in Step 2.
Run: `./gradlew assembleDebug` — Expected: BUILD SUCCESSFUL (unused config warning acceptable at this step only).

- [ ] **Step 2: Migrate `MetadataRepository`**

Define `@Serializable` DTOs mirroring exactly the fields the current `opt*` reads consume for AniList, TVmaze, TMDB, and OMDb; replace the `org.json` parsing bodies with DTO decoding, keeping the mapping functions' outputs (`MetadataResult`) and partial-failure behavior (`runCatching` per source) identical. Port the existing JVM parser tests to the same JSON fixtures with the same assertions (Review Focus #2: include the existing missing-field/null cases).
Run: `./gradlew testDebugUnitTest` — Expected: PASS, including the oversized/depth guard tests unchanged (Review Focus #3).

- [ ] **Step 3: Migrate the remaining network clients**

Apply the same pattern to `AniListListClient`, `AniListSyncClient`, `AiringRefresher`, and `UpdateChecker`, reusing DTOs from `NetworkJson.kt` where shapes coincide. Keep every request construction (URLs, headers, token handling) byte-identical.
Run: `./gradlew lintDebug testDebugUnitTest assembleDebug` — Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Verify scope containment**

Run: `git diff --name-only origin/dev...HEAD` (or the Phase 3 merge base) and `grep -l "org.json" app/src/main/java/com/seriee/app/data/*.kt`
Expected: no persistence/backup file changed; `org.json` remains only in `SerieeRepository.kt`, `ThemePreset.kt`, `JsonDepth.kt`, `UntrustedInput.kt`.
Manual check with network: metadata search, Discover load, AniList import preview, update check.

- [ ] **Step 5: Commit**

```bash
git commit -s -m "refactor(data): parse network JSON with kotlinx.serialization"
```

## Phase 4: Split the god files by feature

**Files:**
- Modify: `app/src/main/java/com/seriee/app/SerieeViewModel.kt` (2,171 lines today)
- Modify: `app/src/main/java/com/seriee/app/ui/SerieeApp.kt` (1,900 lines today)
- Create: `app/src/main/java/com/seriee/app/feature/<area>/` state-holder files (exact areas from Step 1 inventory; expected: progress, library, detail, settings, backupimport, discover)
- Test: existing suite under `app/src/test/**` must pass unmodified except for import updates caused by moves

**Interfaces:**
- Consumes: `SerieeRepository`'s public API — unchanged in this phase.
- Produces: feature state holders over the repository; `SerieeViewModel` reduced to a thin delegating facade during the move, then deleted with call sites migrated to the holders. No UI behavior change.

- [ ] **Step 1: Inventory before moving anything**

Run: `grep -n "    fun \|    val \|    var " app/src/main/java/com/seriee/app/SerieeViewModel.kt` and the equivalent for `SerieeApp.kt` shell state (pager/tab/dialog state).
Expected: a written inventory in the PR mapping every member to exactly one feature area. Any member that fits two areas is split or assigned to the shared repository layer first — record the decision.

- [ ] **Step 2: Extract one feature holder at a time**

For each area from the inventory (order: settings, backup/import, discover, library, detail, progress — smallest blast radius first): create the holder, move its members verbatim, delegate from the facade.
After each area: Run `./gradlew testDebugUnitTest assembleDebug` — Expected: BUILD SUCCESSFUL, tests PASS. Commit per area (`refactor(vm): extract <area> state holder`).

- [ ] **Step 3: Extract the `SerieeApp` shell coordinator**

Move pager/tab/add-button/dialog-hosting state out of `SerieeApp.kt` into a coordinator type the composable consumes; screens and sheets keep their current files and signatures.
Run: `./gradlew lintDebug testDebugUnitTest assembleDebug` — Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Migrate call sites and delete the facade**

Update UI call sites to the holders/coordinator; delete the delegating facade.
Run: `./gradlew lintDebug testDebugUnitTest assembleDebug` — Expected: BUILD SUCCESSFUL; `grep -c "" SerieeViewModel.kt SerieeApp.kt` shows both files materially smaller (record before/after in PR).

- [ ] **Step 5: Verify behavior preservation manually**

On device: episode +/− with Undo and progress lock; interrupted tab tap resync; rotation and process-death restoration of form/scroll state; widget +1 while app open (split-screen or overlay); backup restore merge/replace. Record results in the PR (Review Focus #5).

- [ ] **Step 6: Commit**

```bash
git commit -s -m "refactor(ui): split SerieeViewModel and SerieeApp by feature"
```

## Phase 5: DataStore settings + Keystore secrets

**Files:**
- Modify: `app/src/main/java/com/seriee/app/data/SerieeRepository.kt` (117 load/save functions over the `seriee` SharedPreferences file today)
- Modify: `app/src/main/java/com/seriee/app/data/SecretStore.kt` (existing API: `prefs(context, keys)`, `isPlaintextFallback(...)`, internal `migratePlaintextSecrets(...)`)
- Modify: `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`
- Create: `app/src/main/java/com/seriee/app/data/SettingsStore.kt` (DataStore-backed), migration object in the same file
- Test: `app/src/test/**/SettingsMigrationTest.kt` (create)

**Interfaces:**
- Consumes: `SerieeRepository`'s load/save signatures — unchanged for callers; `SecretStore`'s existing API — unchanged for callers (`SerieeViewModel` secret accessors keep working).
- Produces: settings persisted via DataStore Preferences; secrets stored as AES256-GCM ciphertext under a Keystore-held key; one-time idempotent migrations from both legacy stores. The plaintext-fallback behavior and its in-app warning are preserved.

- [ ] **Step 1: Inventory every persisted key**

Run: `grep -n "getSharedPreferences\|putString\|putBoolean\|putInt\|putLong" app/src/main/java/com/seriee/app/data/SerieeRepository.kt app/src/main/java/com/seriee/app/data/SecretStore.kt`
Expected: a complete key table in the PR (key, type, default, current wrong-type fallback behavior). No migration code before this table exists.

- [ ] **Step 2: Write the failing migration test**

Create `SettingsMigrationTest.kt` (Robolectric) seeding a legacy `seriee` SharedPreferences file — including one wrong-typed value and one absent key — running migration, and asserting: valid values preserved, wrong-typed value yields today's default, absent key yields default, rerunning migration is a no-op (Review Focus #1/#5).
Run: `./gradlew testDebugUnitTest --tests "*SettingsMigrationTest*"` — Expected: FAIL (migration does not exist yet).

- [ ] **Step 3: Implement DataStore settings + migration**

Add DataStore Preferences; implement `SettingsStore` with the repository's existing load/save semantics reimplemented over it; implement one-time migration from the legacy file behind a migrated-flag, deleting legacy keys only after successful write. Keep every `SerieeRepository` signature identical.
Run: `./gradlew testDebugUnitTest --tests "*SettingsMigrationTest*"` — Expected: PASS. Then full suite: `./gradlew testDebugUnitTest` PASS.

- [ ] **Step 4: Implement Keystore secrets + migration**

Reimplement `SecretStore` internals: AES256-GCM with a Keystore-held key over the same logical entries; on first access, decrypt values from the EncryptedSharedPreferences store, write ciphertext, then clear the old file. If Keystore is unavailable, keep today's plaintext fallback and `isPlaintextFallback` warning semantics exactly. Add/extend a Robolectric test: seeded legacy encrypted store (or its plaintext precursor, per current format) migrates without losing TMDB/OMDb/AniList values.
Run: `./gradlew testDebugUnitTest` — Expected: PASS.

- [ ] **Step 5: Update backup exclusions and verify**

Update `backup_rules.xml` and `data_extraction_rules.xml` so the new DataStore files for secrets carry the same exclusions as `seriee_secrets` today, and settings files match today's `seriee` treatment. Review the diff against the Step 1 key table.
Run: `./gradlew lintDebug testDebugUnitTest assembleDebug` — Expected: BUILD SUCCESSFUL.
Manual upgrade-in-place check: install previous release, change settings + save API keys, upgrade, relaunch — settings and keys intact or explicitly defaulted, no crash loop.

- [ ] **Step 6: Commit**

```bash
git commit -s -m "refactor(data): move settings to DataStore and secrets to Keystore AES-GCM"
```

---

## Self-review against the spec

- **Spec coverage:** Item 1 → Phase 1; Item 2 (AGP/compileSdk/BOM, lint disable, baseline profile, targetSdk call) → Phase 2; Item 3 (network-only serialization, transport guards kept, persistence untouched) → Phase 3; Item 4 (feature holders, facade-then-delete, behavior preservation, race-flow checks) → Phase 4; Item 5 (DataStore migration, Keystore AES256-GCM, fallback preserved, backup-rule updates, upgrade test) → Phase 5. Non-goals (no DI/nav/Room remodel/Coil 3/version bump) → Global Constraints. Stop-and-replan trigger → Phase 2 Step 3.
- **Step scan:** every step names an exact file/command/assertion or a concrete inventory deliverable; no step asks for unspecified "tests" without naming the suite or fixture source.
- **Type consistency:** `MetadataResult`, `SerieeRepository` signatures, and `SecretStore` API are held stable across phases by design; `NetworkJson` is introduced once (Phase 3 Step 1) and consumed thereafter.
- **Review Focus:** each of the five lines maps to a pinned test/check — #1 Phase 5 Step 2 + Phase 2 Step 5, #2 Phase 3 Step 2, #3 Phase 3 Step 2 (existing guard tests), #4 Phase 2 Step 5 checklist, #5 Phase 5 Step 2 rerun + Phase 4 Step 5.
- **Proportion:** phases 3–5 keep task-level detail with stable interfaces rather than transcribing code; exact patch versions are deliberately left to implementation-time compatibility matrices, per the spec's "left to the builder" section.
