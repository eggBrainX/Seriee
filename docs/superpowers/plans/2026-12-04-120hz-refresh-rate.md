# 120 Hz Refresh-Rate Capability Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Request a 120 Hz display mode on capable devices (no-op + safe elsewhere) and stop per-frame work that would defeat the ~8.3 ms 120 Hz budget.

**Architecture:** A pure `RefreshRate` helper picks the best refresh-rate request from `Display.supportedModes`; `MainActivity` applies it to `window.attributes.preferredRefreshRate` (and `Surface.setFrameRate` on API 30+) in `onCreate`/`onResume`, version-gated. Per-frame drawing cost is trimmed (shorter `Poster` crossfade) on top of the already-merged pager work. Everything verified against `dumpsys` + `gfxinfo` on the connected 120 Hz Android-16 device, with no regression on 60 Hz.

**Tech Stack:** Kotlin, Android `Window`/`Surface`/`Display`, Jetpack Compose, Coil; JUnit4 for the pure logic.

**Spec:** `docs/superpowers/specs/2026-12-04-120hz-refresh-rate-design.md`

## Global Constraints

- `minSdk 26`, `targetSdk 36`, `compileSdk 36`; Compose BOM 2025.xx.
- Refresh APIs version-gated at runtime (`Build.VERSION_CODES`: `preferredDisplayModeId` 23+, `preferredRefreshRate` 24+ (actually API 21; minSdk 26), `Surface.setFrameRate` 30+/31+).
- **Request, never guarantee 120 Hz; no-op + no crash on 60 Hz / low API.** System + panel + thermal may decline.
- **Must not regress the 60 Hz Android-10 target.** Additive only.
- Keep existing perf conventions (constant insets, draw-phase `graphicsLayer`, no per-frame recomposition, `remember`/`derivedStateOf`, `key`s). DCO sign-off `git commit -s`; update `CHANGELOG.md` `[Unreleased]`; user-facing strings in `values/` + `values-in/` (no new strings planned). `lintDebug testDebugUnitTest assembleDebug` green.
- Target 8.3 ms/frame during scroll; verify before claiming 120 Hz.

## Review Focus

- **API < 30 device:** `Surface.setFrameRate` must not be called; `preferredRefreshRate` no-op; nothing crashes. Test: `applyPreferredRefreshRate()` on low SDK does nothing / `selectRefreshRate` independent of SDK.
- **60 Hz-only panel:** `selectRefreshRate` returns `null`/no 120 request; no forced 120; unchanged behavior. Test: `selectRefreshRate(listOf(60f)) == null`.
- **No supported modes / empty list / null contentView:** safe no-op. Test: `selectRefreshRate(emptyList()) == null`.
- **Mixed modes incl. 120 + 90 + 60:** picks 120 (closest to target, preferring ≥ target). Test: `selectRefreshRate(listOf(60f,90f,120f), 120f) == 120f`.
- **Lifecycle reset:** `preferredRefreshRate` re-applied in `onResume` (system resets across lifecycle); no accumulation. Manual verification `dumpsys display` active mode after resume.

---

## Task 1: Pure refresh-rate selection helper (TDD)

**Files:**
- Create: `app/src/main/java/com/seriee/app/ui/RefreshRate.kt`
- Test: `app/src/test/java/com/seriee/app/ui/RefreshRateTest.kt`

