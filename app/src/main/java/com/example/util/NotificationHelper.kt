package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.prefs.AppPreferences
import com.example.service.PulseSyncService

object NotificationHelper {

    const val CHANNEL_MESSAGES = "pulsechat_messages"
    const val CHANNEL_REQUESTS = "pulsechat_requests"
    const val CHANNEL_CALLS = "pulsechat_calls_v2"
    const val CHANNEL_STUDY_TIMER = "pulsechat_study_timer"
    const val CHANNEL_SYNC_STATUS = "pulsechat_sync_status"
    const val CHANNEL_APP_UPDATES = "pulsechat_app_updates"

    const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
    const val EXTRA_OPEN_TAB = "extra_open_tab"
    const val EXTRA_CALL_ID = "extra_call_id"
    const val EXTRA_CALL_ACTION = "extra_call_action"
    const val EXTRA_OPEN_UPDATE = "extra_open_update"
    const val EXTRA_UPDATE_VERSION_CODE = "extra_update_version_code"

    const val CALL_ACTION_OPEN = "open"
    const val CALL_ACTION_ANSWER = "answer"
    const val CALL_ACTION_DECLINE = "decline"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val messagesChannel = NotificationChannel(
                CHANNEL_MESSAGES,
                "Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Incoming direct and group chat messages"
                enableVibration(true)
            }

            val requestsChannel = NotificationChannel(
                CHANNEL_REQUESTS,
                "Friend Requests",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "New friend invitations"
            }

            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val callsChannel = NotificationChannel(
                CHANNEL_CALLS,
                "Incoming Calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full-screen real-time voice calls"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 800L, 450L, 800L, 450L)
                setSound(ringtoneUri, audioAttrs)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }

            val timerChannel = NotificationChannel(
                CHANNEL_STUDY_TIMER,
                "Library Study Timer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ongoing background timer while studying or working out"
                setShowBadge(false)
            }

            val syncChannel = NotificationChannel(
                CHANNEL_SYNC_STATUS,
                "Background Messaging Connection",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps instant message and call alerts active when PulseChat is closed"
                setShowBadge(false)
                setSound(null, null)
            }

            val updatesChannel = NotificationChannel(
                CHANNEL_APP_UPDATES,
                "App Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when a new PulseChat release is available"
                enableVibration(true)
            }

            nm.createNotificationChannels(
                listOf(messagesChannel, requestsChannel, callsChannel, timerChannel, syncChannel, updatesChannel)
            )
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.canUseFullScreenIntent()
        } else {
            true
        }
    }

    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    fun showMessageNotification(
        context: Context,
        conversationId: String,
        title: String,
        body: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val hideSender = AppPreferences(context).settings.value.hideNotificationSender
        val displayTitle = if (hideSender) "PulseChat" else title
        val displayBody = if (hideSender) "You have a new message" else body

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CONVERSATION_ID, conversationId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (!hideSender) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(displayBody))
        }

        NotificationManagerCompat.from(context).notify(conversationId.hashCode(), builder.build())
    }

    fun showFriendRequestNotification(
        context: Context,
        requestId: String,
        fromDisplayName: String,
        fromUsername: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val hideSender = AppPreferences(context).settings.value.hideNotificationSender
        val displayTitle = if (hideSender) "PulseChat" else "New Friend Request"
        val displayBody = if (hideSender) {
            "You have a new friend request"
        } else {
            "$fromDisplayName (@$fromUsername) wants to connect with you"
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "requests")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_REQUESTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(requestId.hashCode(), notification)
    }

    fun showIncomingCallNotification(
        context: Context,
        callId: String,
        callerName: String,
        callType: String = "audio"
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val hideSender = AppPreferences(context).settings.value.hideNotificationSender
        val displayCaller = if (hideSender) "PulseChat" else callerName.ifBlank { "PulseChat User" }
        val callLabel = if (callType == "video") "Incoming video call" else "Incoming voice call"

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_ACTION, CALL_ACTION_OPEN)
        }
        val openPending = PendingIntent.getActivity(
            context,
            ("call_open_$callId").hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_ACTION, CALL_ACTION_ANSWER)
        }
        val answerPending = PendingIntent.getActivity(
            context,
            ("call_answer_$callId").hashCode(),
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, PulseSyncService::class.java).apply {
            action = PulseSyncService.ACTION_DECLINE_CALL
            putExtra(EXTRA_CALL_ID, callId)
        }
        val declinePending = PendingIntent.getService(
            context,
            ("call_decline_$callId").hashCode(),
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setName(displayCaller)
            .setImportant(true)
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(displayCaller)
            .setContentText(callLabel)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openPending)
            .setFullScreenIntent(openPending, true)
            .addPerson(callerPerson)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declinePending,
                    answerPending
                )
            )
            .build()

        NotificationManagerCompat.from(context).notify(callId.hashCode(), notification)
    }

    fun showAppUpdateNotification(
        context: Context,
        versionCode: Int,
        versionName: String,
        title: String = "New Update Available",
        message: String = "A new version of the app is ready. Tap to update."
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
            putExtra(EXTRA_UPDATE_VERSION_CODE, versionCode)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ("app_update_$versionCode").hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val detailLine = if (versionName.isNotBlank()) {
            "$message (v$versionName)"
        } else {
            message
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_APP_UPDATES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detailLine))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(99000 + versionCode, notification)
    }

    fun cancelNotification(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(key.hashCode())
    }
}
