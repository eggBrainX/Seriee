package com.seriee.app.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.io.path.Path

internal const val BACKUP_ENTRY_NAME = "backup.json"
internal const val THEME_EXTRAS_ENTRY_NAME = "theme_extras.json"

/**
 * The full theme snapshot (mode, style, Custom settings, accent choices) as a
 * [ThemePresetCodec] text code. Older app versions don't know this entry and
 * skip it under the unknown-entry budget, so new backups still restore there
 * (just without the theme); older backups simply have no such entry.
 */
internal const val THEME_PRESET_ENTRY_NAME = "theme_preset.txt"

/** Thrown for any archive that violates the backup format or extraction limits. */
internal class BackupArchiveException(message: String) : Exception(message)

/**
 * Limits applied while reading a full (.zip) backup. Export validates against
 * the same limits (see [planFullBackupExport]) so a backup Seriee writes is
 * always one its own restore accepts. The 200 MB total matches the restore
 * staging budget.
 */
internal data class BackupArchiveLimits(
    val maxEntries: Int = 1000,
    // Poster-library-shaped ceiling: bundled posters/theme images are
    // downscaled on import, so a legitimate full backup stays far below
    // this; the cap bounds how much a crafted archive can stage to disk.
    val maxTotalBytes: Long = 200L * 1024 * 1024,
    val maxBackupJsonBytes: Long = 64L * 1024 * 1024,
    val maxExtrasJsonBytes: Long = 1024L * 1024,
    val maxThemePresetBytes: Long = 64L * 1024,
    val maxRestoredFileBytes: Long = 50L * 1024 * 1024,
    val maxUnknownEntryBytes: Long = 1024L * 1024
)

/** Why a full-backup export was refused before anything was written. */
internal enum class BackupExportRefusal {
    BACKUP_JSON_TOO_LARGE,
    EXTRAS_TOO_LARGE,
    FILE_TOO_LARGE,
    TOTAL_TOO_LARGE,
    TOO_MANY_FILES,
    UNSAFE_FILE_NAME
}

/**
 * Thrown when an export would produce an archive restore would reject.
 * [detail] is a language-neutral identifier (file name or limit) the UI can
 * interpolate into a localized message.
 */
internal class BackupExportException(
    val refusal: BackupExportRefusal,
    val detail: String
) : Exception("Backup export refused: $refusal ($detail)")

internal data class PlannedBackupFile(
    val entryName: String,
    val file: File,
    val sizeBytes: Long
)

/**
 * Entries reserved for the JSON payloads beside the bundled files:
 * backup.json, theme_extras.json and the theme preset entry.
 */
private const val RESERVED_BACKUP_ENTRIES = 3

private val BACKUP_FILE_DIRS = listOf("posters", "theme")

/** Refuses a plain .json backup larger than restore would read back. */
internal fun validatePlainBackupExportSize(
    backupJsonBytes: Long,
    limits: BackupArchiveLimits = BackupArchiveLimits()
) {
    if (backupJsonBytes > limits.maxBackupJsonBytes) {
        throw BackupExportException(
            BackupExportRefusal.BACKUP_JSON_TOO_LARGE,
            BACKUP_ENTRY_NAME
        )
    }
}

/**
 * Validates a full-backup export against the restore limits before any bytes
 * reach the destination: entry count, per-file size, total decompressed size
 * (JSON payloads included) and the filename shape restore accepts. Returns
 * the bundled files to write, in deterministic order.
 */
internal data class BackupExportPlan(
    val files: List<PlannedBackupFile>,
    /** Local files left out (unsafe name / symlink / duplicate): the
     *  export proceeds without them instead of failing wholesale, and
     *  callers surface the count so "full" is never silently partial. */
    val skippedFileNames: List<String>
)

internal fun planFullBackupExport(
    filesDir: File,
    backupJsonBytes: Long,
    extrasJsonBytes: Long,
    limits: BackupArchiveLimits = BackupArchiveLimits(),
    themePresetBytes: Long = 0L
): List<PlannedBackupFile> =
    planFullBackupExportDetailed(filesDir, backupJsonBytes, extrasJsonBytes, limits, themePresetBytes).files

