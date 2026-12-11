package com.seriee.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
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
        startActivityAndWait()
        // Library journey: the poster grid is the heaviest scroll surface
        // (Coil decode, card composition, lazy-grid machinery), so profile
        // opening it and flinging through it, not just cold start. Every
        // step is best-effort: on an empty library the tab still opens and
        // the swipes scroll the empty state, which is harmless.
        runCatching {
            val libraryTab = device.wait(
                Until.findObject(By.desc("Library")),
                3_000
            ) ?: device.wait(Until.findObject(By.text("Library")), 1_000)
            libraryTab?.click()
            device.waitForIdle()
            val width = device.displayWidth
            val height = device.displayHeight
            repeat(4) {
                device.swipe(
                    width / 2, (height * 0.75).toInt(),
                    width / 2, (height * 0.30).toInt(),
                    12
                )
                device.waitForIdle()
            }
            repeat(2) {
                device.swipe(
                    width / 2, (height * 0.30).toInt(),
                    width / 2, (height * 0.75).toInt(),
                    12
                )
                device.waitForIdle()
            }
        }
    }
}
