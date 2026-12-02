package com.seriee.app.uitest

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File

object UiDriver {
    private const val DEFAULT_TIMEOUT_MS = 5000L

    private fun device(): UiDevice =
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    fun findByText(text: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2? {
        val d = device()
        return d.wait(Until.findObject(By.text(text)), timeoutMs)
    }

    fun findByContentDesc(desc: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2? {
        val d = device()
        return d.wait(Until.findObject(By.desc(desc)), timeoutMs)
    }

    // by: "text" or "desc" (content-desc)
    fun waitForNode(by: String, value: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): UiObject2 {
        val node = when (by.lowercase()) {
            "text" -> findByText(value, timeoutMs)
            "desc", "contentdesc", "content-desc" -> findByContentDesc(value, timeoutMs)
            else -> throw IllegalArgumentException("Unsupported selector kind: $by (use 'text' or 'desc')")
        }
        return node ?: throw AssertionError("Node not found: $by=\"$value\" within ${timeoutMs}ms")
    }

    fun tap(node: UiObject2) {
        node.click()
    }

    fun swipe(from: UiObject2, to: UiObject2) {
        device().swipe(
            (from.visibleBounds.centerX()),
            (from.visibleBounds.centerY()),
            (to.visibleBounds.centerX()),
            (to.visibleBounds.centerY()),
            20
        )
    }

    fun inputText(node: UiObject2, text: String) {
        node.click()
        node.text = text
    }

    fun assertVisible(text: String) {
        // Try text first, then content-desc for flexibility
        val byText = findByText(text, DEFAULT_TIMEOUT_MS)
        if (byText != null) return
        val byDesc = findByContentDesc(text, DEFAULT_TIMEOUT_MS)
        if (byDesc != null) return
        val artifacts = dumpFailureArtifacts(text)
        throw AssertionError(
            "Expected visible node with text or content-desc: \"$text\"" +
                if (artifacts != null) " (debug dump: $artifacts)" else ""
        )
    }

    /** Screenshot + window hierarchy written next to other run artifacts. */
    fun dumpFailureArtifacts(tag: String): File? {
        val safe = tag.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        val runId = InstrumentationRegistry.getArguments().getString("uiRunId") ?: "unknown"
        val dir = File("/sdcard/Android/data/com.seriee.app.uitest/files/ui-agent/$runId")
        if (!dir.mkdirs() && !dir.isDirectory) return null
        val stamp = System.currentTimeMillis()
        val screenshot = File(dir, "fail_${safe}_$stamp.png")
        val hierarchy = File(dir, "fail_${safe}_$stamp.xml")
        runCatching { device().takeScreenshot(screenshot) }
        runCatching { device().dumpWindowHierarchy(hierarchy) }
        return dir
    }

    fun screenshot(tag: String): File {
        val d = device()
        val runId = System.getProperty("uiRunId") ?: "unknown"
        val dir = File("/sdcard/Android/data/com.seriee.app.uitest/files/ui-agent/$runId")
        dir.mkdirs()
        val out = File(dir, "${tag}_${System.currentTimeMillis()}.png")
        d.takeScreenshot(out)
        return out
    }
}