internal fun planFullBackupExportDetailed(
    filesDir: File,
    backupJsonBytes: Long,
    extrasJsonBytes: Long,
    limits: BackupArchiveLimits = BackupArchiveLimits(),
    themePresetBytes: Long = 0L
): BackupExportPlan {
    validatePlainBackupExportSize(backupJsonBytes, limits)
    if (extrasJsonBytes > limits.maxExtrasJsonBytes) {
        throw BackupExportException(
            BackupExportRefusal.EXTRAS_TOO_LARGE,
            THEME_EXTRAS_ENTRY_NAME
        )
    }
    // Theme preset counts toward the total (hunt9 M8): planning without
    // it let exports pass the plan and fail mid-write.
    var totalBytes = backupJsonBytes + extrasJsonBytes + themePresetBytes
    if (totalBytes > limits.maxTotalBytes) {
        throw BackupExportException(
            BackupExportRefusal.TOTAL_TOO_LARGE,
            limits.maxTotalBytes.toString()
        )
    }
    val maxFiles = limits.maxEntries - RESERVED_BACKUP_ENTRIES
    val planned = mutableListOf<PlannedBackupFile>()
    val skipped = mutableListOf<String>()
    val seenEntryNames = mutableSetOf<String>()
    for (dirName in BACKUP_FILE_DIRS) {
        val dir = File(filesDir, dirName)
        // Recursive (hunt9 M8): nested poster/theme files referenced by
        // items (older restores allow subpaths) belong in a full backup;
        // top-level-only planning silently dropped them.
        val files = collectBackupFiles(dir)
        for ((relativePath, file) in files) {
            val entryName = "files/$dirName/$relativePath"
            val segments = relativePath.split('/')
            // One unsafe/symlink/duplicate file must not refuse the
            // whole export (hunt9 M8): skip it and report the name.
            if (Files.isSymbolicLink(file.toPath()) ||
                segments.size > MAX_BACKUP_FILE_DEPTH ||
                segments.any { !isSafeBackupFileName(it) } ||
                !seenEntryNames.add(entryName.lowercase(java.util.Locale.ROOT))
            ) {
                skipped += relativePath
                continue
            }
            if (planned.size >= maxFiles) {
                throw BackupExportException(
                    BackupExportRefusal.TOO_MANY_FILES,
                    maxFiles.toString()
                )
            }
            val sizeBytes = file.length()
            if (sizeBytes > limits.maxRestoredFileBytes) {
                throw BackupExportException(
                    BackupExportRefusal.FILE_TOO_LARGE,
                    file.name
                )
            }
            totalBytes += sizeBytes
            if (totalBytes > limits.maxTotalBytes) {
                throw BackupExportException(
                    BackupExportRefusal.TOTAL_TOO_LARGE,
                    limits.maxTotalBytes.toString()
                )
            }
            planned += PlannedBackupFile(entryName, file, sizeBytes)
        }
    }
    return BackupExportPlan(planned, skipped)
}

internal const val MAX_BACKUP_FILE_DEPTH = 4

/** All regular files under [dir] recursively, relative path -> file,
 *  deterministic order, symlinked directories never descended. */
private fun collectBackupFiles(dir: File): List<Pair<String, File>> {
    if (!dir.isDirectory || Files.isSymbolicLink(dir.toPath())) return emptyList()
    val out = mutableListOf<Pair<String, File>>()
    fun walk(current: File, prefix: String, depth: Int) {
        val children = current.listFiles()?.sortedBy { it.name } ?: return
        for (child in children) {
            val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
            when {
                Files.isSymbolicLink(child.toPath()) -> out += rel to child
                child.isDirectory -> if (depth < MAX_BACKUP_FILE_DEPTH) walk(child, rel, depth + 1)
                child.isFile -> out += rel to child
            }
        }
    }
    walk(dir, "", 1)
    return out.sortedBy { it.first }
}

/**
 * Writes a planned full backup. Sizes are re-checked while streaming, so a
 * file that grows between planning and writing still cannot push the archive
 * past the restore limits.
 */
internal fun writeFullBackupArchive(
    out: OutputStream,
    backupJson: ByteArray,
    extrasJson: ByteArray,
    themePreset: ByteArray,
    planned: List<PlannedBackupFile>,
    limits: BackupArchiveLimits = BackupArchiveLimits(),
    onProgress: ((doneBytes: Long, totalBytes: Long) -> Unit)? = null,
) {
    validatePlainBackupExportSize(backupJson.size.toLong(), limits)
    if (extrasJson.size > limits.maxExtrasJsonBytes) {
        throw BackupExportException(
            BackupExportRefusal.EXTRAS_TOO_LARGE,
            THEME_EXTRAS_ENTRY_NAME
        )
    }
    if (themePreset.size > limits.maxThemePresetBytes) {
        throw BackupExportException(
            BackupExportRefusal.EXTRAS_TOO_LARGE,
            THEME_PRESET_ENTRY_NAME
        )
    }
    var totalBytes =
        backupJson.size.toLong() + extrasJson.size.toLong() + themePreset.size.toLong()
    // Honest determinate total for the Archive step: every byte that
    // will be read (JSON payloads + planned files at planned sizes).
    val progressTotalBytes = totalBytes + planned.sumOf { it.sizeBytes }
    var progressDoneBytes = 0L
    fun reportProgress(bytes: Long) {
        progressDoneBytes += bytes
        onProgress?.invoke(
            progressDoneBytes.coerceAtMost(progressTotalBytes),
            progressTotalBytes,
        )
    }
    if (totalBytes > limits.maxTotalBytes) {
        throw BackupExportException(
            BackupExportRefusal.TOTAL_TOO_LARGE,
            limits.maxTotalBytes.toString()
        )
    }
    if (planned.size > limits.maxEntries - RESERVED_BACKUP_ENTRIES) {
        throw BackupExportException(
            BackupExportRefusal.TOO_MANY_FILES,
            (limits.maxEntries - RESERVED_BACKUP_ENTRIES).toString()
        )
    }
    ZipOutputStream(out.buffered()).use { zip ->
        zip.putNextEntry(ZipEntry(BACKUP_ENTRY_NAME))
        zip.write(backupJson)
        zip.closeEntry()
        reportProgress(backupJson.size.toLong())
        zip.putNextEntry(ZipEntry(THEME_EXTRAS_ENTRY_NAME))
        zip.write(extrasJson)
        zip.closeEntry()
        reportProgress(extrasJson.size.toLong())
        zip.putNextEntry(ZipEntry(THEME_PRESET_ENTRY_NAME))
        zip.write(themePreset)
        zip.closeEntry()
        reportProgress(themePreset.size.toLong())
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        for (entry in planned) {
            zip.putNextEntry(ZipEntry(entry.entryName))
            var fileBytes = 0L
            entry.file.inputStream().use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    fileBytes += count
                    totalBytes += count
                    if (fileBytes > limits.maxRestoredFileBytes) {
                        throw BackupExportException(
                            BackupExportRefusal.FILE_TOO_LARGE,
                            entry.file.name
                        )
                    }
                    if (totalBytes > limits.maxTotalBytes) {
                        throw BackupExportException(
                            BackupExportRefusal.TOTAL_TOO_LARGE,
                            limits.maxTotalBytes.toString()
                        )
                    }
                    zip.write(buffer, 0, count)
                    // Cancellation checkpoint as well as progress.
                    reportProgress(count.toLong())
                }
            }
            zip.closeEntry()
        }
    }
    // The archive is complete: report the planned total even when a
    // file shrank between planning and writing, so the Archive step
    // reaches 100% instead of stalling below it until Write. This is
    // also a last cancellation checkpoint before the destination is
    // touched.
    onProgress?.invoke(progressTotalBytes, progressTotalBytes)
}

