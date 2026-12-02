package com.example.ota

import android.content.Context
import android.os.StatFs
import com.example.BuildConfig
import com.example.R
import com.example.util.NotificationHelper
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

class UpdateRepository(
    private val context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
    ),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance(),
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(),
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private val appContext = context.applicationContext
    private val auth = Firebase.auth
    private val installPrefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getOrCreateInstallationId(): String {
        val existing = installPrefs.getString(KEY_INSTALLATION_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "inst_${UUID.randomUUID().toString().replace("-", "")}"
        installPrefs.edit().putString(KEY_INSTALLATION_ID, created).apply()
        return created
    }

    fun savePendingFcmToken(token: String) {
        installPrefs.edit().putString(KEY_FCM_TOKEN, token).apply()
    }

    fun getLastNotifiedVersionCode(): Int = installPrefs.getInt(KEY_LAST_NOTIFIED_VERSION, 0)

    fun markVersionNotified(versionCode: Int) {
        installPrefs.edit().putInt(KEY_LAST_NOTIFIED_VERSION, versionCode).apply()
    }

    fun getDismissedOptionalVersionCode(): Int = installPrefs.getInt(KEY_DISMISSED_OPTIONAL_VERSION, 0)

    fun dismissOptionalVersion(versionCode: Int) {
        installPrefs.edit().putInt(KEY_DISMISSED_OPTIONAL_VERSION, versionCode).apply()
    }

    private fun requireSignedInUid(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in to check or download app updates.")
    }

    fun observeLatestRelease(): Flow<AppReleaseInfo?> = flow {
        requireSignedInUid()
        val docRef = db.collection("app_config").document("latest_release")
        val stream = docRef.snapshots().map { snap ->
            if (snap.exists()) {
                snap.toObject(AppReleaseInfo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
        }.catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            if (fsErr != null && fsErr.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                handleFirestoreError(fsErr, OperationType.GET, docRef.path)
            }
            emit(null)
        }
        stream.collect { emit(it) }
    }

    suspend fun fetchLatestRelease(): Result<AppReleaseInfo?> {
        val docRef = db.collection("app_config").document("latest_release")
        return try {
            requireSignedInUid()
            val snap = docRef.get().await()
            val release = if (snap.exists()) {
                snap.toObject(AppReleaseInfo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            Result.success(release)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun registerOrUpdateInstallation(fcmTokenOverride: String? = null): Result<Unit> {
        if (auth.currentUser == null) return Result.success(Unit)
        val installationId = getOrCreateInstallationId()
        val docRef = db.collection("app_installations").document(installationId)
        return try {
            val resolvedToken = when {
                !fcmTokenOverride.isNullOrBlank() -> {
                    savePendingFcmToken(fcmTokenOverride)
                    fcmTokenOverride
                }
                else -> runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
                    ?.also { savePendingFcmToken(it) }
                    ?: installPrefs.getString(KEY_FCM_TOKEN, "")
                    ?: ""
            }
            val notificationsAllowed = NotificationHelper.hasNotificationPermission(appContext)
            val payload = mutableMapOf<String, Any>(
                "installationId" to installationId,
                "currentVersionCode" to BuildConfig.VERSION_CODE,
                "devicePlatform" to "android",
                "notificationEnabled" to notificationsAllowed,
                "lastSeen" to FieldValue.serverTimestamp()
            )
            if (resolvedToken.isNotBlank()) {
                payload["fcmToken"] = resolvedToken
            }
            docRef.set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeIsReleaseAdmin(): Flow<Boolean> = callbackFlow {
        val user = auth.currentUser
        if (user == null) {
            trySend(false)
            awaitClose { }
            return@callbackFlow
        }

        val userEmail = user.email?.lowercase().orEmpty()
        var isClaimAdmin = false
        user.getIdToken(false).addOnSuccessListener { result ->
            isClaimAdmin = result.claims["admin"] == true
            if (isClaimAdmin || PRIMARY_BOOTSTRAP_ADMIN_EMAILS.contains(userEmail)) {
                trySend(true)
            }
        }

        if (PRIMARY_BOOTSTRAP_ADMIN_EMAILS.contains(userEmail)) {
            trySend(true)
        }

        val adminRef = db.collection("app_config").document("admin")
        val reg = adminRef.addSnapshotListener { snap, error ->
            if (error != null) {
                trySend(isClaimAdmin || PRIMARY_BOOTSTRAP_ADMIN_EMAILS.contains(userEmail))
                return@addSnapshotListener
            }
            val cfg = snap?.toObject(ReleaseAdminConfig::class.java)
            val emailMatch = userEmail.isNotBlank() &&
                (cfg?.adminEmails?.any { it.equals(userEmail, ignoreCase = true) } == true)
            val uidMatch = cfg?.adminUids?.contains(user.uid) == true
            val primaryMatch = PRIMARY_BOOTSTRAP_ADMIN_EMAILS.contains(userEmail)
            trySend(isClaimAdmin || emailMatch || uidMatch || primaryMatch)
        }

        awaitClose { reg.remove() }
    }

    fun observeAdminConfig(): Flow<ReleaseAdminConfig?> = flow {
        requireSignedInUid()
        val ref = db.collection("app_config").document("admin")
        val stream = ref.snapshots().map { snap ->
            if (snap.exists()) snap.toObject(ReleaseAdminConfig::class.java) else ReleaseAdminConfig()
        }.catch { error ->
            if (error is CancellationException) throw error
            emit(null)
        }
        stream.collect { emit(it) }
    }

    fun observeRegisteredInstallationsCount(): Flow<Int> = flow {
        requireSignedInUid()
        val colRef = db.collection("app_installations")
        val stream = colRef.snapshots().map { snap ->
            snap.size()
        }.catch { error ->
            if (error is CancellationException) throw error
            emit(0)
        }
        stream.collect { emit(it) }
    }

    fun observeReleaseHistory(): Flow<List<AppReleaseInfo>> = flow {
        requireSignedInUid()
        val query = db.collection("app_config")
            .document("latest_release")
            .collection("history")
            .orderBy("versionCode", Query.Direction.DESCENDING)
            .limit(15)
        val stream = query.snapshots().map { snap ->
            snap.toObjects(AppReleaseInfo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.catch { error ->
            if (error is CancellationException) throw error
            emit(emptyList())
        }
        stream.collect { emit(it) }
    }

    suspend fun saveAdminGitHubRepoConfig(
        githubOwner: String,
        githubRepo: String,
        workflowFile: String = "publish-android-update.yml"
    ): Result<Unit> {
        val uid = requireSignedInUid()
        val email = auth.currentUser?.email.orEmpty()
        val adminRef = db.collection("app_config").document("admin")
        return try {
            val snap = adminRef.get().await()
            val existing = snap.toObject(ReleaseAdminConfig::class.java)
            val emails = ((existing?.adminEmails ?: emptyList()) + email + PRIMARY_BOOTSTRAP_ADMIN_EMAILS)
                .filter { it.isNotBlank() }
                .distinct()
            val uids = ((existing?.adminUids ?: emptyList()) + uid).distinct()
            adminRef.set(
                mapOf(
                    "adminEmails" to emails,
                    "adminUids" to uids,
                    "githubOwner" to githubOwner.trim(),
                    "githubRepo" to githubRepo.trim(),
                    "workflowFile" to workflowFile.trim().ifBlank { "publish-android-update.yml" },
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, adminRef.path)
            Result.failure(e)
        }
    }

    suspend fun triggerReleaseWorkflowViaBackend(
        versionName: String,
        releaseNotes: String,
        mandatory: Boolean
    ): Result<String> {
        return try {
            requireSignedInUid()
            val data = hashMapOf(
                "versionName" to versionName.trim(),
                "releaseNotes" to releaseNotes.trim(),
                "updateType" to if (mandatory) "mandatory" else "optional"
            )
            val result = functions
                .getHttpsCallable("triggerReleaseWorkflow")
                .call(data)
                .await()
            @Suppress("UNCHECKED_CAST")
            val payload = result.data as? Map<String, Any?>
            val dispatched = payload?.get("dispatched") as? Boolean ?: false
            val workflowUrl = payload?.get("workflowUrl") as? String ?: ""
            if (dispatched) {
                Result.success(workflowUrl)
            } else {
                Result.failure(IllegalStateException("Backend did not confirm workflow dispatch."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage ?: "Cloud Function 'triggerReleaseWorkflow' is not deployed or failed."
                )
            )
        }
    }

    suspend fun rollbackToPreviousRelease(targetRelease: AppReleaseInfo): Result<Unit> {
        val docRef = db.collection("app_config").document("latest_release")
        return try {
            requireSignedInUid()
            docRef.set(
                mapOf(
                    "versionCode" to targetRelease.versionCode,
                    "versionName" to targetRelease.versionName,
                    "releaseNotes" to targetRelease.releaseNotes,
                    "storagePath" to targetRelease.storagePath,
                    "downloadUrl" to targetRelease.downloadUrl,
                    "apkSize" to targetRelease.apkSize,
                    "sha256" to targetRelease.sha256,
                    "mandatory" to targetRelease.mandatory,
                    "minimumSupportedVersionCode" to targetRelease.minimumSupportedVersionCode,
                    "releaseStatus" to "published",
                    "workflowUrl" to targetRelease.workflowUrl,
                    "lastBuildResult" to "rolled_back_by_admin",
                    "lastBuildAt" to targetRelease.lastBuildAt,
                    "publishedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun downloadReleaseApk(
        release: AppReleaseInfo,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<File> {
        return try {
            requireSignedInUid()
            val hasDownloadUrl = release.downloadUrl.trim().startsWith("https://")
            if (!hasDownloadUrl && release.storagePath.isBlank()) {
                return Result.failure(IllegalArgumentException("Release APK location is missing."))
            }

            val dir = ApkUpdateManager.otaDirectory(appContext)
            val stat = StatFs(dir.absolutePath)
            val requiredBytes = (release.apkSize.takeIf { it > 0L } ?: (30L * 1024 * 1024)) * 12 / 10
            if (stat.availableBytes < requiredBytes) {
                return Result.failure(
                    IllegalStateException(
                        "Not enough storage space. Need at least ${ApkUpdateManager.formatFileSize(requiredBytes)} free."
                    )
                )
            }

            val finalFile = ApkUpdateManager.targetApkFile(appContext, release)
            val partFile = File(dir, "${finalFile.name}.part")
            if (partFile.exists()) {
                partFile.delete()
            }

            if (hasDownloadUrl) {
                downloadViaHttps(
                    url = release.downloadUrl.trim(),
                    destination = partFile,
                    expectedTotalBytes = release.apkSize,
                    onProgress = onProgress
                )
            } else {
                val ref = storage.reference.child(release.storagePath.trimStart('/'))
                val downloadTask = ref.getFile(partFile)
                downloadTask.addOnProgressListener { snapshot ->
                    val total = if (snapshot.totalByteCount > 0L) snapshot.totalByteCount else release.apkSize
                    onProgress(snapshot.bytesTransferred, total)
                }

                downloadTask.await()
            }

            if (finalFile.exists()) {
                finalFile.delete()
            }
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            ApkUpdateManager.cleanupStaleApks(appContext, keepVersionCode = release.versionCode)
            Result.success(finalFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StorageException) {
            val friendly = when (e.errorCode) {
                StorageException.ERROR_NOT_AUTHENTICATED, StorageException.ERROR_NOT_AUTHORIZED ->
                    "You are not authorized to download updates. Sign in and retry."
                StorageException.ERROR_OBJECT_NOT_FOUND ->
                    "Release APK was not found in Firebase Storage (${release.storagePath})."
                else -> e.localizedMessage ?: "Download interrupted due to a network or storage error."
            }
            Result.failure(IllegalStateException(friendly, e))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to download APK.", e))
        }
    }

    private suspend fun downloadViaHttps(
        url: String,
        destination: File,
        expectedTotalBytes: Long,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.android.package-archive, application/octet-stream")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val hint = if (response.code == 404) {
                    "Release APK download returned 404. If hosted on GitHub Releases, make sure the repository is Public and the release asset exists."
                } else {
                    "Release APK download failed (HTTP ${response.code})."
                }
                throw IllegalStateException(hint)
            }

            val body = response.body ?: throw IllegalStateException("Empty download response from server.")
            val contentLength = body.contentLength().takeIf { it > 0L } ?: expectedTotalBytes
            val buffer = ByteArray(64 * 1024)
            var downloaded = 0L

            body.byteStream().use { input ->
                FileOutputStream(destination).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, contentLength)
                    }
                    output.flush()
                }
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "pulsechat_ota_prefs"
        private const val KEY_INSTALLATION_ID = "installation_id"
        private const val KEY_FCM_TOKEN = "fcm_token"
        private const val KEY_LAST_NOTIFIED_VERSION = "last_notified_version_code"
        private const val KEY_DISMISSED_OPTIONAL_VERSION = "dismissed_optional_version_code"

        private val PRIMARY_BOOTSTRAP_ADMIN_EMAILS = setOf("itx.naman@gmail.com")
    }
}
