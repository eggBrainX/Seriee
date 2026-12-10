package com.seriee.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regenerates `app/src/main/baseline-prof.txt` (issue #93).
 *
 * Run it on a connected API 33+ device or emulator:
 *
 * ```
 * ./gradlew :app:generateBaselineProfile
 * ```
 *
 * `saveInSrc = true` in `app/build.gradle.kts` writes the collected rules back
 * into `src/main`, so the refreshed profile is reviewed like any other source
 * file. Keep this journey aligned with the real cold start: every interaction
 * here becomes part of the shipped startup profile.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() = baselineProfileRule.collect(
        packageName = "com.seriee.app"
    ) {
        // First launch on a clean profile device: the Progress tab, the tab bar
        // and the empty state are the only screens, so one cold start captures
        // the whole startup journey. Add a journey step here when a new screen
        // starts appearing on launch.
        startActivityAndWait()
    }
}
