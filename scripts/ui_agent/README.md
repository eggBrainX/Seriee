# Seriee UI agent harness (scripts/ui_agent)

Python CLI + instrumentation runner for repeatable UI checks against the Seriee Android app. The harness is designed to be **non-destructive**: it targets the dedicated `uiTest` build variant, whose application id is **`com.seriee.app.uitest`** (its instrumentation APK is `com.seriee.app.uitest.test`); **production data is never touched**. Do not point this harness at a production install/user data.

## Bootstrap (from repo/worktree root)

```bash
python3 -m venv .venv-ui
.venv-ui/bin/pip install -r scripts/ui_agent/requirements.txt
```

Use the venv interpreter for all agent commands, e.g. `.venv-ui/bin/python -m scripts.ui_agent ...`.

## Prerequisites

- Android SDK / `adb` on `PATH`.
- A connected device or emulator with USB debugging enabled.
- The app (and test APKs as built by Gradle) installed appropriately for instrumentation runs. Set `ANDROID_SERIAL` if more than one device is attached (example: `ANDROID_SERIAL=992f872`).
- Device language/locale should be compatible with case text expectations where noted (many cases match visible English strings).

## Commands

Run from the repository/worktree root:

- **Doctor** (environment/device checks):  
  `ANDROID_SERIAL=... .venv-ui/bin/python -m scripts.ui_agent doctor`
- **List cases** (catalog):  
  `.venv-ui/bin/python -m scripts.ui_agent list`  
  Optional: `--json` / filtering as supported by the CLI (see `--help`).
- **Dump UI tree / accessibility snapshot** (debugging):  
  `.venv-ui/bin/python -m scripts.ui_agent dump`
- **Find nodes** by selector/text/desc patterns (debugging):  
  `.venv-ui/bin/python -m scripts.ui_agent find "<query>"`
- **Tap** a target (debugging/assist):  
  `.venv-ui/bin/python -m scripts.ui_agent tap ...` (see `--help` for exact arguments)
- **Run a single case** by id:  
  `.venv-ui/bin/python -m scripts.ui_agent case <case-id>`
- **Run all / filtered cases** (agent/orchestrated run):  
  `.venv-ui/bin/python -m scripts.ui_agent all [--only TAG] [--allow-network] [--run-id ID]`
  - `--only TAG`: restrict to cases tagged with `TAG` (e.g. `full`, `smoke`). Combine with other flags as implemented.
  - `--allow-network`: required to execute network/opt-in network cases (see below). Without it, network cases are not executed.
  - `--run-id ID`: labels artifacts under `artifacts/ui-agent/<run-id>/...` (see Artifact layout).
- **Collect** results/artifacts into the expected layout (post-processing / aggregation as implemented):  
  `.venv-ui/bin/python -m scripts.ui_agent collect [--run-id ID]`

For full flags, use: `.venv-ui/bin/python -m scripts.ui_agent --help` and subcommand `--help`.

## Exit codes

Behavior follows the CLI implementation (see `scripts.ui_agent` source). In general:

- **`0`**: command completed successfully (all requested cases/checks passed, or a read-only command succeeded).
- **Non-zero**: failure (device/ADB issues, missing venv/deps, case failures, invalid arguments, or orchestration errors). Inspect stdout/stderr and artifacts under `artifacts/ui-agent/<run-id>/` when a run id is used.

If you need precise exit-code semantics for CI, rely on the current `__main__`/command implementations in `scripts/ui_agent`.

## Artifact layout

Runs typically write under:

- `artifacts/ui-agent/<run-id>/agent/` — agent-side logs, JSON summaries, and per-case outputs produced by the Python harness.
- `artifacts/ui-agent/<run-id>/instrumentation/` — outputs copied/collected from instrumentation runs (e.g. device-side results pulled after `connectedUiTestAndroidTest`), including failure screenshots when captured.

Exact filenames depend on the runner; treat the two directories above as the canonical layout referenced by Task 10 verification.

## ADB fallback

If normal device communication fails, the harness may use an **ADB fallback** path (direct `adb` calls) for certain operations (for example dumping UI or driving input when the primary channel is unavailable). When this happens, commands may be slower or more fragile across OEM skins. Prefer a stable `adb` version, a single attached device (`ANDROID_SERIAL`), and re-run `doctor` if behavior is inconsistent.

## Manual and opt-in cases (reasons)

The catalog (`app/src/androidTest/assets/case-catalog.json`) marks some cases as not fully automated. **Do not expect these to pass unattended**; they require human verification unless stated otherwise.

### `manual` (and often `picker`/`boundary`) — verify manually

