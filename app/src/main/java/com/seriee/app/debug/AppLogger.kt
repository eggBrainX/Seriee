package com.seriee.app.debug

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.seriee.app.R
import com.seriee.app.ShareFiles
import com.seriee.app.data.safeGetInt
import com.seriee.app.data.safeGetString
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

enum class LogLevel {
    INFO,
    WARN,
    ERROR,
    CRASH,
}

data class LogEntry(
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val stackTrace: String = "",
)

data class CrashReport(
    val timestampMs: Long,
    val threadName: String,
    val exceptionType: String,
    val message: String,
    val stackTrace: String,
    val consecutiveCount: Int = 1,
)

object AppLogger {
    private const val PREFS_NAME = "seriee_debug_logs"
    private const val KEY_LOGS = "logs_json"
    private const val KEY_PENDING_CRASH = "pending_crash_json"
    private const val KEY_CRASH_STREAK = "consecutive_crashes"
    private const val KEY_RELAUNCH_TIMES = "crash_relaunch_times"
    private const val MAX_ENTRIES = 150
    private const val MAX_STACK_CHARS = 6000
    private const val RELAUNCH_WINDOW_MS = 60_000L
    private const val MAX_RELAUNCHES_PER_WINDOW = 3
    private const val PERSIST_DEBOUNCE_MS = 1_000L

    private val lock = Any()
    private var appContext: Context? = null

