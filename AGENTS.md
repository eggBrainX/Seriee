# AGENTS.md — rules for AI agents working on Seriee

Seriee is a native Android app (Kotlin, Jetpack Compose, Material 3), built with
the checked-in Gradle wrapper (JDK 17, Android SDK Platform 36). These rules are
binding for any agent (or agent-assisted contributor) making changes here.

## What you CAN do

- Run the project's own commands: `./gradlew assembleDebug`,
  `./gradlew testDebugUnitTest lintDebug`, and focused variants with `--tests`.
  If the default Gradle heap gets the daemon killed on this machine, use a
  smaller heap and one worker (`--max-workers=1 -Dorg.gradle.jvmargs="-Xmx1024m …"`)
  and say so in the PR; never change `gradle.properties` just to work around it.
- Write JVM tests as `*Test.kt` under `app/src/test/` for anything testable
  without a device, and follow red → green: watch the test fail first.
- Add or update user-visible strings in **both** `values/strings.xml` and
  `values-in/strings.xml`.
- Write docs only in `docs/development/` or `docs/releases/<version>.md`, and put
  PR images in `docs/development/images/`.
- Commit with Conventional Commit prefixes and DCO sign-off (`git commit -s`).
- Create focused branches and PRs; explain the change and the validation done.

## What you CANNOT do

- Never commit secrets or signing material: API keys, `.env`, `keystore.properties`,
  `*.keystore`, `*.jks`, `keys/` contents, `local.properties`.
- Never push to, force-push, or rewrite shared branches (`main`, `dev`, other
  people's PR branches) without an explicit instruction from the maintainer.
- Never alter or replace signing credentials during routine development.
- Never uninstall or wipe data on a connected device without asking; testing
  swaps must restore the original state.
- Never commit build outputs, generated APKs, caches or extracted assets.
- Never add feature folders or mockup directories under `docs/`.
- Never claim a check passed without running it in this session.

## Good behaviour

- Read `CONTRIBUTING.md`, `docs/development/ARCHITECTURE.md` and the surrounding
  code before changing anything; follow existing patterns and palette tokens.
- Keep changes focused: one purpose per commit and PR; both-locale strings with
  every user-visible change; changelog entries when the release process expects
  them.
- Verify before claiming: run the tests/lint you cite, report device-specific
  checks honestly as pending when no device is available.
- Comments explain *why*, not *what*; keep the single-ViewModel structure.
- Prefer pure, unit-testable helpers (season math, filters, parsers) over logic
  buried in Composables.

## Bad behaviour

- Writing code before a failing test, or "tests later".
- Saying "should pass" / "done" without fresh command output.
- Hard-coding version strings instead of reading `BuildConfig`.
- Disabling R8/minification to dodge a crash instead of adding a targeted
  ProGuard rule.
- Bypassing the theme palette with hard-coded colours.
- Papering over a flaky Gradle daemon by editing build config.
- Leaving a half-finished branch or a red test suite behind at the end of a task.
- Silent failures in the report: omitting a failing test or an unchecked device
  step.