internal data class StagedFile(val entryName: String, val stagedFile: File)

private data class AppliedFile(val destination: File, val original: File?)

/**
 * An archive that has been fully read and validated, but whose files have not
 * touched app storage yet. [commitFiles] moves them into place; [rollbackFiles]
 * undoes a commit after a later failure; [discard] removes the staging area.
 *
 * Rollback covers app-owned files only. It does not restore SharedPreferences,
 * collection items, history, streak, theme extras, reminders, or in-memory
 * state changed after a successful file commit.
 */
internal class StagedBackup internal constructor(
    val backupJson: String,
    val extrasJson: String?,
    /** ThemePresetCodec code from a full backup, or null for older/plain backups. */
    val themePresetCode: String?,
    private val stagingDir: File?,
    private val stagedFiles: List<StagedFile>,
    private val filesDir: File?
) {
    private val appliedFiles = mutableListOf<AppliedFile>()
    private var committed = false
    private var dataCommitted = false

    /** Entry names this backup bundles (empty for plain .json backups). */
    val bundledEntryNames: Set<String> get() = stagedFiles.map { it.entryName }.toSet()

    /**
     * True when a rollback could not put every original back. [discard]
     * then preserves the staging area (journal + unrestored originals) so
     * [recoverInterruptedRestore] can finish the job at the next startup
     * instead of deleting the only copy (issue #296).
     */
    private var rollbackIncomplete = false

    companion object {
        /** Plain .json backups have no bundled files to stage. */
        fun plain(json: String): StagedBackup =
            StagedBackup(json, null, null, null, emptyList(), null)

        /**
         * Plain .json backup restored in Replace mode: no bundled files,
         * but staging/filesDir are wired so [commitFiles] can quarantine
         * the local poster/theme files the backup does not carry instead
         * of silently adopting them into the replaced library.
         */
        fun plainForReplace(json: String, stagingDir: File, filesDir: File): StagedBackup =
            StagedBackup(json, null, null, stagingDir, emptyList(), filesDir)
    }

    /**
     * Moves bundled files into place. In [replace] mode, local poster/theme
     * files the backup does not bundle are quarantined into staging (and
     * journaled like overwritten originals) so a replaced library cannot
     * adopt stale local images; [discard] deletes them once the restore
     * has landed, [rollbackFiles]/journal recovery put them back if it
     * has not. Merge mode keeps local files untouched.
     */
    fun commitFiles(
        replace: Boolean = false,
        onProgress: ((doneFiles: Int, totalFiles: Int) -> Unit)? = null,
    ) {
        // Double-commit guard (hunt9 L6): a second call must not fail on
        // already-moved staged files and roll back the first commit.
        if (committed) return
        val staging = stagingDir ?: return
        val appFiles = filesDir ?: return
        // Merge restores the library only: bundled theme files must not
        // overwrite this phone's theme image while its extras stay.
        val filesToCommit = if (replace) stagedFiles else
            stagedFiles.filterNot { it.entryName.startsWith("files/theme/") }
        if (filesToCommit.isEmpty() && !replace) {
            committed = true
            return
        }
        if (!staging.isDirectory && !staging.mkdirs()) {
            throw BackupArchiveException("Cannot create backup staging directory")
        }
        try {
            // Validate every destination before moving anything, then write
            // the commit journal: if the process dies mid-commit, the next
            // restore can tell exactly which originals to put back and
            // which newly-placed files to remove (issue #296).
            val plan = filesToCommit.mapIndexed { index, staged ->
                // Re-resolve immediately before writing: the destination may
                // have become a symlink or a directory since staging.
                val destination = resolveBackupDestination(appFiles, staged.entryName)
                    ?: throw BackupArchiveException("Unsafe backup destination: ${staged.entryName}")
                val parent = destination.parentFile
                    ?: throw BackupArchiveException("Missing backup destination parent")
                if (!parent.isDirectory && !parent.mkdirs()) {
                    throw BackupArchiveException("Cannot create backup destination parent")
                }
                val canonicalParent = parent.canonicalFile.toPath()
                if (destination.canonicalFile.toPath().parent != canonicalParent) {
                    throw BackupArchiveException("Backup destination escaped its directory")
                }
                if (Files.isSymbolicLink(parent.toPath()) || Files.isSymbolicLink(destination.toPath())) {
                    throw BackupArchiveException("Backup destination is a symbolic link")
                }
                if (destination.isDirectory) {
                    throw BackupArchiveException("Backup destination is a directory")
                }
                PlannedCommit(index, staged, destination, destination.exists())
            }
            // Replace mode: every other top-level poster/theme file is
            // quarantined. They join the same journal (continuing indices,
            // original_<index> as the quarantine slot) so interrupted-
            // commit recovery restores them exactly like overwritten
            // originals.
            val bundledDestinations = plan.map {
                it.destination.canonicalFile.toPath().toString()
                    .lowercase(java.util.Locale.ROOT)
            }.toSet()
            val replacedPlan = if (!replace) {
                emptyList()
            } else {
                val replaced = mutableListOf<PlannedCommit>()
                for (dirName in BACKUP_FILE_DIRS) {
                    val dir = File(appFiles, dirName)
                    // Recursive: nested local files are quarantined too,
                    // not adopted by the replaced library.
                    val localFiles = collectBackupFiles(dir)
                    for ((relativePath, local) in localFiles) {
                        val key = local.canonicalFile.toPath().toString()
                            .lowercase(java.util.Locale.ROOT)
                        if (key in bundledDestinations) continue
                        replaced += PlannedCommit(
                            index = plan.size + replaced.size,
                            staged = StagedFile(
                                // Local names need not match the safe
                                // bundled shape; encode so journal
                                // recovery can always resolve them.
                                REPLACED_JOURNAL_PREFIX + dirName + ":" +
                                    java.util.Base64.getUrlEncoder().withoutPadding()
                                        .encodeToString(
                                            relativePath.toByteArray(Charsets.UTF_8)
                                        ),
                                File(staging, "staged_${plan.size + replaced.size}")
                            ),
                            destination = local,
                            hadOriginal = true
                        )
                    }
                }
                replaced
            }
            writeCommitJournal(staging, plan + replacedPlan)
            val totalFiles = plan.size + replacedPlan.size
            var doneFiles = 0
            onProgress?.invoke(0, totalFiles)

            plan.forEach { planned ->
                val destination = planned.destination
                // Move the old file aside first so a failed commit can be undone.
                val original = if (destination.exists()) {
                    File(staging, "original_${planned.index}").also { backup ->
                        if (!destination.renameTo(backup)) {
                            throw BackupArchiveException("Cannot back up existing destination")
                        }
                    }
                } else {
                    null
                }
                if (!planned.staged.stagedFile.renameTo(destination)) {
                    val cannotRestore = BackupArchiveException("Cannot restore bundled file")
                    if (original != null && !original.renameTo(destination)) {
                        // Keep the original recoverable via the journal.
                        appliedFiles += AppliedFile(destination, original)
                        rollbackIncomplete = true
                        cannotRestore.addSuppressed(
                            BackupArchiveException("Cannot restore original destination after failed commit")
                        )
                    }
                    throw cannotRestore
                }
                appliedFiles += AppliedFile(destination, original)
                // Progress + cancellation checkpoint: throwing here
                // rolls every applied file back (catch below).
                onProgress?.invoke(++doneFiles, totalFiles)
            }
            // Quarantine after bundled files land: move each stale local
            // file aside. AppliedFile(destination, quarantine) makes
            // rollback rename it straight back.
            replacedPlan.forEach { planned ->
                val quarantine = File(staging, "original_${planned.index}")
                if (!planned.destination.renameTo(quarantine)) {
                    throw BackupArchiveException("Cannot quarantine replaced local file")
                }
                appliedFiles += AppliedFile(planned.destination, quarantine)
                onProgress?.invoke(++doneFiles, totalFiles)
            }
            committed = true
        } catch (error: Throwable) {
            try {
                rollbackFiles()
            } catch (rollbackError: Throwable) {
                error.addSuppressed(rollbackError)
            }
            throw error
        }
    }

    /**
     * Records that the data commit landed, so journal recovery must not
     * roll the files back. Called immediately after the data commit; the
     * remaining window (death between data commit and this marker) is the
     * pre-existing one and is bounded by the next restore's recovery.
     */
    fun markDataCommitted() {
        dataCommitted = true
        val staging = stagingDir ?: return
        runCatching {
            File(staging, DATA_COMMITTED_MARKER).writeText("1")
        }
    }

    fun rollbackFiles() {
        val rollbackErrors = mutableListOf<Throwable>()
        val remaining = mutableListOf<AppliedFile>()
        for (applied in appliedFiles.asReversed()) {
            var done = true
            if (applied.destination.exists() && !applied.destination.delete()) {
                rollbackErrors += BackupArchiveException("Cannot remove restored file during rollback")
                done = false
            }
            if (done) {
                applied.original?.let { original ->
                    if (original.exists() && !original.renameTo(applied.destination)) {
                        rollbackErrors += BackupArchiveException("Cannot restore original file during rollback")
                        done = false
                    }
                }
            }
            if (!done) remaining += applied
        }
        appliedFiles.clear()
        appliedFiles += remaining.asReversed()
        rollbackIncomplete = remaining.isNotEmpty()
        committed = false
        if (rollbackErrors.isNotEmpty()) {
            throw BackupArchiveException("Rollback failed").also { error ->
                rollbackErrors.forEach(error::addSuppressed)
            }
        }
    }

    fun discard() {
        // Never delete staging that still holds unrestored originals: the
        // journal recovery at the next startup needs them (issue #296).
        if (rollbackIncomplete) return
        val staging = stagingDir ?: return
        if (dataCommitted) {
            // The restore landed: remove the journal first so a partial
            // recursive delete cannot leave a journal that a later
            // recovery would roll back over the committed files.
            runCatching { File(staging, COMMIT_JOURNAL_NAME).delete() }
        }
        staging.deleteRecursively()
    }

    val isCommitted: Boolean get() = committed
}

