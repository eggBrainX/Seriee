package com.seriee.app.uitest

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import java.io.File

object FixtureSeeder {
    private const val PREFS_NAME = "seriee"

    fun seed(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        // Fixtures live in the test APK's assets, not the app under test's.
        val assets = instrumentation.context.assets
        val assetName = if (name.endsWith(".json")) "fixtures/$name" else "fixtures/$name.json"
        val jsonText = try {
            assets.open(assetName).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            throw IllegalStateException("Fixture file not found: $assetName", e)
        }
        val json = JSONObject(jsonText)
        // Do not clear preferences here: setUp() already resets user data, and
        // wiping the whole file would also drop UI-state keys written during
        // this launch (onboarding_done / last_seen_version_code), causing the
        // welcome slides and "What's New" dialog to reappear after a reseed.
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = json.opt(k)
            when (v) {
                is String -> editor.putString(k, v)
                is Boolean -> editor.putBoolean(k, v)
                is Int -> editor.putInt(k, v)
                is Long -> editor.putLong(k, v)
                is Double -> editor.putFloat(k, v.toFloat())
                is Number -> editor.putString(k, v.toString())
                JSONObject.NULL -> { /* skip */ }
                null -> { /* skip */ }
                else -> editor.putString(k, v.toString())
            }
        }
        editor.apply()

        // Optionally write files if fixture declares "files" map: { "files": { "relative/path": "content..." } }
        if (json.has("files")) {
            val files = json.optJSONObject("files") ?: JSONObject()
            val iter = files.keys()
            while (iter.hasNext()) {
                val rel = iter.next()
                val content = files.optString(rel, "")
                val f = File(context.filesDir, rel)
                f.parentFile?.mkdirs()
                f.writeText(content)
            }
        }
        return true
    }
}
