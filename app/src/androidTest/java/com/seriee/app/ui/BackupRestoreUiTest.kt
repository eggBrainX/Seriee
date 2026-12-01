package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import com.seriee.app.uitest.UiDriver
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRestoreUiTest : SerieeUiTest() {
    @Test
    fun importMergeRestoresSeededHistory() {
        seedFixture("backup-v4")
        // select the staged file in DocumentsUI, choose Merge
        UiDriver.assertVisible("<merged item label>")
    }
}
