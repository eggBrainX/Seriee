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
        FixtureSeeder.seed(name)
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

        // Clear app data (best effort)
        device.executeShellCommand("pm clear com.seriee.app.uitest")

        // Grant permissions
        try {
            instrumentation.uiAutomation.grantRuntimePermission(
                "com.seriee.app.uitest",
                Manifest.permission.POST_NOTIFICATIONS
            )
        } catch (_: Throwable) {
            // ignore if not applicable
        }
        device.executeShellCommand("appops set com.seriee.app.uitest SCHEDULE_EXACT_ALARM allow")

        seedFixture(null)

        // Launch app
        device.executeShellCommand("monkey -p com.seriee.app.uitest -c android.intent.category.LAUNCHER 1")

        // Dismiss onboarding if present (up to 7 taps: try Skip or tap Next repeatedly)
        if (autoDismissOnboarding) {
            dismissOnboardingIfPresent()
        }
        device.waitForIdle(1500)
    }

    private fun dismissOnboardingIfPresent() {
        repeat(7) {
            // If main tabs are visible, we're done
            if (device.wait(Until.hasObject(By.desc("Progress")), 800) != null) return
            val skip = device.findObject(By.text("Skip"))
            if (skip != null) {
                skip.click()
                device.waitForIdle(1000)
                return
            }
            val next = device.findObject(By.text("Next"))
            if (next != null) {
                next.click()
                device.waitForIdle(800)
            } else {
                // nothing to tap, wait and check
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