- **`backup.export`** (full, manual, picker, boundary; default disabled): Manual — CreateDocument (export) picker flow is device/UI-version specific and not reliably automated in current harness; requires manual verification of export to `SerieeUITest` folder.
- **`backup.import_merge`** (full, manual, picker, seeded; default disabled): Manual — OpenDocument picker flow to select staged file in `SerieeUITest` requires system UI automation; merge/replace choice depends on dialog state. Verify manually.
- **`backup.import_replace`** (full, manual, picker, seeded; default disabled): Manual — OpenDocument picker flow to select staged file in `SerieeUITest` requires system UI automation; verify replace behavior manually.
- **`import.mal_xml`** (full, manual, picker, fixture; default disabled): Manual — MAL XML import picker/flow not fully mapped in this pass; verify manually if needed.
- **`themes.appearance`** (manual, smoke; default disabled): Manual — Theme/appearance controls navigation varies by UI; verify manually.
- **`themes.style_variants`** (full, manual; default disabled): Manual — Style variant selection requires navigating theme menu; verify manually.
- **`themes.theme_studio_basics`** (full, manual; default disabled): Manual — Theme Studio flow is interactive and stateful; verify manually.
- **`language.switch`** (full, manual; default disabled): Manual — Language switch changes locale and may require app restart; verify manually.
- **`about.changelog`** (manual, smoke; default disabled): Manual — Opening overflow menu and Changelog dialog flow depends on menu trigger (icon/content-desc) not yet standardized in catalog steps.
- **`about.report_bug`** (boundary, full, manual; default disabled): Manual — Report bug opens system share sheet; assert up to share sheet only.
- **`share_card.modes`** (boundary, full, manual; default disabled): Manual — Share card modes open share sheet; assert up to share sheet only.
- **`pdf.export`** (full, manual, picker, boundary; default disabled): Manual — PDF export uses CreateDocument picker; not reliably automated in current harness.

### `opt-in` (may also be `manual`/special) — explicit opt-in only

- **`discover.search`** (full; default enabled): Navigation and the Discover/Trending/This Season chrome are automated; the AniList result list itself requires network and is verified manually (results may be empty or slow on a device without AniList access).
- **`import.anilist_username`** (network, opt-in; default disabled): Opt-in/network — fetches from AniList by username (requires network). Not run by default; only execute when explicitly intended with `--allow-network`. **Production data is never touched.**
- **`applock.enable_disable`** (opt-in, manual, biometric; default disabled): Manual/opt-in — biometric prompt success and lock enable/disable cannot be reliably automated by this harness; requires manual verification.
- **`applock.prompt_on_resume`** (opt-in, manual, biometric; default disabled): Manual/opt-in — biometric prompt/resume unlock behavior cannot be reliably automated by this harness; requires manual verification.
- **`widget.add_and_refresh`** (opt-in, manual, launcher; default disabled): Manual/opt-in — launcher widget placement and refresh cannot be verified by this instrumentation harness; requires manual verification. After merging `main`, the app ships additional widget types/providers (e.g. AiringToday, Backlog, CatchUp, ContinueWatching, Countdown, MiniCalendar, OnThisDay, PosterWall, QuickActions, RandomPick, WeeklyGoal, WeeklyStats) under `app/src/main/java/com/seriee/app/widget/` — verify each manually on a real launcher (add, resize if supported, refresh, tap actions) until automated coverage is added.

## Safety

- **Production data is never touched.** Use only the test build/app id `com.seriee.app.uitest` and dedicated test flows as designed. Do not run these procedures against a production profile you care about.

## Instrumentation suite (Gradle)

Run from the worktree root with the Java 17 toolchain:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  ./gradlew connectedUiTestAndroidTest -PuiRunId=<run-id>
```

Filter to specific classes with the standard runner argument:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  ./gradlew connectedUiTestAndroidTest -PuiRunId=<run-id> \
  -Pandroid.testInstrumentationRunnerArguments.class=com.seriee.app.uitest.FrameworkSmokeUiTest
```

Results: `app/build/reports/androidTests/connected/uiTest/index.html` and
`app/build/outputs/androidTest-results/connected/uiTest/`. Failure screenshots and
window hierarchies are written on-device under
`/sdcard/Android/data/com.seriee.app.uitest/files/ui-agent/<run-id>/`.

### Clean-state rules (important)

- The instrumentation process runs **inside** `com.seriee.app.uitest`. Never run
  `pm clear com.seriee.app.uitest` or `am force-stop com.seriee.app.uitest` from a
  test: both kill the runner and surface as `Process crashed`.
- `SerieeUiTest.setUp` clears the `seriee`/`seriee_secrets` preferences in-process,
  then starts `MainActivity` with `FLAG_ACTIVITY_CLEAR_TASK`. That gives every test
  a fresh data set and a fresh navigation stack without killing the process.
- `seedFixture(...)` relaunches the activity the same way, so seeded prefs take
  effect without `force-stop`. Fixture JSON lives in the test APK's assets
  (`app/src/androidTest/assets/fixtures/`) and is read from
  `InstrumentationRegistry.getInstrumentation().context.assets`.
- Gradle installs/uninstalls the test APKs around each `connectedUiTestAndroidTest`
  run, so a Gradle run starts from a clean app install.

### MIUI/Xiaomi install prompt

On MIUI, `INSTALL_FAILED_USER_RESTRICTED: Install canceled by user` means the
system "Install via USB" confirmation timed out or was denied. Retry the install
(or `connectedUiTestAndroidTest`) with the device unlocked; accept the prompt and
tick "Remember my choice". This is a device-side confirmation, not a test failure.

