package com.seriee.app.uitest

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import java.io.File

object FixtureSeeder {
    private const val PREFS_NAME = "seriee"

    fun seed(name: String?) {
        if (name.isNullOrBlank()) return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val assetName = if (name.endsWith(".json")) "fixtures/$name" else "fixtures/$name.json"
        val jsonText = try {
            context.assets.open(assetName).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            throw IllegalStateException("Fixture file not found: $assetName", e)
        }
        val json = JSONObject(jsonText)
        // Write shared prefs under "seriee"
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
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
    }
}
