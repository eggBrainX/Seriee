package com.seriee.app.data

import android.app.DownloadManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** PR #500 review: a failed download must never reach the installer. */
class UpdateDownloaderTest {

    @Test
    fun `only a successful download is installed`() {
        assertTrue(UpdateDownloader.installAfterDownload(DownloadManager.STATUS_SUCCESSFUL))
        assertFalse(UpdateDownloader.installAfterDownload(DownloadManager.STATUS_FAILED))
        assertFalse(UpdateDownloader.installAfterDownload(DownloadManager.STATUS_PAUSED))
        assertFalse(UpdateDownloader.installAfterDownload(DownloadManager.STATUS_RUNNING))
        assertFalse(UpdateDownloader.installAfterDownload(null))
    }
}
