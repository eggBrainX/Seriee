# Seriee — agent instructions

Native Android watch-progress tracker (Kotlin, Jetpack Compose, Material 3, local-first, Apache-2.0). User-facing docs: `README.md`. Technical reference: `docs/ARCHITECTURE.md`. Release process: `docs/RELEASING.md`. Branch rules: `docs/GIT-WORKFLOW.md`. This file only carries what an agent would otherwise get wrong.

## Commands

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug   # full local gate (CI runs the same)
./gradlew testDebugUnitTest --tests "*SettingsMigrationTest*"   # single test class
./gradlew :app:cleanTestDebugUnitTest testDebugUnitTest        # force re-execution (build cache otherwise reports UP-TO-DATE)
./gradlew assembleRelease                              # signed only if keystore.properties exists at repo root; otherwise unsigned
./gradlew :app:generateBaselineProfile                 # regenerate baseline profile (API 33+ device/emulator)
./gradlew updateLintBaseline                           # regenerate app/lint-baseline.xml (see Lint below)
```

- JDK 17 required. On this machine the default `java` may be a JRE without `javac` — pin `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64` if Gradle toolchain resolution fails.
- `gradle.properties` is tuned for 8 GB machines (2 GB heap, max 2 workers, in-process Kotlin). On this 7.5 GB box a combined lint+test daemon run gets OOM-killed: run tasks sequentially with `--no-daemon -Dorg.gradle.workers.max=1 -Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8"`.
- `generateBaselineProfile` uninstalls the app on the target device first — never run it against a phone whose Seriee data you care about without a backup, and expect a signature-mismatch failure if a differently-signed build is installed.

## Toolchain (verified against build files)

AGP 9.5.3, Gradle wrapper 9.6.0, Kotlin 2.4.21, compileSdk 37.2 (`compileSdkMinor = 2`), targetSdk 36, minSdk 26, Compose BOM 2026.12.00. Room 2.8.5 via KSP, Coil 2.7.0, DataStore Preferences 1.3.0, kotlinx-serialization-json 1.13.0, coroutines 1.8.1 (declared explicitly — do not rely on transitivity).

- AGP 9 has built-in Kotlin: **do not re-add** `org.jetbrains.kotlin.android` (the build fails with its own message). Compose compiler + serialization plugins stay, version-aligned with Kotlin.
- Version single source of truth: `versionCode`/`versionName` in `app/build.gradle.kts` (exposed via `BuildConfig`). Never hardcode versions elsewhere; bump only for releases (see `docs/RELEASING.md`).
- `security-crypto` remains a dependency only to *read* the legacy encrypted secrets store during migration. Its removal is a deliberate future step, not a cleanup drive-by.

## Architecture pointers

- Entry: `MainActivity` (reads saved locale via `SettingsStore` before create) → `ui/SerieeApp.kt` + `ui/SerieeShellCoordinator.kt` → `SerieeViewModel` → feature holders under `feature/{settings,backup,discover,progress,detail,library}` → `data/SerieeRepository`.
- `SerieeViewModel` is now a documented composition root: holders own feature state/logic; the VM keeps the shared core (items/history snapshots, load lifecycle, commit/merge saves, streak fields, maintenance, quarantine recovery, update check) and delegates with the original signatures. Screens keep taking one `SerieeViewModel` — don't churn screen signatures to pass holders around.
- The repository API is **synchronous on purpose** (widgets and main-thread readers; see `SerieeDatabase`). `SettingsStore`/`SecretStore` preserve that with in-memory snapshot facades over DataStore. Don't convert call sites to suspend/Flow casually.
- Screens own `rememberSaveable` state (filters, scroll, drafts). Rotation/process-death restoration is a tested feature — check the existing tests before hoisting or unsaving screen state.

## Data invariants (breaking these loses user data)

- Backup files and Room row payloads share one JSON encoder — keep formats byte-compatible; old backups must import, new backups must restore on the previous release where they did before. `org.json` is now **persistence-only** (`SerieeRepository`, `ThemePreset`, `JsonDepth`, `UntrustedInput`); network JSON is typed kotlinx DTOs via `NetworkJson.decodeNetworkJson`/`decodeNetworkJsonList` (depth cap before decode; 16 MiB bounded reads in `readBoundedText`).
- Watch history records only explicit watch actions (+/− steppers, episode jumps): never backfill from edits, imports, or restores. Caps: newest 500 events, 365-day retention.
- Damaged stored payloads decode strictly per-entry and are quarantined (`seriee_data_corrupt_backup`) — never silently wipe the library. Wrong-typed preference values degrade to defaults via `safeGet*`; preserve that contract in any storage change.
- Secrets (TMDB/OMDb keys, AniList token): never export, log, commit, or include in backups. `keystore.properties` and `*.keystore` are gitignored — fresh worktrees don't have them (copy from the main checkout for signed builds). Secrets DataStore file is excluded in both backup-rule files; settings DataStore is backed up like the old `seriee` prefs were.

## Testing quirks

- ~750 JVM/Robolectric tests in `app/src/test/` (118 files); no `androidTest` — the only instrumentation module is `:macrobenchmark`.
- Robolectric sandboxes share statics and real files across test methods/classes with the same `@Config`: DataStore files and the `SettingsStore`/`SecretStore` singletons persist where shadowed `SharedPreferences` reset. Tests seeding the legacy `seriee` file rely on re-merge-on-`get()`; when changing storage, clear the facade (`SettingsStore.get(context).prefs.edit().clear().commit()`) in test setup, not just the legacy file.
- Test-task results are build-cached aggressively — use `:app:cleanTestDebugUnitTest` when you need proof tests actually re-ran.

## Generated files — don't hand-edit

- `app/src/release/generated/baselineProfiles/baseline-prof.txt` — device-generated (regenerate via the command above); `app/src/main/baseline-prof.txt` is the hand-authored wildcard profile that ships beside it.
- `app/lint-baseline.xml` — captured pre-existing issues (incl. 41 `LocalContextGetResourceValueCall` errors). Fix new lint properly; baseline only genuinely pre-existing debt, and say so in the PR. Regenerate with `updateLintBaseline` after intentional fixes.
- `app/proguard-rules.pro`: never disable minification to work around R8 — add a targeted, commented rule instead.

## CI and branches

- Workflows trigger on `main` **and** `dev` (push + PR): `Lint, test, and build` (name is branch-protection-required — don't rename), `Dependency review` (PRs), CodeQL (weekly + PRs). Releases: `v*` tag → two-job `build-apk.yml` (unprivileged build, manually-approved signing).
- Topic branches `feature|fix|docs|ci/<short-name>` → PR into `dev` (squash merges, PR number in subject); `dev` promotes to `main` by merge commit. Keep `dev` fast-forward-synced with `main` instead of letting it go stale. `ci/*` branches merge to `main` after maintainer review (see `docs/GIT-WORKFLOW.md`).
- DCO sign-off required: `git commit -s`. Conventional prefixes (`feat:`, `fix:`, `docs:`, `ci:`, `chore:`, `refactor:`).
- Every user-visible string exists in both `res/values/strings.xml` and `res/values-in/strings.xml`. User-visible changes also update `changelog_*` strings (both languages) and `CHANGELOG.md` in the same PR. Adding a source/library means updating `THIRD_PARTY_NOTICES.md` + About credits; never remove TMDB/JustWatch attribution.

## Privacy pointers

Permissions and data flows live in `PRIVACY.md` (canonical — update it there, not here). Exports must never contain API keys or library-adjacent secrets; bug reports contain logs + device info only, never library data.