**Interfaces:**
- Produces: `fun selectRefreshRate(supportedRefreshRates: List<Float>, targetHz: Float = 120f): Float?`
  - Returns the best rate to request: smallest supported rate `>= targetHz`; if none `>= targetHz`, returns `null` (don't request 120 on a slower panel). `null`/empty → `null`. Non-positive entries ignored.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.seriee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RefreshRateTest {
    @Test fun empty_returns_null() { assertNull(selectRefreshRate(emptyList())) }
    @Test fun sixty_only_returns_null() { assertNull(selectRefreshRate(listOf(60f))) }
    @Test fun picks_120() { assertEquals(120f, selectRefreshRate(listOf(60f, 90f, 120f))!!, 0f) }
    @Test fun picks_smallest_at_or_above_target() { assertEquals(120f, selectRefreshRate(listOf(144f, 120f, 60f))!!, 0f) }
    @Test fun ignores_non_positive() { assertNull(selectRefreshRate(listOf(0f, -5f, 60f))) }
    @Test fun custom_target() { assertEquals(90f, selectRefreshRate(listOf(60f, 90f, 120f), 90f)!!, 0f) }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests 'com.seriee.app.ui.RefreshRateTest'` (JAVA_HOME=JDK17). Expected: FAIL — `selectRefreshRate` unresolved.

- [ ] **Step 3: Implement `selectRefreshRate` in `app/src/main/java/com/seriee/app/ui/RefreshRate.kt`**

`supportedRefreshRates.filter { it > 0f && it >= targetHz }.minOrNull()`. Package `com.seriee.app.ui`.

- [ ] **Step 4: Run test to verify it passes**

Run: same as Step 2. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/seriee/app/ui/RefreshRate.kt app/src/test/java/com/seriee/app/ui/RefreshRateTest.kt
git commit -s -m "feat(ui): add selectRefreshRate for 120 Hz mode selection"
```

---

## Task 2: Apply preferred refresh rate in MainActivity

**Files:**
- Modify: `app/src/main/java/com/seriee/app/MainActivity.kt`
- Modify: `app/src/main/java/com/seriee/app/ui/RefreshRate.kt` (add `applyPreferredRefreshRate`)

**Interfaces:**
- Consumes: `selectRefreshRate` (Task 1).
- Produces: `fun android.app.Activity.applyPreferredRefreshRate(targetHz: Float = 120f)` — reads `windowManager.defaultDisplay.supportedModes`, picks `Display.Mode` with `refreshRate >= targetHz`, sets `window.attributes.preferredRefreshRate`, `preferredDisplayModeId` (API 23+); restores `0f`/`-1` when unsupported; wrapped in `runCatching`. (`Surface.setFrameRate`, API 30+, app-rendered `Surface` only: ALSO issued best-effort — version-gated `Build.VERSION.SDK_INT >= R`, inside `runCatching`, `FRAME_RATE_COMPATIBILITY_DEFAULT`, only when `window.decorView` is a `SurfaceView` whose `holder.surface` `isValid`; it cannot target Compose's app-window `Surface`, so it is a no-op there, and app-window 120 Hz is requested via `preferredRefreshRate`/`preferredDisplayModeId`. ruling ledgered.) (Exact wiring left to builder; keep pure selection in Task 1.)

- [ ] **Step 1: Apply in `onCreate`**

After `enableEdgeToEdge()`, call `runCatching { applyPreferredRefreshRate() }`. No compose change.

- [ ] **Step 2: Re-apply in `onResume`**

Override `onResume()`, `super.onResume()`, then `runCatching { applyPreferredRefreshRate() }`.

- [ ] **Step 3: Version-gate**

`>= Build.VERSION_CODES.M` (23) for `preferredDisplayModeId`. App-window 120 Hz requested via `preferredRefreshRate`. `Surface.setFrameRate` (`R`/30 gate, `runCatching`) issued best-effort on `SurfaceView.holder.surface` only if a valid app-rendered `Surface` exists; no-op on Compose app-window. minSdk 26 already covers `preferredRefreshRate`. Wrap all in `runCatching`. No-op when `selectRefreshRate` returns `null`.

- [ ] **Step 4: Build**

Run: `./gradlew assembleDebug` (JAVA_HOME=JDK17). Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/seriee/app/MainActivity.kt app/src/main/java/com/seriee/app/ui/RefreshRate.kt
git commit -s -m "feat(app): request 120 Hz refresh rate when supported"
```

---

## Task 3: Keep per-frame work under the 8.3 ms budget (no claim without measurement)

**Files:**
- Modify: `app/src/main/java/com/seriee/app/ui/Components.kt` (`Poster`, `crossfade(280)`)

**Interfaces:**
- Consumes: existing `Poster`. No new public API.

- [ ] **Step 1: Reduce `Poster` crossfade**

Lower `crossfade(280)` to a short `crossfade(120)` (or `crossfade(false)` while `isScrolling` if a scroll signal is cheaply available). Justify with a measurement in the commit message. (Weakest lever; only do it if gfxinfo shows per-frame image redraw hurting.)

- [ ] **Step 2: Re-measure (not optional)**

Rebuild release; on the connected 120 Hz device run 100-item scroll + 8-swipe tab benchmark; confirm p90 frame time < ~8.3 ms AND no regression vs pre-change; confirm `dumpsys display` active mode = 120 (`mActiveModeId=1`, `mActiveSfDisplayMode` fps=120) after `adb shell settings put system peak_refresh_rate 120`. **If 8.3 ms can't be met, say so; do not claim 120 Hz.**

- [ ] **Step 3: `lintDebug testDebugUnitTest assembleDebug` green**

Run full check. Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Changelog + commit**

Add `CHANGELOG.md` `[Unreleased]` entry; `git commit -s`. No new user-facing strings (none added).

---

## Self-Review notes

- **Spec coverage:** G1 request mode → Task 2; G2 8.3 ms → Task 3; G3 verify on 120 Hz device → Task 3 Step 2; G4 no-op/no-crash → Task 1 + Task 2 Step 3. NG1/2/3 respected.
- **Review Focus** items each have an owning test or verification.
- **Proportion:** plan is intentionally small; Task 3 is measurement-gated, not a guaranteed code change. If Task 3 Step 2 shows no benefit, ship Tasks 1–2 only and report honestly.