private data class PlannedCommit(
    val index: Int,
    val staged: StagedFile,
    val destination: File,
    val hadOriginal: Boolean
)

internal const val COMMIT_JOURNAL_NAME = "commit-journal.txt"

/** Journal entry-name prefix for replace-mode quarantined local files. */
private const val REPLACED_JOURNAL_PREFIX = "replaced:"
internal const val DATA_COMMITTED_MARKER = "data-committed"

private fun writeCommitJournal(staging: File, plan: List<PlannedCommit>) {
    val journal = File(staging, COMMIT_JOURNAL_NAME)
    java.io.FileOutputStream(journal).use { out ->
        plan.forEach { planned ->
            out.write(
                "${planned.index}\t${planned.staged.entryName}\t${if (planned.hadOriginal) 1 else 0}\n"
                    .toByteArray(Charsets.UTF_8)
            )
        }
        out.flush()
        runCatching { out.channel.force(true) }
    }
}

/**
 * Recovers a restore that died mid-commit (issue #296). Returns true when
 * a journal was found and handled (rolled back, or cleaned up because the
 * data commit had landed). Throws [BackupArchiveException] — preserving
 * the staging area — when recovery cannot complete, so originals are
 * never silently deleted. No journal means nothing was mid-commit.
 */
/**
 * How long a commit journal may still roll files back. Recovery exists for
 * a restore interrupted moments ago; a journal found long afterwards
 * (marker write lost, discard failed, user simply did not restore again
 * for weeks) must not delete the files the user has been living with
 * since — by then the on-disk state is the truth and only the staging
 * leftovers are removed.
 */
