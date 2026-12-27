package com.example

import com.example.data.InstalledAppInfo
import com.example.export.ExportFileNaming
import com.example.export.ExportJob
import com.example.export.ExportNamingTemplate
import com.example.export.ExportOptions
import com.example.export.ExportPipelineState
import com.example.export.ExportStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportPipelineTest {

    private fun sampleApp(splits: List<String> = emptyList()) = InstalledAppInfo(
        label = "My Cool App!",
        packageName = "com.example.coolapp",
        versionName = "2.4.0",
        versionCode = 240,
        isSystemApp = false,
        sourceDir = "/data/app/base.apk",
        splitSourceDirs = splits,
        baseSizeBytes = 10_000_000L,
        totalSizeBytes = 10_000_000L + splits.size * 2_000_000L,
        firstInstallTime = 1_700_000_000_000L,
        lastUpdateTime = 1_700_000_000_000L,
        minSdkVersion = 24,
        targetSdkVersion = 35,
        permissionCount = 4
    )

    @Test
    fun buildFileName_respectsAllTemplatesAndSplitPreference() {
        val single = sampleApp()
        assertEquals(
            "My_Cool_App_v2.4.0_240.apk",
            ExportFileNaming.buildFileName(single, ExportOptions(namingTemplate = ExportNamingTemplate.APP_NAME_VERSION))
        )
        assertEquals(
            "com.example.coolapp_v2.4.0_240.apk",
            ExportFileNaming.buildFileName(single, ExportOptions(namingTemplate = ExportNamingTemplate.PACKAGE_VERSION))
        )
        assertEquals(
            "My_Cool_App.apk",
            ExportFileNaming.buildFileName(single, ExportOptions(namingTemplate = ExportNamingTemplate.APP_NAME_ONLY))
        )

        val split = sampleApp(splits = listOf("/data/app/split_en.apk"))
        assertEquals(
            "My_Cool_App_v2.4.0_240.apks",
            ExportFileNaming.buildFileName(split, ExportOptions(includeSplitBundles = true))
        )
        assertEquals(
            "My_Cool_App_v2.4.0_240.apk",
            ExportFileNaming.buildFileName(split, ExportOptions(includeSplitBundles = false))
        )
    }

    @Test
    fun overallJobProgress_isMonotonicAcrossStages() {
        val pInspect = ExportFileNaming.computeOverallJobProgress(ExportStage.INSPECTING, 0.5f, true, true)
        val pPack = ExportFileNaming.computeOverallJobProgress(ExportStage.PACKAGING, 0.8f, true, true)
        val pCheck = ExportFileNaming.computeOverallJobProgress(ExportStage.CHECKSUMMING, 0.5f, true, true)
        val pIndex = ExportFileNaming.computeOverallJobProgress(ExportStage.INDEXING, 0.5f, true, true)
        val pLocal = ExportFileNaming.computeOverallJobProgress(ExportStage.EXPORTING_LOCAL, 0.5f, true, true)
        val pDone = ExportFileNaming.computeOverallJobProgress(ExportStage.COMPLETED, 1f, true, true)

        assertTrue(pInspect < pPack)
        assertTrue(pPack < pCheck)
        assertTrue(pCheck < pIndex)
        assertTrue(pIndex < pLocal)
        assertTrue(pLocal < pDone)
        assertEquals(1f, pDone, 0.0001f)
    }

    @Test
    fun pipelineState_computesQueueCountsAndOverallProgress() {
        val app = sampleApp()
        val state = ExportPipelineState(
            jobs = listOf(
                ExportJob(id = "1", app = app, options = ExportOptions(), stage = ExportStage.COMPLETED, overallProgress = 1f),
                ExportJob(id = "2", app = app, options = ExportOptions(), stage = ExportStage.PACKAGING, overallProgress = 0.5f),
                ExportJob(id = "3", app = app, options = ExportOptions(), stage = ExportStage.QUEUED, overallProgress = 0f),
                ExportJob(id = "4", app = app, options = ExportOptions(), stage = ExportStage.FAILED, errorMessage = "IO")
            )
        )

        assertTrue(state.isRunning)
        assertEquals(1, state.completedCount)
        assertEquals(1, state.failedCount)
        assertEquals(1, state.queuedCount)
        assertEquals(2, state.activeOrQueuedCount)
        assertEquals("2", state.activeJob?.id)
        // (1 + 0.5 + 0 + 1) / 4 = 0.625
        assertEquals(0.625f, state.overallProgress, 0.001f)
        assertFalse(ExportStage.PACKAGING.isTerminal)
        assertTrue(ExportStage.CANCELLED.isTerminal)
    }
}
