package com.example.ota

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.io.File

@Keep
@IgnoreExtraProperties
data class AppReleaseInfo(
    @DocumentId val id: String = "",
    val versionCode: Int = 0,
    val versionName: String = "",
    val releaseNotes: String = "",
    val storagePath: String = "",
    val downloadUrl: String = "",
    val apkSize: Long = 0L,
    val sha256: String = "",
    val mandatory: Boolean = false,
    @ServerTimestamp val publishedAt: Timestamp? = null,
    val minimumSupportedVersionCode: Int = 1,
    val releaseStatus: String = "published",
    val workflowUrl: String = "",
    val lastBuildResult: String = "",
    val lastBuildAt: String = ""
)

@Keep
@IgnoreExtraProperties
data class AppInstallationRecord(
    @DocumentId val id: String = "",
    val installationId: String = "",
    val fcmToken: String = "",
    val currentVersionCode: Int = 0,
    val devicePlatform: String = "android",
    @ServerTimestamp val lastSeen: Timestamp? = null,
    val notificationEnabled: Boolean = true
)

@Keep
@IgnoreExtraProperties
data class ReleaseAdminConfig(
    @DocumentId val id: String = "",
    val adminEmails: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val githubOwner: String = "",
    val githubRepo: String = "",
    val workflowFile: String = "publish-android-update.yml"
) {
    fun buildWorkflowUrl(): String {
        val cleanOwner = githubOwner.trim()
        val cleanRepo = githubRepo.trim()
        val cleanWorkflow = workflowFile.trim().ifBlank { "publish-android-update.yml" }
        return if (cleanOwner.isNotBlank() && cleanRepo.isNotBlank()) {
            "https://github.com/$cleanOwner/$cleanRepo/actions/workflows/$cleanWorkflow"
        } else {
            ""
        }
    }
}

sealed interface OtaDownloadState {
    data object Idle : OtaDownloadState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val progress: Float,
        val statusText: String
    ) : OtaDownloadState

    data class Verifying(val stage: String) : OtaDownloadState
    data class ReadyToInstall(val apkFile: File, val release: AppReleaseInfo) : OtaDownloadState
    data class NeedsInstallPermission(val apkFile: File, val release: AppReleaseInfo) : OtaDownloadState
    data class Error(val message: String, val retryable: Boolean = true) : OtaDownloadState
}
