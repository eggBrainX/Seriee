package com.seriee.app.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Self-update, approach A: the APK is downloaded into the app's own files
 * directory (never the shared Downloads folder), then handed to the package
 * installer through the existing FileProvider. The system still shows the
 * install confirmation; nothing installs silently.
 */
object UpdateDownloader {

    /** Sub-directory of the app's external files dir holding update APKs. */
    const val DIR = "updates"

    /** Deletes previously downloaded APKs so updates never pile up. */
    fun cleanOldDownloads(context: Context) {
        context.getExternalFilesDir(DIR)?.listFiles()?.forEach { runCatching { it.delete() } }
    }

    /** Enqueues the APK download; returns the DownloadManager id, or null. */
    fun enqueue(context: Context, info: UpdateInfo): Long? {
        val url = info.apkUrl ?: return null
        cleanOldDownloads(context)
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle("Seriee ${info.version}")
            .setDestinationInExternalFilesDir(context, null, "$DIR/${UpdateChecker.updateFileName(info.version)}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setMimeType(APK_MIME)
        return runCatching {
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
        }.getOrNull()
    }

    /**
     * Whether a finished download may be handed to the installer. The
     * completion broadcast fires for failures too, so only STATUS_SUCCESSFUL
     * qualifies; a partial file must never reach the package installer.
     */
    internal fun installAfterDownload(status: Int?): Boolean =
        status == DownloadManager.STATUS_SUCCESSFUL

    /** DownloadManager status for [id], or null when it cannot be read. */
    fun downloadStatus(context: Context, id: Long): Int? = runCatching {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
            if (cursor != null && cursor.moveToFirst()) {
                cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            } else {
                null
            }
        }
    }.getOrNull()

    /** Installer intent for a completed [version] download, or null when absent. */
    fun installIntent(context: Context, version: String): Intent? {
        val file: File = context.getExternalFilesDir(DIR)
            ?.resolve(UpdateChecker.updateFileName(version))
            ?.takeIf { it.exists() }
            ?: return null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return null
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private const val APK_MIME = "application/vnd.android.package-archive"
}
