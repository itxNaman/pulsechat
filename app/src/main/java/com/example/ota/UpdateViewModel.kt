package com.example.ota

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UpdateViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val repository = UpdateRepository(application.applicationContext)

    val latestRelease: StateFlow<AppReleaseInfo?> = repository.observeLatestRelease()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val isReleaseAdmin: StateFlow<Boolean> = repository.observeIsReleaseAdmin()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val adminConfig: StateFlow<ReleaseAdminConfig?> = repository.observeAdminConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val registeredInstallationsCount: StateFlow<Int> = repository.observeRegisteredInstallationsCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val releaseHistory: StateFlow<List<AppReleaseInfo>> = repository.observeReleaseHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _downloadState = MutableStateFlow<OtaDownloadState>(OtaDownloadState.Idle)
    val downloadState: StateFlow<OtaDownloadState> = _downloadState.asStateFlow()

    private val _manualDialogOpen = MutableStateFlow(false)
    private val _dismissedOptionalVersion = MutableStateFlow(repository.getDismissedOptionalVersionCode())

    private val _adminFeedback = MutableStateFlow<String?>(null)
    val adminFeedback: StateFlow<String?> = _adminFeedback.asStateFlow()

    private val _isDispatchingWorkflow = MutableStateFlow(false)
    val isDispatchingWorkflow: StateFlow<Boolean> = _isDispatchingWorkflow.asStateFlow()

    val isUpdateAvailable: StateFlow<Boolean> = latestRelease
        .combine(_dismissedOptionalVersion) { release, _ ->
            isEligibleUpdate(release)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val isMandatoryUpdate: StateFlow<Boolean> = latestRelease
        .combine(_dismissedOptionalVersion) { release, _ ->
            isMandatoryForCurrentApp(release)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val shouldShowUpdateDialog: StateFlow<Boolean> = combine(
        latestRelease,
        _manualDialogOpen,
        _dismissedOptionalVersion,
        _downloadState
    ) { release, manualOpen, dismissedVersion, dlState ->
        if (!isEligibleUpdate(release)) {
            false
        } else if (manualOpen || dlState !is OtaDownloadState.Idle) {
            true
        } else if (isMandatoryForCurrentApp(release)) {
            true
        } else {
            (release?.versionCode ?: 0) > dismissedVersion
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    init {
        syncInstallation()
    }

    fun syncInstallation() {
        viewModelScope.launch {
            repository.registerOrUpdateInstallation()
        }
    }

    fun openUpdateDialogFromNotificationOrSettings() {
        _manualDialogOpen.value = true
        viewModelScope.launch {
            repository.fetchLatestRelease()
        }
    }

    fun checkForUpdatesManually(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val res = repository.fetchLatestRelease()
            if (res.isFailure) {
                onResult(res.exceptionOrNull()?.message ?: "Could not check for updates.")
            } else {
                val release = res.getOrNull()
                if (isEligibleUpdate(release)) {
                    _manualDialogOpen.value = true
                    onResult("Update v${release!!.versionName} is available!")
                } else {
                    onResult("You are on the latest version (v${BuildConfig.VERSION_NAME}).")
                }
            }
        }
    }

    fun dismissOptionalDialog() {
        val release = latestRelease.value
        if (release != null && !isMandatoryForCurrentApp(release)) {
            repository.dismissOptionalVersion(release.versionCode)
            _dismissedOptionalVersion.value = release.versionCode
            _manualDialogOpen.value = false
            if (_downloadState.value !is OtaDownloadState.Downloading) {
                _downloadState.value = OtaDownloadState.Idle
            }
        }
    }

    fun startUpdateDownloadAndInstall() {
        val release = latestRelease.value ?: return
        val appContext = getApplication<Application>().applicationContext

        viewModelScope.launch {
            val existingFile = ApkUpdateManager.targetApkFile(appContext, release)
            if (existingFile.exists() && existingFile.length() > 0L) {
                _downloadState.value = OtaDownloadState.Verifying("Verifying cached APK...")
                val existingCheck = withContext(Dispatchers.IO) {
                    ApkUpdateManager.verifyDownloadedApk(appContext, existingFile, release)
                }
                if (existingCheck is ApkValidationResult.Valid) {
                    proceedToInstall(existingFile, release)
                    return@launch
                } else {
                    runCatching { existingFile.delete() }
                }
            }

            _downloadState.value = OtaDownloadState.Downloading(
                bytesDownloaded = 0L,
                totalBytes = release.apkSize,
                progress = 0f,
                statusText = "Connecting to secure release storage..."
            )

            val dlResult = repository.downloadReleaseApk(release) { bytes, total ->
                val pct = if (total > 0L) (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _downloadState.value = OtaDownloadState.Downloading(
                    bytesDownloaded = bytes,
                    totalBytes = total,
                    progress = pct,
                    statusText = "Downloading v${release.versionName}..."
                )
            }

            if (dlResult.isFailure) {
                _downloadState.value = OtaDownloadState.Error(
                    message = dlResult.exceptionOrNull()?.message ?: "Download failed. Check your connection.",
                    retryable = true
                )
                return@launch
            }

            val apkFile = dlResult.getOrThrow()
            _downloadState.value = OtaDownloadState.Verifying("Verifying SHA-256 & signing certificate...")

            val verification = withContext(Dispatchers.IO) {
                ApkUpdateManager.verifyDownloadedApk(appContext, apkFile, release)
            }

            when (verification) {
                is ApkValidationResult.Invalid -> {
                    runCatching { apkFile.delete() }
                    _downloadState.value = OtaDownloadState.Error(
                        message = verification.reason,
                        retryable = true
                    )
                }
                is ApkValidationResult.Valid -> {
                    proceedToInstall(apkFile, release)
                }
            }
        }
    }

    fun recheckInstallPermissionAndLaunch() {
        val currentState = _downloadState.value
        val appContext = getApplication<Application>().applicationContext
        val (apkFile, release) = when (currentState) {
            is OtaDownloadState.NeedsInstallPermission -> currentState.apkFile to currentState.release
            is OtaDownloadState.ReadyToInstall -> currentState.apkFile to currentState.release
            else -> return
        }
        if (ApkUpdateManager.canRequestPackageInstalls(appContext)) {
            proceedToInstall(apkFile, release)
        }
    }

    private fun proceedToInstall(apkFile: java.io.File, release: AppReleaseInfo) {
        val appContext = getApplication<Application>().applicationContext
        if (!ApkUpdateManager.canRequestPackageInstalls(appContext)) {
            _downloadState.value = OtaDownloadState.NeedsInstallPermission(apkFile, release)
            return
        }

        _downloadState.value = OtaDownloadState.ReadyToInstall(apkFile, release)
        val launchRes = ApkUpdateManager.launchSystemInstaller(appContext, apkFile)
        if (launchRes.isFailure) {
            _downloadState.value = OtaDownloadState.Error(
                message = launchRes.exceptionOrNull()?.localizedMessage
                    ?: "Could not open Android package installer.",
                retryable = true
            )
        }
    }

    fun saveGitHubRepoSettings(owner: String, repo: String) {
        viewModelScope.launch {
            val res = repository.saveAdminGitHubRepoConfig(owner, repo)
            _adminFeedback.value = if (res.isSuccess) {
                "GitHub workflow repository saved."
            } else {
                res.exceptionOrNull()?.message ?: "Failed to save repository config."
            }
        }
    }

    fun triggerReleaseViaServer(
        versionName: String,
        releaseNotes: String,
        mandatory: Boolean
    ) {
        viewModelScope.launch {
            _isDispatchingWorkflow.value = true
            _adminFeedback.value = null
            val res = repository.triggerReleaseWorkflowViaBackend(versionName, releaseNotes, mandatory)
            _isDispatchingWorkflow.value = false
            _adminFeedback.value = if (res.isSuccess) {
                "GitHub release workflow triggered cleanly! Track progress in GitHub Actions."
            } else {
                res.exceptionOrNull()?.message ?: "Could not trigger release workflow."
            }
        }
    }

    fun rollbackToRelease(release: AppReleaseInfo) {
        viewModelScope.launch {
            val res = repository.rollbackToPreviousRelease(release)
            _adminFeedback.value = if (res.isSuccess) {
                "Rolled back latest release pointer to v${release.versionName} (${release.versionCode})."
            } else {
                res.exceptionOrNull()?.message ?: "Rollback failed."
            }
        }
    }

    fun clearAdminFeedback() {
        _adminFeedback.value = null
    }

    private fun isEligibleUpdate(release: AppReleaseInfo?): Boolean {
        if (release == null) return false
        if (release.releaseStatus != "published") return false
        return release.versionCode > BuildConfig.VERSION_CODE
    }

    private fun isMandatoryForCurrentApp(release: AppReleaseInfo?): Boolean {
        if (release == null || !isEligibleUpdate(release)) return false
        return release.mandatory || BuildConfig.VERSION_CODE < release.minimumSupportedVersionCode
    }
}