internal const val MAX_RESTORE_JOURNAL_AGE_MS: Long = 7L * 24 * 60 * 60 * 1000

internal fun recoverInterruptedRestore(
    filesDir: File,
    stagingDir: File,
    nowMs: Long = System.currentTimeMillis()
): Boolean {
    val journal = File(stagingDir, COMMIT_JOURNAL_NAME)
    if (!journal.isFile) return false
    val journalMtime = journal.lastModified()
    val journalAgeMs = nowMs - journalMtime
    // Future mtime (clock rollback) or unknown mtime (0) must not make
    // an ancient journal look fresh forever, nor delete originals
    // without rollback: only a plausible recent age rolls back; an
    // implausible stamp still recovers when originals are present
    // (they are the only copy), otherwise staging is just cleaned.
    val implausibleStamp = journalMtime <= 0L || journalAgeMs < -MAX_RESTORE_JOURNAL_AGE_MS
    if (implausibleStamp && stagingDir.listFiles().orEmpty()
            .none { it.name.startsWith("original_") }
    ) {
        stagingDir.deleteRecursively()
        return true
    }
    if (!implausibleStamp && journalAgeMs > MAX_RESTORE_JOURNAL_AGE_MS) {
        stagingDir.deleteRecursively()
        return true
    }
    if (File(stagingDir, DATA_COMMITTED_MARKER).isFile) {
        // Data landed; the committed files are the intended state.
        stagingDir.deleteRecursively()
        return true
    }
    val lines = try {
        journal.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
    } catch (error: Exception) {
        throw BackupArchiveException("Cannot read restore journal").also {
            it.addSuppressed(error)
        }
    }
    for (line in lines.asReversed()) {
        val parts = line.split("\t")
        val index = parts.getOrNull(0)?.toIntOrNull()
        val entryName = parts.getOrNull(1)
        val hadOriginal = parts.getOrNull(2) == "1"
        if (index == null || entryName == null) {
            throw BackupArchiveException("Restore journal is damaged")
        }
        val destination = resolveJournalDestination(filesDir, entryName)
            ?: throw BackupArchiveException("Restore journal destination is unsafe")
        val original = File(stagingDir, "original_$index")
        val stagedFile = File(stagingDir, "staged_$index")
        when {
            original.exists() -> {
                // The original was moved aside: whatever sits at the
                // destination now is the restored file (or nothing).
                if (destination.exists() && !destination.delete()) {
                    throw BackupArchiveException("Cannot remove restored file during recovery")
                }
                if (!original.renameTo(destination)) {
                    throw BackupArchiveException("Cannot restore original file during recovery")
                }
            }
            !hadOriginal && !stagedFile.exists() && destination.exists() -> {
                // No original existed and the staged file was already
                // moved into place: remove the newly-placed file.
                if (!destination.delete()) {
                    throw BackupArchiveException("Cannot remove restored file during recovery")
                }
            }
            else -> Unit // This entry was never reached; destination intact.
        }
    }
    stagingDir.deleteRecursively()
    return true
}

/**
 * Journal destinations are either bundled entry names (safe shape) or
 * replace-mode quarantined local files, whose names are Base64url-encoded
 * because local files need not match the bundled shape. The decoded name
 * must still be a plain file name inside posters/ or theme/.
 */
private fun resolveJournalDestination(filesDir: File, entryName: String): File? {
    if (!entryName.startsWith(REPLACED_JOURNAL_PREFIX)) {
        return resolveBackupDestination(filesDir, entryName)
    }
    val rest = entryName.removePrefix(REPLACED_JOURNAL_PREFIX)
    val dirName = rest.substringBefore(':', "")
    if (dirName !in BACKUP_FILE_DIRS) return null
    val fileName = try {
        String(
            java.util.Base64.getUrlDecoder().decode(rest.substringAfter(':', "")),
            Charsets.UTF_8
        )
    } catch (_: IllegalArgumentException) {
        return null
    }
    val segments = fileName.split('/')
    if (fileName.isEmpty() || fileName.contains('\\') ||
        segments.size > MAX_BACKUP_FILE_DEPTH ||
        segments.any { it.isEmpty() || it == "." || it == ".." || it.contains('\u0000') }
    ) {
        return null
    }
    val root = filesDir.canonicalFile.toPath()
    val dirPath = File(root.toFile(), dirName).canonicalFile.toPath()
    val destination = File(root.toFile(), "$dirName/$fileName").canonicalFile.toPath()
    if (!destination.startsWith(dirPath) || destination == dirPath) return null
    return destination.toFile()
}