    /**
     * Log writes happen on every i/w/e call, so the whole prefs blob is written on
     * a single background thread and coalesced instead of blocking the caller.
     */
    private val persistExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "seriee-log-persist").apply { isDaemon = true }
    }
    private val persistPending = AtomicBoolean(false)

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _pendingCrash = MutableStateFlow<CrashReport?>(null)
    val pendingCrash: StateFlow<CrashReport?> = _pendingCrash.asStateFlow()

    /**
     * Stored-log loading is deferred off the startup thread: parsing up
     * to [MAX_ENTRIES] JSON entries in Application.onCreate delayed the
     * first frame for a debug feature nobody is looking at yet. Entries
     * appended before the load lands are buffered in [pendingEntries]
     * and merged ahead of the stored ones; paths that must see the full
     * history synchronously (crash recording, export, clear) call
     * [ensureLogsLoadedLocked] first. The pending-crash report is one
     * small object and stays synchronous — the crash dialog after a
     * relaunch must not race it.
     */
    private var logsLoaded = false
    private val pendingEntries = mutableListOf<LogEntry>()

    fun init(context: Context) {
        val ctx = context.applicationContext
        synchronized(lock) {
            appContext = ctx
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedCrash = prefs.safeGetString(KEY_PENDING_CRASH, null)
            if (!savedCrash.isNullOrBlank()) {
                _pendingCrash.value = parseCrash(savedCrash)
            }
            // Re-init (process restart in production; tests re-init in
            // one process) re-reads the stored blob, deferred as above.
            logsLoaded = false
            persistExecutor.execute {
                synchronized(lock) { ensureLogsLoadedLocked() }
            }
        }
    }

    /** Loads the stored log blob once; caller must hold [lock]. */
    private fun ensureLogsLoadedLocked() {
        if (logsLoaded) return
        logsLoaded = true
        val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedLogs = prefs?.safeGetString(KEY_LOGS, null)
        val stored = if (savedLogs.isNullOrBlank()) emptyList() else parseLogs(savedLogs)
        if (pendingEntries.isNotEmpty() || stored.isNotEmpty()) {
            _logs.value = (pendingEntries + stored).take(MAX_ENTRIES)
        }
        val hadPending = pendingEntries.isNotEmpty()
        pendingEntries.clear()
        if (hadPending) schedulePersist()
    }

    fun coroutineExceptionHandler(tag: String): CoroutineExceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            recordCrash("$tag/coroutine", throwable, commitSync = false)
        }

    // Sanitize before logcat too, not only the stored copy (hunt9 L9).
    fun i(tag: String, message: String) {
        Log.i(tag, sanitizeForLog(message))
        append(LogLevel.INFO, tag, message, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        Log.w(tag, sanitizeForLog(message))
        append(LogLevel.WARN, tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        Log.e(tag, sanitizeForLog(message))
        append(LogLevel.ERROR, tag, message, throwable)
    }

    fun recordCrash(threadName: String, throwable: Throwable, commitSync: Boolean = false): CrashReport {
        val stack = stackTraceString(throwable)
        val type = throwable::class.java.simpleName.ifBlank { "Exception" }
        val msg = throwable.message?.takeIf { it.isNotBlank() }
            ?.let { sanitizeForLog(it) } ?: type
        Log.e("UncaughtException", "Crash on thread=$threadName: $msg")
        synchronized(lock) {
            // The crash entry is persisted over the stored blob below, so
            // the stored history must be in memory first or it is lost.
            ensureLogsLoadedLocked()
            val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val count = (prefs?.safeGetInt(KEY_CRASH_STREAK, 0) ?: 0) + 1
            val report = CrashReport(
                timestampMs = System.currentTimeMillis(),
                threadName = threadName,
                exceptionType = type,
                message = msg,
                stackTrace = stack,
                consecutiveCount = count,
            )
            val entry = LogEntry(
                timestampMs = report.timestampMs,
                level = LogLevel.CRASH,
                tag = "Crash[$threadName]",
                message = "$type: $msg",
                stackTrace = stack,
            )
            val next = (listOf(entry) + _logs.value).take(MAX_ENTRIES)
            _logs.value = next
            _pendingCrash.value = report
            // Persist the new streak before the (possibly asynchronous) log write
            // so the next crash sees the incremented counter.
            val editor = prefs?.edit()?.putInt(KEY_CRASH_STREAK, count)
            if (commitSync) editor?.commit() else editor?.apply()
            if (commitSync) persistNow(commit = true) else schedulePersist()
            return report
        }
    }

    fun dismissPendingCrash() {
        synchronized(lock) {
            _pendingCrash.value = null
            appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.remove(KEY_PENDING_CRASH)
                ?.putInt(KEY_CRASH_STREAK, 0)
                ?.commit()
        }
    }

    /**
     * Guards against a deterministic crash relaunching the app forever.
     * Returns false once [MAX_RELAUNCHES_PER_WINDOW] attempts happened inside
     * [RELAUNCH_WINDOW_MS], so the platform can take over with a force-close.
     */
    fun allowCrashRelaunch(now: Long = System.currentTimeMillis()): Boolean {
        synchronized(lock) {
            val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return true
            val recent = (prefs.safeGetString(KEY_RELAUNCH_TIMES, "") ?: "")
                .split(',')
                .mapNotNull { it.toLongOrNull() }
                .filter { now - it in 0..RELAUNCH_WINDOW_MS }
                .toMutableList()
            if (recent.size >= MAX_RELAUNCHES_PER_WINDOW) return false
            recent.add(now)
            prefs.edit().putString(KEY_RELAUNCH_TIMES, recent.joinToString(",")).apply()
            return true
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            // Mark loaded first so the deferred load cannot resurrect
            // the entries being cleared.
            ensureLogsLoadedLocked()
            _logs.value = emptyList()
            persistNow(commit = true)
        }
    }

    fun formatAllLogs(): String {
        synchronized(lock) { ensureLogsLoadedLocked() }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        // Oldest first so exported files read like a timeline.
        return _logs.value.asReversed().joinToString("\n\n") { entry ->
            buildString {
                append("[${fmt.format(Date(entry.timestampMs))}] ${entry.level.name}/${entry.tag}: ${entry.message}")
                if (entry.stackTrace.isNotBlank()) {
                    append('\n')
                    append(entry.stackTrace.trimEnd())
                }
            }
        }
    }

    /**
     * Share artifacts (log file, bug-report zip) are written under cacheDir so
     * Auto Backup / device transfer can never copy them off the device and the
     * system may purge them. Copies left under filesDir/logs by older versions
     * are removed; the log entries themselves live in excluded prefs.
     */
    private fun shareDir(context: Context): File {
        File(context.filesDir, "logs").deleteRecursively()
        return File(context.cacheDir, "logs").apply { mkdirs() }
    }

    fun writeShareableLogFile(context: Context): File? = runCatching {
        // cacheDir logs are never backed up; unique names keep an old grant
        // from re-reading a newer export (legacy filesDir/logs is removed by
        // shareDir, which also drops the pre-unique-names fixed file).
        val dir = shareDir(context)
        val file = ShareFiles.uniqueFile(dir, "seriee-debug-logs", "txt")
        val content = formatAllLogs().ifBlank { "No log entries recorded." }
        file.writeText(content, Charsets.UTF_8)
        file
    }.getOrNull()

    fun shareLogs(context: Context) {
        val file = writeShareableLogFile(context)
        if (file == null) {
            Toast.makeText(context, context.getString(R.string.debug_share_failed), Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.debug_share_title))
                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(com.seriee.app.shareChooser(intent, context.getString(R.string.debug_share_title)))
        }.onFailure { err ->
            e("AppLogger", "Failed to share log file", err)
            Toast.makeText(context, context.getString(R.string.debug_share_failed), Toast.LENGTH_SHORT).show()
        }
    }

    /** Device and app details attached to a bug report. Contains no library data. */
    private fun deviceInfo(context: Context): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
        return buildString {
            appendLine("Seriee bug report")
            appendLine("Generated: ${fmt.format(Date())}")
            appendLine("App version: ${com.seriee.app.BuildConfig.VERSION_NAME} (${com.seriee.app.BuildConfig.VERSION_CODE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Locale: ${Locale.getDefault().toLanguageTag()}")
            appendLine("Log entries: ${_logs.value.size}")
        }
    }

    /** Bundles the logs and device info into a single zip inside the share folder. */
    fun writeBugReportZip(context: Context): File? = runCatching {
        // Unique name (timestamp + random suffix) instead of deleting the
        // previous report: a recipient may still be reading it through the
        // earlier grant. ShareFiles prunes reports older than a day.
        val dir = shareDir(context)
        val file = ShareFiles.uniqueFile(dir, "seriee-bug-report", "zip")
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("device-info.txt"))
            zip.write(deviceInfo(context).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("logs.txt"))
            zip.write(formatAllLogs().ifBlank { "No log entries recorded." }.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        file
    }.getOrNull()

    /** Builds the bug report zip and opens the share sheet so it can be sent or attached to an issue. */
    fun shareBugReport(context: Context) {
        val file = writeBugReportZip(context)
        if (file == null) {
            Toast.makeText(context, context.getString(R.string.report_bug_failed), Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.report_bug_subject))
                putExtra(Intent.EXTRA_TEXT, context.getString(R.string.report_bug_body))
                clipData = ClipData.newUri(context.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(com.seriee.app.shareChooser(intent, context.getString(R.string.report_bug_subject)))
        }.onFailure { err ->
            e("AppLogger", "Failed to share bug report", err)
            Toast.makeText(context, context.getString(R.string.report_bug_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun append(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val stack = if (throwable != null) stackTraceString(throwable) else ""
        synchronized(lock) {
            val entry = LogEntry(
                timestampMs = System.currentTimeMillis(),
                level = level,
                tag = tag,
                // Same redaction as the stack trace: messages can embed
                // URLs/paths/credentials and end up in shared bug reports.
                message = sanitizeForLog(message),
                stackTrace = stack,
            )
            if (!logsLoaded) {
                // Stored history has not been parsed yet; buffer instead
                // of persisting over it. The deferred load merges these
                // ahead of the stored entries and then persists.
                pendingEntries.add(0, entry)
                while (pendingEntries.size > MAX_ENTRIES) {
                    pendingEntries.removeAt(pendingEntries.lastIndex)
                }
                return
            }
            val next = (listOf(entry) + _logs.value).take(MAX_ENTRIES)
            _logs.value = next
            schedulePersist()
        }
    }

    /** Serializes the latest in-memory state; caller must hold [lock] for a stable snapshot. */
    private fun persistNow(commit: Boolean) {
        val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        val editor = prefs.edit()
            .putString(KEY_LOGS, serializeLogs(_logs.value))
            .putInt(KEY_CRASH_STREAK, prefs.safeGetInt(KEY_CRASH_STREAK, 0))
        _pendingCrash.value?.let { editor.putString(KEY_PENDING_CRASH, serializeCrash(it)) }
        if (commit) editor.commit() else editor.apply()
    }

    /**
     * Coalesces writes: at most one pending task, which keeps re-reading the
     * latest snapshot until no new entries arrived while it was writing.
     * A short debounce window collapses a burst of log calls into one
     * whole-blob prefs write instead of one per entry; the crash path
     * bypasses this with a synchronous commit, so only ordinary info/warn
     * entries can be lost if the process dies inside the window.
     */
    private fun schedulePersist() {
        if (!persistPending.compareAndSet(false, true)) return
        persistExecutor.execute {
            try {
                Thread.sleep(PERSIST_DEBOUNCE_MS)
                while (true) {
                    persistPending.set(false)
                    synchronized(lock) { persistNow(commit = false) }
                    if (!persistPending.get()) break
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                persistPending.set(false)
            }
        }
    }

    fun stackTraceString(throwable: Throwable): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val raw = sanitizeForLog(sw.toString())
        return if (raw.length <= MAX_STACK_CHARS) raw else raw.take(MAX_STACK_CHARS) + "\n… (truncated)"
    }

    /**
     * Redacts device-specific details from text that may end up in a
     * user-shared bug report (#339): absolute filesystem paths, URL
     * query strings (which can carry API keys), and credential-looking
     * key=value pairs. Exception type and code locations survive, so
     * the report stays debuggable.
     */
    internal fun sanitizeForLog(text: String): String = text
        // Authorization / api-key headers and JSON fields (hunt9 L9).
        .replace(
            Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+"),
            "Bearer <redacted>"
        )
        .replace(
            Regex("(?i)\\b(authorization|x-api-key|api[-_]?key)\\s*[:=]\\s*[^\\s,;\"']+"),
            "$1=<redacted>"
        )
        .replace(
            Regex("\"((?i:api[_-]?key|access[_-]?token|token|password|secret))\"\\s*:\\s*\"[^\"]*\""),
            "\"$1\":\"<redacted>\""
        )
        .replace(Regex("content://[^\\s\"')]+"), "content://<redacted>")
        .replace(Regex("https?://[^\\s\"']+")) { match ->
            // Strip userinfo as well as query/fragment.
            val url = match.value.substringBefore('?').substringBefore('#')
            val schemeEnd = url.indexOf("://") + 3
            val authorityEnd = url.indexOf('/', schemeEnd)
                .let { if (it < 0) url.length else it }
            val at = url.lastIndexOf('@', authorityEnd)
            if (at >= schemeEnd) {
                url.substring(0, schemeEnd) + "<redacted>@" +
                    url.substring(at + 1)
            } else url
        }
        .replace(
            Regex("(?i)\\b(api[_-]?key|apikey|access[_-]?token|token|password|secret)=[^\\s&,;]+"),
            "$1=<redacted>"
        )
        .replace(
            Regex("(?<![\\w.])/(?:storage|data|sdcard|mnt|home|Users)/[^\\s:\"')]+"),
            "<path>"
        )

    private fun serializeLogs(entries: List<LogEntry>): String {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("ts", e.timestampMs)
                    put("lvl", e.level.name)
                    put("tag", e.tag)
                    put("msg", e.message)
                    if (e.stackTrace.isNotBlank()) put("st", e.stackTrace)
                }
            )
        }
        return arr.toString()
    }

    private fun parseLogs(raw: String): List<LogEntry> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val lvl = runCatching { LogLevel.valueOf(o.optString("lvl", "INFO")) }.getOrDefault(LogLevel.INFO)
            LogEntry(
                timestampMs = o.optLong("ts", 0L),
                level = lvl,
                tag = o.optString("tag", ""),
                // Entries stored before message sanitization are
                // redacted on load so they cannot leak via export.
                message = sanitizeForLog(o.optString("msg", "")),
                stackTrace = o.optString("st", ""),
            )
        }
    }.getOrDefault(emptyList())

    private fun serializeCrash(c: CrashReport): String = JSONObject().apply {
        put("ts", c.timestampMs)
        put("thread", c.threadName)
        put("type", c.exceptionType)
        put("msg", c.message)
        put("st", c.stackTrace)
        put("streak", c.consecutiveCount)
    }.toString()

    private fun parseCrash(raw: String): CrashReport? = runCatching {
        val o = JSONObject(raw)
        CrashReport(
            timestampMs = o.optLong("ts", System.currentTimeMillis()),
            threadName = o.optString("thread", "main"),
            exceptionType = o.optString("type", "Exception"),
            message = o.optString("msg", ""),
            stackTrace = o.optString("st", ""),
            consecutiveCount = o.optInt("streak", 1),
        )
    }.getOrNull()
}
