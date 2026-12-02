package com.seriee.app.uitest

import android.Manifest
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Before
import java.io.File

abstract class SerieeUiTest {
    protected lateinit var device: UiDevice

    private val targetContext get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val targetPackage get() = targetContext.packageName
    private val mainComponent get() = "$targetPackage/com.seriee.app.MainActivity"

    private var origWindowAnimScale: String? = null
    private var origTransitionAnimScale: String? = null
    private var origAnimatorDurationScale: String? = null

    protected open val autoDismissOnboarding: Boolean = true

    protected val runId: String by lazy {
        val args = InstrumentationRegistry.getArguments()
        args.getString("uiRunId")
            ?: System.getProperty("uiRunId")
            ?: ("run_" + System.currentTimeMillis())
    }

    protected fun seedFixture(name: String?) {
        if (FixtureSeeder.seed(name)) {
            relaunchApp()
        }
    }

    @Before
    open fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)

        // Read and set animation scales
        origWindowAnimScale = device.executeShellCommand("settings get global window_animation_scale").trim()
        origTransitionAnimScale = device.executeShellCommand("settings get global transition_animation_scale").trim()
        origAnimatorDurationScale = device.executeShellCommand("settings get global animator_duration_scale").trim()
        device.executeShellCommand("settings put global window_animation_scale 0")
        device.executeShellCommand("settings put global transition_animation_scale 0")
        device.executeShellCommand("settings put global animator_duration_scale 0")

        // Reset persisted app state without killing the process this
        // instrumentation runs in. `pm clear`/`am force-stop` would abort the
        // instrumentation run ("Process crashed"), so clear prefs in-process.
        resetAppState()

        // Grant permissions
        try {
            instrumentation.uiAutomation.grantRuntimePermission(
                targetPackage,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } catch (_: Throwable) {
            // ignore if not applicable
        }
        device.executeShellCommand("appops set $targetPackage SCHEDULE_EXACT_ALARM allow")

        seedFixture(null)

        // Launch app
        launchApp()

        // Dismiss onboarding if present (up to 7 taps: try Skip or tap Next repeatedly)
        if (autoDismissOnboarding) {
            dismissOnboardingIfPresent()
        }
        device.waitForIdle(1500)
    }

    private fun resetAppState() {
        // Seriee persists everything in the "seriee" preferences file
        // (see SerieeRepository); "seriee_secrets" holds API keys.
        for (name in listOf("seriee", "seriee_secrets")) {
            targetContext.getSharedPreferences(name, android.content.Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
    }

    private fun launchApp() {
        // Clear the task and start MainActivity fresh: reusing the existing
        // singleTop activity would keep whatever tab or dialog the previous
        // test left behind.
        device.executeShellCommand("am start -W -f 0x10008000 -n $mainComponent")
    }

    /** Restart MainActivity in the same process so seeded prefs are re-read. */
    private fun relaunchApp() {
        launchApp()
        if (autoDismissOnboarding) {
            dismissOnboardingIfPresent()
        }
        device.waitForIdle(1500)
    }

    private fun dismissOnboardingIfPresent() {
        // Cold starts on slower devices can take several seconds; wait for
        // either the main tabs or the onboarding controls instead of assuming
        // the first frame is already there.
        if (device.wait(Until.hasObject(By.desc("Progress")), 3000)) return
        repeat(10) {
            val skip = device.wait(Until.findObject(By.text("Skip")), 700)
            if (skip != null) {
                skip.click()
                device.wait(Until.hasObject(By.desc("Progress")), 5000)
                return
            }
            val next = device.wait(Until.findObject(By.text("Next")), 700)
            if (next != null) {
                next.click()
                device.waitForIdle(800)
            } else {
                // nothing to tap yet, wait and check
                device.waitForIdle(500)
            }
        }
    }

    @After
    open fun tearDown() {
        // Restore animation scales
        runCatching {
            if (origWindowAnimScale != null && origWindowAnimScale != "null") {
                device.executeShellCommand("settings put global window_animation_scale $origWindowAnimScale")
            }
            if (origTransitionAnimScale != null && origTransitionAnimScale != "null") {
                device.executeShellCommand("settings put global transition_animation_scale $origTransitionAnimScale")
            }
            if (origAnimatorDurationScale != null && origAnimatorDurationScale != "null") {
                device.executeShellCommand("settings put global animator_duration_scale $origAnimatorDurationScale")
            }
        }
        runCatching { device.pressHome() }
    }
}