/**
 * Reads and validates a whole ZIP backup before returning anything that can
 * modify app storage. Bundled files are written to [stagingDir] and only moved
 * into [filesDir] by [StagedBackup.commitFiles].
 */
/**
 * Free space that must remain after staging each bundled file, so a crafted
 * archive cannot fill the device even within the byte caps above.
 */
internal const val MIN_FREE_BYTES_AFTER_STAGING: Long = 32L * 1024 * 1024

internal fun stageBackupArchive(
    input: InputStream,
    filesDir: File,
    stagingDir: File,
    limits: BackupArchiveLimits = BackupArchiveLimits(),
    availableBytes: () -> Long = { stagingDir.usableSpace }
): StagedBackup {
    stagingDir.deleteRecursively()
    if (!stagingDir.mkdirs()) throw BackupArchiveException("Cannot create backup staging directory")

    var backupJson: String? = null
    var extrasJson: String? = null
    var themePresetCode: String? = null
    var totalBytes = 0L
    var entryCount = 0
    val stagedFiles = mutableListOf<StagedFile>()
    val seenNames = mutableSetOf<String>()
    val seenEntryNames = mutableSetOf<String>()
    val seenNormalizedEntryNames = mutableSetOf<String>()
    val seenDirectories = mutableSetOf<String>()
    val seenDestinations = mutableSetOf<String>()

    fun requireFreeSpace(additionalBytes: Long = 0L) {
        if (availableBytes() < MIN_FREE_BYTES_AFTER_STAGING + additionalBytes) {
            throw BackupArchiveException("Not enough free space to restore this backup")
        }
    }

    try {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                if (entryCount > limits.maxEntries) {
                    throw BackupArchiveException("Backup archive has too many entries")
                }
                val name = entry.name
                if (name.length > MAX_BACKUP_ENTRY_NAME_CHARS ||
                    name.contains('\\') || name.contains('\u0000')
                ) {
                    throw BackupArchiveException("Unsupported backup entry name")
                }
                if (!seenEntryNames.add(name)) {
                    throw BackupArchiveException("Duplicate backup entry: ${safeEntryLabel(name)}")
                }
                if (!seenNormalizedEntryNames.add(normalizedEntryName(name))) {
                    throw BackupArchiveException("Duplicate normalized backup entry: ${safeEntryLabel(name)}")
                }
                if (entry.isDirectory) {
                    val directoryName = normalizedEntryName(name)
                    if (!seenDirectories.add(directoryName)) {
                        throw BackupArchiveException("Duplicate backup directory: ${safeEntryLabel(name)}")
                    }
                }

                when {
                    name == BACKUP_ENTRY_NAME -> {
                        if (entry.isDirectory || !seenNames.add(name)) {
                            throw BackupArchiveException("Duplicate or invalid backup.json entry")
                        }
                        checkDeclaredSize(entry, limits.maxBackupJsonBytes)
                        val (data, used) = zip.readLimitedBytes(
                            limits.maxBackupJsonBytes, limits.maxTotalBytes - totalBytes
                        )
                        totalBytes += used
                        backupJson = data.toString(Charsets.UTF_8)
                    }

                    name == THEME_EXTRAS_ENTRY_NAME -> {
                        if (entry.isDirectory || !seenNames.add(name)) {
                            throw BackupArchiveException("Duplicate or invalid theme_extras.json entry")
                        }
                        checkDeclaredSize(entry, limits.maxExtrasJsonBytes)
                        val (data, used) = zip.readLimitedBytes(
                            limits.maxExtrasJsonBytes, limits.maxTotalBytes - totalBytes
                        )
                        totalBytes += used
                        extrasJson = data.toString(Charsets.UTF_8)
                    }

                    name == THEME_PRESET_ENTRY_NAME -> {
                        if (entry.isDirectory || !seenNames.add(name)) {
                            throw BackupArchiveException("Duplicate or invalid theme_preset.txt entry")
                        }
                        checkDeclaredSize(entry, limits.maxThemePresetBytes)
                        val (data, used) = zip.readLimitedBytes(
                            limits.maxThemePresetBytes, limits.maxTotalBytes - totalBytes
                        )
                        totalBytes += used
                        themePresetCode = data.toString(Charsets.UTF_8)
                    }

                    name.startsWith("files/") && !entry.isDirectory -> {
                        val destination = resolveBackupDestination(filesDir, name)
                        if (destination != null && !seenDestinations.add(
                                destination.canonicalFile.toPath().normalize().toString()
                                    .lowercase(java.util.Locale.ROOT)
                            )
                        ) {
                            throw BackupArchiveException("Duplicate backup destination: ${safeEntryLabel(name)}")
                        }
                        if (destination == null) {
                            // Unsafe names are not restored, but their decompressed
                            // bytes still count towards the global budget and a
                            // sane per-entry ceiling.
                            checkDeclaredSize(entry, limits.maxUnknownEntryBytes)
                            totalBytes += zip.copyLimitedTo(
                                NullOutputStream, limits.maxUnknownEntryBytes,
                                limits.maxTotalBytes - totalBytes
                            )
                        } else {
                            checkDeclaredSize(entry, limits.maxRestoredFileBytes)
                            // Fail before writing when the declared size would
                            // eat into the headroom; unknown sizes (data
                            // descriptor) are caught by the post-write check
                            // and the per-entry cap.
                            requireFreeSpace(entry.size.coerceAtLeast(0L))
                            val stagedFile = File(stagingDir, "staged_${stagedFiles.size}")
                            stagedFile.outputStream().use { out ->
                                totalBytes += zip.copyLimitedTo(
                                    out, limits.maxRestoredFileBytes, limits.maxTotalBytes - totalBytes,
                                    // Entry sizes are usually unknown while
                                    // streaming (data descriptor), so re-check
                                    // the headroom as bytes land on disk.
                                    onBytesCopied = { requireFreeSpace() }
                                )
                            }
                            requireFreeSpace()
                            stagedFiles += StagedFile(name, stagedFile)
                        }
                    }

                    else -> {
                        // Unknown entries (including directories) still count
                        // towards the global decompressed-byte budget.
                        checkDeclaredSize(entry, limits.maxUnknownEntryBytes)
                        totalBytes += zip.copyLimitedTo(
                            NullOutputStream, limits.maxUnknownEntryBytes,
                            limits.maxTotalBytes - totalBytes
                        )
                    }
                }
                zip.closeEntry()
            }
        }

        val json = backupJson ?: throw BackupArchiveException("Backup archive has no backup.json")
        return StagedBackup(json, extrasJson, themePresetCode, stagingDir, stagedFiles, filesDir)
    } catch (error: Throwable) {
        stagingDir.deleteRecursively()
        throw error
    }
}

