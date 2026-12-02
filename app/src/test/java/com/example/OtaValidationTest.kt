package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ota.ApkUpdateManager
import com.example.ota.ApkValidationResult
import com.example.ota.AppReleaseInfo
import com.example.ota.ReleaseAdminConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OtaValidationTest {

    @Test
    fun `sha256 hex calculation and size validation reject corrupted APKs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File.createTempFile("ota_test", ".apk", context.cacheDir)
        try {
            tempFile.writeText("corrupted-apk-bytes")
            val digest = ApkUpdateManager.computeSha256Hex(tempFile)
            assertEquals(64, digest.length)

            val wrongSizeRelease = AppReleaseInfo(
                versionCode = 2,
                versionName = "1.1.0",
                apkSize = 99999L,
                sha256 = digest
            )
            val sizeResult = ApkUpdateManager.verifyDownloadedApk(context, tempFile, wrongSizeRelease)
            assertTrue(sizeResult is ApkValidationResult.Invalid)

            val wrongHashRelease = AppReleaseInfo(
                versionCode = 2,
                versionName = "1.1.0",
                apkSize = tempFile.length(),
                sha256 = "0".repeat(64)
            )
            val hashResult = ApkUpdateManager.verifyDownloadedApk(context, tempFile, wrongHashRelease)
            assertTrue(hashResult is ApkValidationResult.Invalid)

            val validDigestCorruptArchive = AppReleaseInfo(
                versionCode = 2,
                versionName = "1.1.0",
                apkSize = tempFile.length(),
                sha256 = digest
            )
            val archiveResult = ApkUpdateManager.verifyDownloadedApk(context, tempFile, validDigestCorruptArchive)
            assertTrue(archiveResult is ApkValidationResult.Invalid)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `stale APK cleanup keeps only active target version`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = ApkUpdateManager.otaDirectory(context)
        val oldApk = File(dir, "pulsechat-v1.0.0-c2.apk").apply { writeText("old") }
        val partialApk = File(dir, "pulsechat-v1.1.0-c3.apk.part").apply { writeText("part") }
        val activeApk = File(dir, "pulsechat-v1.1.0-c3.apk").apply { writeText("active") }

        ApkUpdateManager.cleanupStaleApks(context, keepVersionCode = 3)

        assertTrue(!oldApk.exists())
        assertTrue(!partialApk.exists())
        assertTrue(activeApk.exists())
        activeApk.delete()
    }

    @Test
    fun `release admin workflow url builds cleanly`() {
        val cfg = ReleaseAdminConfig(
            githubOwner = "itxnaman",
            githubRepo = "pulsechat",
            workflowFile = "publish-android-update.yml"
        )
        assertEquals(
            "https://github.com/itxnaman/pulsechat/actions/workflows/publish-android-update.yml",
            cfg.buildWorkflowUrl()
        )
    }

    @Test
    fun `file size formatter formats bytes KB and MB`() {
        assertEquals("512 B", ApkUpdateManager.formatFileSize(512L))
        assertEquals("200 KB", ApkUpdateManager.formatFileSize(200L * 1024L))
        assertEquals("14.5 MB", ApkUpdateManager.formatFileSize((14.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `release info supports direct HTTPS downloadUrl alongside storagePath`() {
        val release = AppReleaseInfo(
            versionCode = 3,
            versionName = "1.2.0",
            storagePath = "releases/app-v1.2.0.apk",
            downloadUrl = "https://github.com/itxnaman/pulsechat/releases/download/v1.2.0/app-v1.2.0.apk",
            apkSize = 1024L,
            sha256 = "b".repeat(64)
        )
        assertTrue(release.downloadUrl.startsWith("https://"))
        assertEquals("releases/app-v1.2.0.apk", release.storagePath)
    }
}
