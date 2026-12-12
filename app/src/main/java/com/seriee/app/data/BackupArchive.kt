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
internal fun planFullBackupExport(
    filesDir: File,
    backupJsonBytes: Long,
    extrasJsonBytes: Long,
    limits: BackupArchiveLimits = BackupArchiveLimits()
): List<PlannedBackupFile> {
    validatePlainBackupExportSize(backupJsonBytes, limits)
    if (extrasJsonBytes > limits.maxExtrasJsonBytes) {
        throw BackupExportException(
            BackupExportRefusal.EXTRAS_TOO_LARGE,
            THEME_EXTRAS_ENTRY_NAME
        )
    }
    var totalBytes = backupJsonBytes + extrasJsonBytes
    if (totalBytes > limits.maxTotalBytes) {
        throw BackupExportException(
            BackupExportRefusal.TOTAL_TOO_LARGE,
            limits.maxTotalBytes.toString()
        )
    }
    val maxFiles = limits.maxEntries - RESERVED_BACKUP_ENTRIES
    val planned = mutableListOf<PlannedBackupFile>()
    val seenEntryNames = mutableSetOf<String>()
    for (dirName in BACKUP_FILE_DIRS) {
        val dir = File(filesDir, dirName)
        val files = dir.listFiles()
            ?.filter { it.isFile || Files.isSymbolicLink(it.toPath()) }
            ?.sortedBy { it.name }
            ?: emptyList()
        for (file in files) {
            val entryName = "files/$dirName/${file.name}"
            // Restore rejects names outside this shape, symlink destinations
            // and case-insensitive duplicates; refuse them here instead of
            // writing an archive that fails wholesale on restore.
            if (Files.isSymbolicLink(file.toPath()) ||
                !SAFE_BACKUP_FILE_NAME.matches(file.name) ||
                !seenEntryNames.add(entryName.lowercase(java.util.Locale.ROOT))
            ) {
                throw BackupExportException(
                    BackupExportRefusal.UNSAFE_FILE_NAME,
                    file.name
                )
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
    return planned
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
    limits: BackupArchiveLimits = BackupArchiveLimits()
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
        zip.putNextEntry(ZipEntry(THEME_EXTRAS_ENTRY_NAME))
        zip.write(extrasJson)
        zip.closeEntry()
        zip.putNextEntry(ZipEntry(THEME_PRESET_ENTRY_NAME))
        zip.write(themePreset)
        zip.closeEntry()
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
                }
            }
            zip.closeEntry()
        }
    }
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

    /**
     * True when a rollback could not put every original back. [discard]
     * then preserves the staging area (journal + unrestored originals) so
     * [recoverInterruptedRestore] can finish the job on the next restore
     * instead of deleting the only copy (issue #296).
     */
    private var rollbackIncomplete = false

    companion object {
        /** Plain .json backups have no bundled files to stage. */
        fun plain(json: String): StagedBackup =
            StagedBackup(json, null, null, null, emptyList(), null)
    }

    fun commitFiles() {
        val staging = stagingDir ?: return
        val appFiles = filesDir ?: return
        if (stagedFiles.isEmpty()) {
            committed = true
            return
        }
        try {
            // Validate every destination before moving anything, then write
            // the commit journal: if the process dies mid-commit, the next
            // restore can tell exactly which originals to put back and
            // which newly-placed files to remove (issue #296).
            val plan = stagedFiles.mapIndexed { index, staged ->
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
            writeCommitJournal(staging, plan)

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
        // journal recovery on the next restore needs them (issue #296).
        if (rollbackIncomplete) return
        stagingDir?.deleteRecursively()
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
internal fun recoverInterruptedRestore(filesDir: File, stagingDir: File): Boolean {
    val journal = File(stagingDir, COMMIT_JOURNAL_NAME)
    if (!journal.isFile) return false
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
        val destination = resolveBackupDestination(filesDir, entryName)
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
                if (name.contains('\\') || name.contains('\u0000')) {
                    throw BackupArchiveException("Unsupported backup entry name")
                }
                if (!seenEntryNames.add(name)) {
                    throw BackupArchiveException("Duplicate backup entry: $name")
                }
                if (!seenNormalizedEntryNames.add(normalizedEntryName(name))) {
                    throw BackupArchiveException("Duplicate normalized backup entry: $name")
                }
                if (entry.isDirectory) {
                    val directoryName = normalizedEntryName(name)
                    if (!seenDirectories.add(directoryName)) {
                        throw BackupArchiveException("Duplicate backup directory: $name")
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
                            throw BackupArchiveException("Duplicate backup destination: $name")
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

/** Restricts an archive entry to the exact `files/(posters|theme)/<name>` shape. */
internal fun resolveBackupDestination(filesDir: File, entryName: String): File? {
    if (!entryName.startsWith("files/") || entryName.contains('\\')) return null
    val relativePath = entryName.removePrefix("files/")
    val separator = relativePath.indexOf('/')
    if (separator <= 0 || separator != relativePath.lastIndexOf('/')) return null
    val directoryName = when (relativePath.substring(0, separator)) {
        "posters" -> "posters"
        "theme" -> "theme"
        else -> return null
    }
    val fileName = relativePath.substring(separator + 1)
    if (!SAFE_BACKUP_FILE_NAME.matches(fileName)) return null

    val root = filesDir.canonicalFile.toPath()
    val destination = File(root.toFile(), "$directoryName/$fileName")
        .canonicalFile
        .toPath()
        .normalize()
    if (!destination.startsWith(root)) return null
    val directory = File(root.toFile(), directoryName).canonicalFile.toPath()
    if (destination.parent != directory) return null
    return destination.toFile()
}

private val SAFE_BACKUP_FILE_NAME = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,255}")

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

private fun checkDeclaredSize(entry: ZipEntry, limit: Long) {
    // A size of -1 means the ZIP uses a data descriptor; the streaming limit
    // below still bounds how many bytes we actually read.
    if (entry.size >= 0 && entry.size > limit) {
        throw BackupArchiveException("Backup entry ${entry.name} is too large")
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

private object NullOutputStream : OutputStream() {
    override fun write(byte: Int) = Unit
    override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
}