/**
 * Restricts an archive entry to `files/(posters|theme)/<path>` where
 * every path segment is a safe file name and depth is capped (nested
 * posters from older restores ride along, hunt9 M8).
 */
internal fun resolveBackupDestination(filesDir: File, entryName: String): File? {
    if (!entryName.startsWith("files/") || entryName.contains('\\')) return null
    val relativePath = entryName.removePrefix("files/")
    val separator = relativePath.indexOf('/')
    if (separator <= 0) return null
    val directoryName = when (relativePath.substring(0, separator)) {
        "posters" -> "posters"
        "theme" -> "theme"
        else -> return null
    }
    val filePath = relativePath.substring(separator + 1)
    val segments = filePath.split('/')
    if (segments.size > MAX_BACKUP_FILE_DEPTH ||
        segments.any { !isSafeBackupFileName(it) }
    ) {
        return null
    }
    val root = filesDir.canonicalFile.toPath()
    val directory = File(root.toFile(), directoryName).canonicalFile.toPath()
    val destination = File(root.toFile(), "$directoryName/$filePath")
        .canonicalFile
        .toPath()
        .normalize()
    if (!destination.startsWith(directory) || destination == directory) return null
    return destination.toFile()
}

/**
 * Bundled file names are capped at 255 *bytes* — the common filesystem
 * component limit — not 256 characters. The shape below is ASCII-only, so
 * characters and UTF-8 bytes coincide; the byte check in
 * [isSafeBackupFileName] keeps the cap honest if the shape ever widens.
 */
internal const val MAX_BACKUP_FILE_NAME_BYTES = 255

private val SAFE_BACKUP_FILE_NAME = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,254}")

internal fun isSafeBackupFileName(name: String): Boolean =
    SAFE_BACKUP_FILE_NAME.matches(name) &&
        name.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_FILE_NAME_BYTES

/** ZIP-name equivalence, separate from canonical filesystem destination checks. */
private fun normalizedEntryName(name: String): String {
    val forwardSlashes = name.replace('\\', '/')
    val normalized = try {
        java.nio.file.Paths.get(forwardSlashes).normalize().toString()
    } catch (_: java.nio.file.InvalidPathException) {
        forwardSlashes
    }.replace('\\', '/')
    return normalized.trimEnd('/').lowercase(java.util.Locale.ROOT)
}

internal const val MAX_BACKUP_ENTRY_NAME_CHARS = 1024

/** Entry name safe to echo into an error/UI notice: capped, no controls. */
internal fun safeEntryLabel(name: String): String =
    name.filter { !it.isISOControl() }.take(120)

private fun checkDeclaredSize(entry: ZipEntry, limit: Long) {
    // A size of -1 means the ZIP uses a data descriptor; the streaming limit
    // below still bounds how many bytes we actually read.
    if (entry.size >= 0 && entry.size > limit) {
        throw BackupArchiveException("Backup entry ${safeEntryLabel(entry.name)} is too large")
    }
}

/** Reads a plain .json backup under the same streaming limit as ZIP entries. */
internal fun InputStream.readPlainBackup(limit: Long): ByteArray {
    val output = ByteArrayOutputStream()
    copyLimitedTo(output, limit, limit)
    return output.toByteArray()
}

private fun InputStream.readLimitedBytes(perEntryLimit: Long, globalRemaining: Long): Pair<ByteArray, Long> {
    val output = ByteArrayOutputStream()
    val used = copyLimitedTo(output, perEntryLimit, globalRemaining)
    return output.toByteArray() to used
}

private fun InputStream.copyLimitedTo(
    out: OutputStream,
    perEntryLimit: Long,
    globalRemaining: Long,
    onBytesCopied: ((Long) -> Unit)? = null
): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var copied = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        copied += count
        if (copied > perEntryLimit || copied > globalRemaining) {
            throw BackupArchiveException("Backup entry exceeds extraction limits")
        }
        out.write(buffer, 0, count)
        onBytesCopied?.invoke(copied)
    }
    return copied
}

/**
 * Reads backup.json out of a ZIP backup for the replace-confirmation
 * preview, under the same decompression caps restore applies: entry
 * count, per-entry limits by entry kind, and the total decompressed
 * budget. The whole archive is scanned — a duplicate backup.json (or an
 * over-cap entry after it) rejects the preview exactly as restore would
 * reject the file, instead of the preview blessing a backup restore
 * then refuses. Nothing is staged or written.
 */
