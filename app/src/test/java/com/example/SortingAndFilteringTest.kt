package com.example

import com.example.data.AppSortOption
import com.example.data.ExtractedApkEntity
import com.example.data.InstalledAppInfo
import com.example.data.SortOrder
import com.example.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Test

class SortingAndFilteringTest {

    private val sampleApps = listOf(
        InstalledAppInfo(
            label = "Zebra Notes",
            packageName = "com.example.zebra",
            versionName = "1.0",
            versionCode = 1,
            isSystemApp = false,
            sourceDir = "/data/app/zebra.apk",
            splitSourceDirs = emptyList(),
            baseSizeBytes = 10_000_000L,
            totalSizeBytes = 10_000_000L,
            firstInstallTime = 1_700_000_000_000L,
            lastUpdateTime = 1_700_000_000_000L,
            minSdkVersion = 24,
            targetSdkVersion = 34,
            permissionCount = 2
        ),
        InstalledAppInfo(
            label = "Alpha Calc",
            packageName = "com.example.alpha",
            versionName = "2.1",
            versionCode = 21,
            isSystemApp = false,
            sourceDir = "/data/app/alpha.apk",
            splitSourceDirs = emptyList(),
            baseSizeBytes = 2_000_000L,
            totalSizeBytes = 2_000_000L,
            firstInstallTime = 1_750_000_000_000L,
            lastUpdateTime = 1_750_000_000_000L,
            minSdkVersion = 24,
            targetSdkVersion = 34,
            permissionCount = 0
        ),
        InstalledAppInfo(
            label = "Middle Sys",
            packageName = "com.android.middle",
            versionName = "14.0",
            versionCode = 140,
            isSystemApp = true,
            sourceDir = "/system/app/middle.apk",
            splitSourceDirs = emptyList(),
            baseSizeBytes = 25_000_000L,
            totalSizeBytes = 25_000_000L,
            firstInstallTime = 1_650_000_000_000L,
            lastUpdateTime = 1_650_000_000_000L,
            minSdkVersion = 24,
            targetSdkVersion = 34,
            permissionCount = 8
        )
    )

    private val sampleExtracted = sampleApps.map { app ->
        ExtractedApkEntity(
            id = "${app.packageName}.apk",
            appName = app.label,
            packageName = app.packageName,
            versionName = app.versionName,
            versionCode = app.versionCode,
            isSystemApp = app.isSystemApp,
            sizeBytes = app.totalSizeBytes,
            installedAtMillis = app.firstInstallTime,
            extractedAtMillis = app.firstInstallTime + 5_000L,
            fileName = "${app.packageName}.apk",
            filePath = "/tmp/${app.packageName}.apk",
            isBundle = false,
            splitCount = 0,
            minSdkVersion = 24,
            targetSdkVersion = 34,
            sha256 = "abc"
        )
    }

    @Test
    fun sortInstalledApps_byNameAscAndDesc() {
        val asc = MainViewModel.sortInstalledApps(sampleApps, AppSortOption.NAME, SortOrder.ASC)
        assertEquals(listOf("Alpha Calc", "Middle Sys", "Zebra Notes"), asc.map { it.label })

        val desc = MainViewModel.sortInstalledApps(sampleApps, AppSortOption.NAME, SortOrder.DESC)
        assertEquals(listOf("Zebra Notes", "Middle Sys", "Alpha Calc"), desc.map { it.label })
    }

    @Test
    fun sortInstalledApps_bySizeDescAndAsc() {
        val desc = MainViewModel.sortInstalledApps(sampleApps, AppSortOption.SIZE, SortOrder.DESC)
        assertEquals(listOf("Middle Sys", "Zebra Notes", "Alpha Calc"), desc.map { it.label })

        val asc = MainViewModel.sortInstalledApps(sampleApps, AppSortOption.SIZE, SortOrder.ASC)
        assertEquals(listOf("Alpha Calc", "Zebra Notes", "Middle Sys"), asc.map { it.label })
    }

    @Test
    fun sortExtractedApks_byInstallDateNewestFirst() {
        val desc = MainViewModel.sortExtractedApks(sampleExtracted, AppSortOption.INSTALL_DATE, SortOrder.DESC)
        assertEquals(listOf("Alpha Calc", "Zebra Notes", "Middle Sys"), desc.map { it.appName })
    }
}
