package com.example.ota

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

sealed interface ApkValidationResult {
    data object Valid : ApkValidationResult
    data class Invalid(val reason: String) : ApkValidationResult
}

object ApkUpdateManager {

    private const val OTA_DIR_NAME = "ota_updates"

    fun otaDirectory(context: Context): File {
        return File(context.filesDir, OTA_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun targetApkFile(context: Context, release: AppReleaseInfo): File {
        val safeVersion = release.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(otaDirectory(context), "pulsechat-v${safeVersion}-c${release.versionCode}.apk")
    }

    fun cleanupStaleApks(context: Context, keepVersionCode: Int) {
        val dir = otaDirectory(context)
        dir.listFiles()?.forEach { file ->
            if (!file.name.contains("-c$keepVersionCode.") || file.name.endsWith(".part")) {
                runCatching { file.delete() }
            }
        }
    }

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedRelease: AppReleaseInfo
    ): ApkValidationResult {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return ApkValidationResult.Invalid("Downloaded APK file is missing or empty.")
        }

        if (expectedRelease.apkSize > 0L && apkFile.length() != expectedRelease.apkSize) {
            return ApkValidationResult.Invalid(
                "Downloaded file size (${apkFile.length()} B) does not match expected size (${expectedRelease.apkSize} B)."
            )
        }

        val expectedHash = expectedRelease.sha256.trim().lowercase(Locale.US)
        if (expectedHash.isBlank()) {
            return ApkValidationResult.Invalid("Release metadata is missing the SHA-256 verification checksum.")
        }

        val actualHash = runCatching { computeSha256Hex(apkFile) }.getOrElse {
            return ApkValidationResult.Invalid("Could not calculate SHA-256 checksum: ${it.message}")
        }
        if (actualHash != expectedHash) {
            return ApkValidationResult.Invalid(
                "APK integrity check failed (SHA-256 mismatch). Please retry the download."
            )
        }

        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            ?: return ApkValidationResult.Invalid("Downloaded file is not a valid Android APK package.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkValidationResult.Invalid(
                "Package ID mismatch (${archiveInfo.packageName} != ${context.packageName})."
            )
        }

        val archiveVersionCode = versionCodeCompat(archiveInfo)
        val currentVersionCode = BuildConfig.VERSION_CODE.toLong()
        if (archiveVersionCode <= currentVersionCode) {
            return ApkValidationResult.Invalid(
                "Downloaded APK version ($archiveVersionCode) is not newer than installed version ($currentVersionCode)."
            )
        }
        if (expectedRelease.versionCode > 0 && archiveVersionCode.toInt() != expectedRelease.versionCode) {
            return ApkValidationResult.Invalid(
                "APK version code ($archiveVersionCode) does not match release metadata (${expectedRelease.versionCode})."
            )
        }

        val apkCertDigests = signingCertSha256Set(archiveInfo)
        if (apkCertDigests.isEmpty()) {
            return ApkValidationResult.Invalid("Downloaded APK is unsigned and cannot be installed.")
        }

        val installedCertDigests = getInstalledSigningCertSha256Set(context)
        if (installedCertDigests.isNotEmpty() && apkCertDigests.intersect(installedCertDigests).isEmpty()) {
            return ApkValidationResult.Invalid(
                "Update signing key does not match the currently installed app. Android requires the same signing certificate to update in place."
            )
        }

        return ApkValidationResult.Valid
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                android.widget.Toast.makeText(
                    context,
                    "Open Settings -> Apps -> PulseChat -> Install unknown apps",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun launchSystemInstaller(context: Context, apkFile: File): Result<Unit> {
        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    @Suppress("DEPRECATION")
    private fun getPackageArchiveInfoCompat(pm: PackageManager, archivePath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.PackageInfoFlags.of(
                PackageManager.GET_SIGNING_CERTIFICATES.toLong()
            )
            pm.getPackageArchiveInfo(archivePath, flags)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledSigningCertSha256Set(context: Context): Set<String> {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
            signingCertSha256Set(info)
        } catch (_: Exception) {
            emptySet()
        }
    }

    @Suppress("DEPRECATION")
    private fun signingCertSha256Set(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            when {
                signingInfo == null -> info.signatures
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                else -> signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            md.digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun versionCodeCompat(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }
}