internal fun readBackupJsonForPreview(
    input: InputStream,
    limits: BackupArchiveLimits = BackupArchiveLimits()
): String {
    var backupJson: String? = null
    var totalBytes = 0L
    var entryCount = 0
    val seenEntryNames = mutableSetOf<String>()
    val seenNormalizedEntryNames = mutableSetOf<String>()
    ZipInputStream(input.buffered()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            entryCount++
            if (entryCount > limits.maxEntries) {
                throw BackupArchiveException("Backup archive has too many entries")
            }
            val name = entry.name
            if (name.length > MAX_BACKUP_ENTRY_NAME_CHARS ||
                name.contains('\\') || name.contains('\u0000')
            ) {
                throw BackupArchiveException("Unsupported backup entry name")
            }
            // Same duplicate rejection as staging: a preview must never
            // bless an archive restore then refuses wholesale.
            if (!seenEntryNames.add(name) ||
                !seenNormalizedEntryNames.add(normalizedEntryName(name))
            ) {
                throw BackupArchiveException("Duplicate backup entry: ${safeEntryLabel(name)}")
            }
            val perEntryLimit = when {
                name == BACKUP_ENTRY_NAME -> limits.maxBackupJsonBytes
                name == THEME_EXTRAS_ENTRY_NAME -> limits.maxExtrasJsonBytes
                name == THEME_PRESET_ENTRY_NAME -> limits.maxThemePresetBytes
                // Only the exact bundled shape staging would restore gets
                // the restored-file budget; any other files/* entry is
                // unknown there and capped as such here too.
                isBundledBackupEntryName(name) && !entry.isDirectory ->
                    limits.maxRestoredFileBytes
                else -> limits.maxUnknownEntryBytes
            }
            checkDeclaredSize(entry, perEntryLimit)
            if (name == BACKUP_ENTRY_NAME) {
                if (entry.isDirectory || backupJson != null) {
                    throw BackupArchiveException("Duplicate or invalid backup.json entry")
                }
                val (data, used) = zip.readLimitedBytes(
                    perEntryLimit, limits.maxTotalBytes - totalBytes
                )
                totalBytes += used
                backupJson = data.toString(Charsets.UTF_8)
            } else {
                // Skipped entries still decompress: count them against
                // the per-entry and total budgets instead of discarding
                // unbounded bytes via closeEntry().
                totalBytes += zip.copyLimitedTo(
                    NullOutputStream, perEntryLimit, limits.maxTotalBytes - totalBytes
                )
            }
            zip.closeEntry()
        }
    }
    return backupJson ?: throw BackupArchiveException("Backup archive has no backup.json")
}

/**
 * App settings a full backup carries beside the theme snapshot, stored as
 * one string value inside theme_extras.json (older versions ignore the
 * unknown key; the extras entry already rides every full/auto backup).
 * Null fields mean "not carried" and leave the current setting alone.
 * [automationRules] is the AutomationConfig storage form (comma-separated
 * rule names); [posterLanguage] is the PosterLanguage enum name.
 */
internal data class BackupSettingsSnapshot(
    val automationMasterEnabled: Boolean? = null,
    val automationRules: String? = null,
    val dataSaver: Boolean? = null,
    val collectionView: Boolean? = null,
    val posterLanguage: String? = null
) {
    fun encode(): String = listOfNotNull(
        automationMasterEnabled?.let { "automationMaster=${if (it) 1 else 0}" },
        automationRules?.let { "automationRules=$it" },
        dataSaver?.let { "dataSaver=${if (it) 1 else 0}" },
        collectionView?.let { "collectionView=${if (it) 1 else 0}" },
        posterLanguage?.let { "posterLanguage=$it" }
    ).joinToString(";")

    companion object {
        /** Parses [encode] output; unknown/malformed fields are ignored. */
        fun decode(raw: String?): BackupSettingsSnapshot {
            if (raw.isNullOrBlank()) return BackupSettingsSnapshot()
            val fields = raw.split(';').mapNotNull { part ->
                val key = part.substringBefore('=', "").trim()
                if (key.isEmpty() || '=' !in part) null
                else key to part.substringAfter('=').trim()
            }.toMap()
            fun bool(key: String): Boolean? = when (fields[key]) {
                "1" -> true
                "0" -> false
                else -> null
            }
            return BackupSettingsSnapshot(
                automationMasterEnabled = bool("automationMaster"),
                automationRules = fields["automationRules"]
                    ?.takeIf { it.all { c -> c.isLetterOrDigit() || c == ',' || c == '_' } },
                dataSaver = bool("dataSaver"),
                collectionView = bool("collectionView"),
                posterLanguage = fields["posterLanguage"]
                    ?.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '_' } }
            )
        }
    }
}

/** True for the `files/(posters|theme)/<safe-path>` bundled shape. */
private fun isBundledBackupEntryName(name: String): Boolean {
    if (!name.startsWith("files/")) return false
    val relative = name.removePrefix("files/")
    val separator = relative.indexOf('/')
    if (separator <= 0) return false
    if (relative.substring(0, separator) !in BACKUP_FILE_DIRS) return false
    val segments = relative.substring(separator + 1).split('/')
    return segments.size <= MAX_BACKUP_FILE_DEPTH &&
        segments.all { isSafeBackupFileName(it) }
}

private object NullOutputStream : OutputStream() {
    override fun write(byte: Int) = Unit
    override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
}
