# 120 Hz refresh-rate capability — design

**Date:** 2026-12-04 · **Status:** Approved · **Approach picked:** (1) Request 120 Hz + hold the 8.3 ms frame budget

## Intent & why

Add **120 Hz capability** and make scroll/swipe **smooth at 120 Hz on 120 Hz panels**, not just request the mode. Smoothness at 120 Hz needs per-frame work under ~8.3 ms. We already removed per-frame recomposition on the pager (`perf/pager-smoothness`); this feature *requests* a 120 Hz display mode and *reduces per-frame drawing* so the budget can be met. On 60 Hz panels nothing changes (no-op).

## Goals

- **G1** Request a 120 Hz display mode on devices that support it (`Window.preferredRefreshRate` + `preferredDisplayModeId`, version-gated, `Build.VERSION` ≥ supported; minSdk 26, targetSdk 36). `Surface.setFrameRate` (API 30+) applies to app-rendered `Surface`s (e.g. `SurfaceView`), not Compose's app-window `Surface`, and app-window 120 Hz is requested via window attributes; `Surface.setFrameRate(120f, FRAME_RATE_COMPATIBILITY_DEFAULT)` (API 30+, `runCatching`, app-rendered `Surface` only) is issued best-effort on a `SurfaceView` holder when a valid `Surface` exists — no-op on Compose app-window. Advisory — the system/panel/thermals may decline.
- **G2** Keep per-frame work < ~8.3 ms during scroll/swipe. Build on existing pager work; reduce drawing cost (below).
- **G3** Verify on the connected **120 Hz Android-16** device that the system grants 120 Hz and frame time fits 8.3 ms, measured with `dumpsys gfxinfo` / `dumpsys display`. (System peak may be 60; raise for testing.)
- **G4** No-op + no crash on 60 Hz / API < 30 devices.

## Non-goals / anti-goals

- **NG1** Guaranteeing 120 Hz — the system can always refuse. "Capability + request + don't slow it down."
- **NG2** A user-facing 60/90/120 setting (approach 3, deferred).
- **NG3** Claiming 120 Hz on the **60 Hz Android-10 target** (Infinix X680) — it can never show 120; must not regress it.
- **NG4** Hitting 8.3 ms in the 100-item pathological stress; target smooth normal scrolling + no regression under stress.

## Constraints

- Compose (BOM 2025.xx), `minSdk 26`, `targetSdk 36`, `compileSdk 36`. Refresh APIs versioned (`preferredRefreshRate` 24+, `Surface.setFrameRate` 30+, `setFrameRate` 31+, `preferredDisplayModeId` 23+). Runtime `Build.VERSION` checks.
- Original perf target is a **60 Hz Android-10 phone**; 120 Hz is strictly additive there.
- **My measurements:** at 100 items, p50 ~7–24 ms, p99 ~57–97 ms → **not yet inside 8.3 ms**. Requesting 120 Hz alone can *increase* jank; G2 is mandatory, sequenced after G1.
- Connected device supports 120/90/60 (`supportedModes`, `supportedRefreshRates`) but currently runs 60 (`mActiveModeId=3`, peak 60).

## Approaches considered

1. **Request 120 Hz + hold 8.3 ms budget (PICKED).** Request mode + cut per-frame work. Meets goal (b). More work, only provable on a 120 Hz panel.
2. Request mode only. Cheap; can't hold budget → likely *more* jank. Rejected.
3. Request mode + user 60/90/120 setting. Higher scope; deferred (NG2).

## Design

**Request the mode** (app-level, no-op fallback):
- In `MainActivity.onCreate`, after `setContentView`, apply `window.attributes.preferredRefreshRate = 120f` (and restore 0 on unsupported). Request app-window 120 Hz via `Window.attributes.preferredRefreshRate` + `preferredDisplayModeId`. `Surface.setFrameRate(120f, FRAME_RATE_COMPATIBILITY_DEFAULT)` (API 30+) only applies to an app-rendered `Surface`, not Compose's app window; issued best-effort on a `SurfaceView` holder when a valid `Surface` exists — no-op on app-window. Optionally pick a `Display.Mode` with `refreshRate >= 120` via `windowManager.defaultDisplay.supportedModes` → `window.attributes.preferredDisplayModeId`.
- Re-request on `onResume` (mode resets across lifecycle). Don't fight the system; ignore refusal.

**Reduce per-frame work** (sequence after G1), re-measuring 8.3 ms budget each step. Candidates found in code:
- **`Poster` Coil `crossfade(280)`** (`Components.kt`): a 280 ms crossfade forces per-frame alpha redraws; at 120 Hz that's ~34 frames/image. Cap or disable crossfade while scrolling / lower duration.
- **`metroTurnstile`** (`MetroTheme.kt`): full-page 3D `rotationY` + alpha on pager; layer cost. Make optional / skip while fast-scrolling.
- **`liquidGlass` / `SerieeBackground` / `staggeredEntrance`** (`DesignSystem.kt`): drawing cost; verify not per-frame.
- Keep constant insets + draw-phase `graphicsLayer`; `remember`/`derivedStateOf`; `key`s. Confirm no new per-frame recomposition at 120 Hz.

**Verification** (this device, then no-regression on 60 Hz): `adb shell settings put system peak_refresh_rate 120`, request mode, `dumpsys display` shows active 120, `dumpsys gfxinfo` 8-swipe frame time p90 < ~8.3 ms, `missed vsync` unchanged, `lintDebug testDebugUnitTest assembleDebug` green. Honest note if 8.3 ms can't be met.

## What's left to the builder

Branch naming, exact API calls, which effects to gate, whether to expose a flag; how far to chase G2. Keep changes minimal and reversible; don't claim 120 Hz without `dumpsys` evidence.

## Relationship to current work

Builds on `perf/pager-smoothness` (pager per-frame reduction + black-bar `tallerBy`). Not yet committed; this feature stacks on it.
