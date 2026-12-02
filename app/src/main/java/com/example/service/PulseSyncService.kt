package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.prefs.AppPreferences
import com.example.data.repository.ChatRepository
import com.example.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Persistent RemoteMessaging foreground service that keeps Firestore real-time listeners
 * alive when PulseChat is closed or in the background so incoming messages, friend requests,
 * delivery receipts, and WhatsApp-style full-screen voice calls arrive immediately.
 */
class PulseSyncService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listenersJob: Job? = null
    private var ringtoneJob: Job? = null
    private var activeRingtone: Ringtone? = null
    private var ringingCallId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationHelper.ensureChannels(this)

        when (intent?.action) {
            ACTION_STOP -> {
                stopRingtone()
                listenersJob?.cancel()
                AppRuntimeState.syncServiceRunning = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_RINGING -> {
                stopRingtone()
                return START_STICKY
            }
            ACTION_DECLINE_CALL -> {
                val callId = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ID)
                stopRingtone()
                if (!callId.isNullOrBlank()) {
                    NotificationHelper.cancelNotification(this, callId)
                    AppRuntimeState.processScope.launch {
                        val repo = ChatRepository(applicationContext)
                        if (repo.currentUserId() != null) {
                            repo.updateCallStatus(callId, "rejected")
                        }
                    }
                }
                return START_STICKY
            }
        }

        val prefs = AppPreferences(this)
        val repo = ChatRepository(applicationContext)
        val uid = repo.currentUserId()
        if (uid == null || !prefs.settings.value.backgroundSyncEnabled) {
            AppRuntimeState.syncServiceRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        promoteToForeground(buildSyncNotification())
        AppRuntimeState.syncServiceRunning = true

        if (listenersJob == null || listenersJob?.isActive != true) {
            startRealtimeListeners(uid)
        }
        return START_STICKY
    }

    private fun startRealtimeListeners(uid: String) {
        listenersJob?.cancel()
        listenersJob = serviceScope.launch {
            val repo = ChatRepository(applicationContext)
            val prefs = AppPreferences(applicationContext)

            var blockedIds = emptySet<String>()
            launch {
                repo.observeBlockedUsers()
                    .catch { }
                    .collect { list ->
                        blockedIds = list.map { it.blockedUserId }.toSet()
                    }
            }

            // 1. Messages & Delivered Receipts Listener
            launch {
                var convInitialized = false
                var lastMessageTimes = emptyMap<String, Long>()
                val deliveredMarkedKeys = HashSet<String>()

                repo.observeConversations()
                    .catch { }
                    .collect { conversations ->
                        val currentMap = conversations.associate { conv ->
                            conv.id to (conv.lastMessageTimestamp?.toDate()?.time ?: 0L)
                        }

                        // Mark newly arrived incoming messages as "delivered" (double grey tick)
                        conversations.forEach { conv ->
                            val ts = currentMap[conv.id] ?: 0L
                            val isActiveOpenChat = AppRuntimeState.isAppInForeground &&
                                AppRuntimeState.activeConversationId == conv.id
                            val sender = conv.lastMessageSenderId
                            if (!isActiveOpenChat && sender.isNotBlank() && sender != uid && !blockedIds.contains(sender)) {
                                val key = "${conv.id}_$ts"
                                if (deliveredMarkedKeys.add(key)) {
                                    launch { repo.markConversationMessagesDelivered(conv.id) }
                                }
                            }
                        }

                        if (!convInitialized) {
                            if (conversations.isNotEmpty()) {
                                lastMessageTimes = currentMap
                            }
                            convInitialized = true
                            return@collect
                        }

                        if (prefs.settings.value.notifyMessages) {
                            conversations.forEach { conv ->
                                val prevTs = lastMessageTimes[conv.id] ?: 0L
                                val newTs = currentMap[conv.id] ?: 0L
                                val sender = conv.lastMessageSenderId
                                val isBlocked = conv.type == "direct" && blockedIds.contains(sender)
                                val isViewingThisChat = AppRuntimeState.isAppInForeground &&
                                    AppRuntimeState.activeConversationId == conv.id

                                if (newTs > prevTs &&
                                    sender.isNotBlank() &&
                                    sender != uid &&
                                    !isBlocked &&
                                    !isViewingThisChat
                                ) {
                                    val senderName = if (conv.type == "group") {
                                        conv.title.ifBlank { "Group Chat" }
                                    } else {
                                        conv.participantNames[sender] ?: conv.title.ifBlank { "New Message" }
                                    }
                                    NotificationHelper.showMessageNotification(
                                        context = applicationContext,
                                        conversationId = conv.id,
                                        title = senderName,
                                        body = conv.lastMessage
                                    )
                                }
                            }
                        }
                        lastMessageTimes = currentMap
                    }
            }

            // 2. Friend Requests Listener
            launch {
                var knownRequestIds: Set<String>? = null
                repo.observeIncomingFriendRequests()
                    .catch { }
                    .collect { requests ->
                        val currentIds = requests.map { it.id }.toSet()
                        val prev = knownRequestIds
                        if (prev == null) {
                            knownRequestIds = currentIds
                            return@collect
                        }
                        if (prefs.settings.value.notifyFriendRequests) {
                            requests.filter { !prev.contains(it.id) }.forEach { req ->
                                NotificationHelper.showFriendRequestNotification(
                                    context = applicationContext,
                                    requestId = req.id,
                                    fromDisplayName = req.fromDisplayName,
                                    fromUsername = req.fromUsername
                                )
                            }
                        }
                        knownRequestIds = currentIds
                    }
            }

            // 3. Incoming Voice/Video Calls Listener (WhatsApp-style popup + busy/waiting feedback)
            launch {
                val handledCallIds = HashSet<String>()
                repo.observeIncomingCalls()
                    .catch { }
                    .collect { calls ->
                        val incoming = calls.firstOrNull { it.status == "ringing" || it.status == "waiting" }
                        if (incoming == null) {
                            ringingCallId?.let { id ->
                                NotificationHelper.cancelNotification(applicationContext, id)
                            }
                            stopRingtone()
                            return@collect
                        }

                        // If already in another active call, respond busy immediately
                        val activeCall = AppRuntimeState.activeCallId
                        if (activeCall != null && activeCall != incoming.id) {
                            if (handledCallIds.add("busy_${incoming.id}")) {
                                launch { repo.updateCallStatus(incoming.id, "busy") }
                            }
                            return@collect
                        }

                        if (AppRuntimeState.activeCallId == incoming.id || !handledCallIds.add(incoming.id)) {
                            return@collect
                        }

                        // Signal back to caller that callee's device is reachable and waiting
                        if (incoming.status == "ringing") {
                            launch { repo.updateCallStatus(incoming.id, "waiting") }
                        }

                        if (prefs.settings.value.notifyCalls) {
                            NotificationHelper.showIncomingCallNotification(
                                context = applicationContext,
                                callId = incoming.id,
                                callerName = incoming.callerName.ifBlank { "PulseChat User" },
                                callType = incoming.callType
                            )
                            startRingtone(incoming.id)
                        }

                        // Launch incoming Call UI when app is backgrounded or closed
                        val callIntent = Intent(applicationContext, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(NotificationHelper.EXTRA_CALL_ID, incoming.id)
                            putExtra(NotificationHelper.EXTRA_CALL_ACTION, NotificationHelper.CALL_ACTION_OPEN)
                        }
                        try {
                            startActivity(callIntent)
                        } catch (_: Exception) {
                            // Android 14+ restricted background start falls back seamlessly to CallStyle fullScreenIntent
                        }
                    }
            }
        }
    }

    private fun startRingtone(callId: String) {
        stopRingtone()
        ringingCallId = callId
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(applicationContext, uri)
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ringtone.isLooping = true
                }
                ringtone.play()
                activeRingtone = ringtone
            }
        } catch (_: Exception) {
        }

        ringtoneJob = serviceScope.launch {
            delay(45_000L)
            stopRingtone()
            NotificationHelper.cancelNotification(applicationContext, callId)
        }
    }

    private fun stopRingtone() {
        ringtoneJob?.cancel()
        ringtoneJob = null
        ringingCallId = null
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {
        }
        activeRingtone = null
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildSyncNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            501,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NotificationHelper.CHANNEL_SYNC_STATUS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("PulseChat Connected")
            .setContentText("Listening for instant messages & incoming calls")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(openPending)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        AppRuntimeState.syncServiceRunning = false
        stopRingtone()
        listenersJob?.cancel()
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.example.action.PULSE_SYNC_START"
        const val ACTION_STOP = "com.example.action.PULSE_SYNC_STOP"
        const val ACTION_STOP_RINGING = "com.example.action.PULSE_STOP_RINGING"
        const val ACTION_DECLINE_CALL = "com.example.action.PULSE_DECLINE_CALL"
        private const val NOTIFICATION_ID = 3091

        fun startIfEnabled(context: Context) {
            val prefs = AppPreferences(context)
            if (!prefs.settings.value.backgroundSyncEnabled) return
            val repo = ChatRepository(context)
            if (repo.currentUserId() == null) return
            val intent = Intent(context, PulseSyncService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            if (!AppRuntimeState.syncServiceRunning) return
            val intent = Intent(context, PulseSyncService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                runCatching { context.stopService(Intent(context, PulseSyncService::class.java)) }
            }
        }

        fun stopRinging(context: Context) {
            if (!AppRuntimeState.syncServiceRunning) return
            val intent = Intent(context, PulseSyncService::class.java).apply {
                action = ACTION_STOP_RINGING
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
