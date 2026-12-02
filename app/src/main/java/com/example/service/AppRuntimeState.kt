package com.example.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-wide runtime state shared between MainActivity, Compose UI,
 * and PulseSyncService so background notifications, incoming calls, and
 * foreground/background presence never duplicate or get lost on Activity stop.
 */
object AppRuntimeState {
    val processScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var activeConversationId: String? = null

    @Volatile
    var activeCallId: String? = null

    @Volatile
    var syncServiceRunning: Boolean = false
}
