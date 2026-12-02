package com.example.service

import com.example.BuildConfig
import com.example.ota.UpdateRepository
import com.example.util.NotificationHelper
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch

class PulseFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val repo = UpdateRepository(applicationContext)
        repo.savePendingFcmToken(token)
        AppRuntimeState.processScope.launch {
            repo.registerOrUpdateInstallation(fcmTokenOverride = token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val type = data["type"]
        if (type != "app_update") return

        val incomingVersionCode = data["versionCode"]?.toIntOrNull() ?: return
        val incomingVersionName = data["versionName"].orEmpty()
        if (incomingVersionCode <= BuildConfig.VERSION_CODE) return

        val repo = UpdateRepository(applicationContext)
        if (repo.getLastNotifiedVersionCode() >= incomingVersionCode) {
            return
        }
        repo.markVersionNotified(incomingVersionCode)

        val title = remoteMessage.notification?.title?.ifBlank { null }
            ?: data["title"]?.ifBlank { null }
            ?: "New Update Available"
        val body = remoteMessage.notification?.body?.ifBlank { null }
            ?: data["body"]?.ifBlank { null }
            ?: "A new version of the app is ready. Tap to update."

        NotificationHelper.showAppUpdateNotification(
            context = applicationContext,
            versionCode = incomingVersionCode,
            versionName = incomingVersionName,
            title = title,
            message = body
        )
    }
}
