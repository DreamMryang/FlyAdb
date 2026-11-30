package com.dreammryang.androidutils.flyadb.core.model

import com.dreammryang.androidutils.flyadb.core.localapps.LocalInstalledApp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkInstallOptionsTest {
    @Test
    fun `default options produce empty adb flags`() {
        assertArrayEquals(emptyArray<String>(), ApkInstallOptions().toAdbFlags())
    }

    @Test
    fun `enabled options produce expected adb flags in order`() {
        val options =
            ApkInstallOptions(
                allowDowngrade = true,
                allowTestPackages = true,
                grantRuntimePermissions = true,
            )
        assertArrayEquals(arrayOf("-d", "-t", "-g"), options.toAdbFlags())
    }

    @Test
    fun `local installed app supports both single and split apks`() {
        val single =
            LocalInstalledApp(
                packageName = "com.example.single",
                label = "Single",
                sourcePath = "/data/app/single/base.apk",
                versionName = "1.0",
                isSingleApk = true,
                apkSizeBytes = 1024L,
            )
        assertTrue(single.installable)
        assertEquals(1, single.totalApkCount)

        val split =
            LocalInstalledApp(
                packageName = "com.example.split",
                label = "Split",
                sourcePath = "/data/app/split/base.apk",
                versionName = "2.0",
                isSingleApk = false,
                apkSizeBytes = 4096L,
                splitPaths = listOf("/data/app/split/split_arm64.apk", "/data/app/split/split_zh.apk"),
            )
        assertTrue(split.installable)
        assertEquals(3, split.totalApkCount)

        val unreadableSplit =
            LocalInstalledApp(
                packageName = "com.example.unreadable",
                label = "Unreadable",
                sourcePath = "/data/app/unreadable/base.apk",
                versionName = "1.0",
                isSingleApk = false,
                apkSizeBytes = 0L,
                splitPaths = emptyList(),
            )
        assertFalse(unreadableSplit.installable)
    }
}
