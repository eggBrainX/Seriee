package com.seriee.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seriee.app.uitest.SerieeUiTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRestoreUiTest : SerieeUiTest() {
    @Ignore("Manual: OpenDocument picker selection and merge/replace dialog require system UI interaction; verify manually.")
    @Test
    fun importMergeRestoresSeededHistory() {
        // no-op: manual/opt-in
    }
}
