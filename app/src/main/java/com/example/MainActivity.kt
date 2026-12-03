package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.ChatPrefs
import com.example.data.model.ProfileState
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserSettingsState
import com.example.data.repository.ChatRepository
import com.example.ota.AdminReleaseControlScreen
import com.example.ota.UpdateAvailableDialog
import com.example.ota.UpdateViewModel
import com.example.service.AppRuntimeState
import com.example.service.PulseSyncService
import com.example.service.StudyTimerController
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.call.CallScreen
import com.example.ui.chat.ChatLockDialog
import com.example.ui.chat.ChatLockSessionManager
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ConversationListScreen
import com.example.ui.profile.CompleteProfileScreen
import com.example.ui.profile.ProfileSetupDialog
import com.example.data.music.SpotifyService
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.MusicClipPlayer
import com.example.util.FocusSoundscapePlayer
import com.example.util.NotificationHelper
import com.example.util.VoiceNotePlayer
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class MainActivity : ComponentActivity() {
    private val deepLinkConversationId = mutableStateOf<String?>(null)
    private val deepLinkOpenTab = mutableStateOf<String?>(null)
    private val deepLinkCallId = mutableStateOf<String?>(null)
    private val deepLinkCallAction = mutableStateOf<String?>(null)
    private val deepLinkOpenUpdate = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        handleIncomingIntent(intent)

        setContent {
            val context = LocalContext.current
            val preferences = remember { AppPreferences(context) }
            val settingsState by preferences.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settingsState.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            MyApplicationTheme(
                darkTheme = darkTheme,
                circadianEnabled = settingsState.circadianLightingEnabled,
                circadianMode = settingsState.circadianMode,
                hapticsEnabled = settingsState.ambientHapticsEnabled
            ) {
                PulseChatApp(
                    preferences = preferences,
                    settingsState = settingsState,
                    isDarkTheme = darkTheme,
                    deepLinkConversationId = deepLinkConversationId.value,
                    deepLinkOpenTab = deepLinkOpenTab.value,
                    deepLinkCallId = deepLinkCallId.value,
                    deepLinkCallAction = deepLinkCallAction.value,
                    deepLinkOpenUpdate = deepLinkOpenUpdate.value,
                    onConsumeDeepLink = {
                        deepLinkConversationId.value = null
                        deepLinkOpenTab.value = null
                        deepLinkCallId.value = null
                        deepLinkCallAction.value = null
                        deepLinkOpenUpdate.value = false
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!intent.getStringExtra("FIREBASE_APPCHECK_DEBUG_TOKEN").isNullOrEmpty()) {
            configureAppCheck(this, intent)
        }
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val dataUri = intent.data
        if (dataUri != null && dataUri.scheme == "pulsechat" && dataUri.host == "spotify-callback") {
            AppRuntimeState.processScope.launch {
                val res = SpotifyService.handleAuthCallback(dataUri, AppPreferences(this@MainActivity))
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    val msg = if (res.isSuccess) {
                        "Connected to Spotify (${res.getOrNull()})"
                    } else {
                        res.exceptionOrNull()?.message ?: "Spotify sign-in failed."
                    }
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
            deepLinkOpenTab.value = "library"
            return
        }
        deepLinkConversationId.value = intent.getStringExtra(NotificationHelper.EXTRA_CONVERSATION_ID)
        deepLinkOpenTab.value = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        deepLinkCallId.value = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ID)
        deepLinkCallAction.value = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ACTION)
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_OPEN_UPDATE, false) ||
            intent.getStringExtra("type") == "app_update"
        ) {
            deepLinkOpenUpdate.value = true
        }
    }
}

@Composable
fun PulseChatApp(
    preferences: AppPreferences,
    settingsState: UserSettingsState,
    isDarkTheme: Boolean,
    deepLinkConversationId: String?,
    deepLinkOpenTab: String?,
    deepLinkCallId: String?,
    deepLinkCallAction: String?,
    deepLinkOpenUpdate: Boolean,
    onConsumeDeepLink: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var authUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            authUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    if (authUser == null) {
        AuthScreen(
            onAuthSuccess = {
                authUser = Firebase.auth.currentUser
            }
        )
    } else {
        val currentUid = authUser!!.uid
        key(currentUid) {
            val repository = remember(currentUid) {
                ChatRepository(context)
            }

            AuthenticatedChatFlow(
                currentUserId = currentUid,
                repository = repository,
                preferences = preferences,
                settingsState = settingsState,
                isDarkTheme = isDarkTheme,
                deepLinkConversationId = deepLinkConversationId,
                deepLinkOpenTab = deepLinkOpenTab,
                deepLinkCallId = deepLinkCallId,
                deepLinkCallAction = deepLinkCallAction,
                deepLinkOpenUpdate = deepLinkOpenUpdate,
                onConsumeDeepLink = onConsumeDeepLink,
                onSignOut = {
                    ChatLockSessionManager.relock(currentUid)
                    AppRuntimeState.isAppInForeground = false
                    AppRuntimeState.activeConversationId = null
                    AppRuntimeState.activeCallId = null
                    MusicClipPlayer.stop()
                    FocusSoundscapePlayer.stop()
                    PulseSyncService.stop(context)
                    val credManager = CredentialManager.create(context)
                    signOutUser(
                        context = context,
                        credentialManager = credManager,
                        scope = scope,
                        beforeSignOut = {
                            repository.updatePresence("offline")
                        },
                        onSignOutComplete = {
                            authUser = null
                        }
                    )
                }
            )
        }
    }
}

@Composable
fun AuthenticatedChatFlow(
    currentUserId: String,
    repository: ChatRepository,
    preferences: AppPreferences,
    settingsState: UserSettingsState,
    isDarkTheme: Boolean,
    deepLinkConversationId: String?,
    deepLinkOpenTab: String?,
    deepLinkCallId: String?,
    deepLinkCallAction: String?,
    deepLinkOpenUpdate: Boolean,
    onConsumeDeepLink: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val updateViewModel: UpdateViewModel = viewModel(key = "ota_$currentUserId")
    val latestRelease by updateViewModel.latestRelease.collectAsStateWithLifecycle()
    val isReleaseAdmin by updateViewModel.isReleaseAdmin.collectAsStateWithLifecycle()
    val adminConfig by updateViewModel.adminConfig.collectAsStateWithLifecycle()
    val registeredInstallationsCount by updateViewModel.registeredInstallationsCount.collectAsStateWithLifecycle()
    val releaseHistory by updateViewModel.releaseHistory.collectAsStateWithLifecycle()
    val otaDownloadState by updateViewModel.downloadState.collectAsStateWithLifecycle()
    val isUpdateAvailable by updateViewModel.isUpdateAvailable.collectAsStateWithLifecycle()
    val isMandatoryUpdate by updateViewModel.isMandatoryUpdate.collectAsStateWithLifecycle()
    val shouldShowUpdateDialog by updateViewModel.shouldShowUpdateDialog.collectAsStateWithLifecycle()
    val isDispatchingWorkflow by updateViewModel.isDispatchingWorkflow.collectAsStateWithLifecycle()
    val adminFeedback by updateViewModel.adminFeedback.collectAsStateWithLifecycle()

    var profileRetryKey by remember(currentUserId) { mutableIntStateOf(0) }

    val profileState by remember(currentUserId, profileRetryKey) {
        repository.observeCurrentUserProfileState()
    }.collectAsStateWithLifecycle(initialValue = ProfileState.Loading)

    val chatPrefs by remember(currentUserId, profileRetryKey) {
        repository.observeChatPrefs()
    }.collectAsStateWithLifecycle(initialValue = ChatPrefs(userId = currentUserId))

    var showProfileEditor by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }
    var showAdminReleaseScreen by remember { mutableStateOf(false) }
    var activeConversationId by remember { mutableStateOf<String?>(null) }
    var activeCallId by remember { mutableStateOf<String?>(null) }
    var activeHomeTab by remember { mutableIntStateOf(0) }
    var pendingUnlockConversationId by remember { mutableStateOf<String?>(null) }
    var pendingLockToggleAction by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(activeConversationId) {
        AppRuntimeState.activeConversationId = activeConversationId
    }

    LaunchedEffect(activeCallId) {
        AppRuntimeState.activeCallId = activeCallId
        if (activeCallId != null) {
            MusicClipPlayer.stop()
            VoiceNotePlayer.stop()
            FocusSoundscapePlayer.pause()
        }
        val activity = context.findActivity() ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(activeCallId != null)
            activity.setTurnScreenOn(activeCallId != null)
        }
    }

    LaunchedEffect(currentUserId, settingsState.backgroundSyncEnabled) {
        StudyTimerController.syncFromPrefs(context)
        if (settingsState.backgroundSyncEnabled) {
            PulseSyncService.startIfEnabled(context)
        } else {
            PulseSyncService.stop(context)
        }
    }

    // Apply notification / full-screen call / OTA update deep-links
    LaunchedEffect(
        deepLinkConversationId,
        deepLinkOpenTab,
        deepLinkCallId,
        deepLinkCallAction,
        deepLinkOpenUpdate,
        profileState
    ) {
        if (profileState is ProfileState.Ready) {
            when {
                deepLinkOpenUpdate -> {
                    showSettingsScreen = false
                    showAdminReleaseScreen = false
                    updateViewModel.openUpdateDialogFromNotificationOrSettings()
                    onConsumeDeepLink()
                }
                deepLinkCallId != null -> {
                    PulseSyncService.stopRinging(context)
                    NotificationHelper.cancelNotification(context, deepLinkCallId)
                    activeCallId = deepLinkCallId
                    if (deepLinkCallAction == NotificationHelper.CALL_ACTION_ANSWER) {
                        AppRuntimeState.processScope.launch {
                            repository.updateCallStatus(deepLinkCallId, "accepted")
                        }
                    }
                    onConsumeDeepLink()
                }
                deepLinkConversationId != null -> {
                    if (chatPrefs.lockedConversationIds.contains(deepLinkConversationId) &&
                        !ChatLockSessionManager.isUnlocked(currentUserId)
                    ) {
                        pendingUnlockConversationId = deepLinkConversationId
                    } else {
                        activeConversationId = deepLinkConversationId
                    }
                    showSettingsScreen = false
                    onConsumeDeepLink()
                }
                deepLinkOpenTab == "library" -> {
                    activeHomeTab = 1
                    activeConversationId = null
                    showSettingsScreen = false
                    onConsumeDeepLink()
                }
                deepLinkOpenTab == "calls" -> {
                    activeHomeTab = 2
                    activeConversationId = null
                    showSettingsScreen = false
                    onConsumeDeepLink()
                }
                deepLinkOpenTab == "requests" -> {
                    activeHomeTab = 0
                    activeConversationId = null
                    showSettingsScreen = false
                    onConsumeDeepLink()
                }
            }
        }
    }

    // Request POST_NOTIFICATIONS once profile is ready on Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(profileState) {
        if (profileState is ProfileState.Ready && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Strict foreground/background presence: ON_START -> online, ON_STOP -> immediately offline!
    DisposableEffect(lifecycleOwner, currentUserId) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    AppRuntimeState.isAppInForeground = true
                    PulseSyncService.startIfEnabled(context)
                    updateViewModel.syncInstallation()
                    AppRuntimeState.processScope.launch {
                        repository.updatePresence("online")
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    AppRuntimeState.isAppInForeground = false
                    MusicClipPlayer.stop()
                    if (!StudyTimerController.timerState.value.isRunning) {
                        FocusSoundscapePlayer.pause()
                    }
                    AppRuntimeState.processScope.launch {
                        repository.updatePresence("offline")
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            AppRuntimeState.isAppInForeground = true
            AppRuntimeState.processScope.launch { repository.updatePresence("online") }
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            AppRuntimeState.isAppInForeground = false
            MusicClipPlayer.stop()
            FocusSoundscapePlayer.stop()
            AppRuntimeState.processScope.launch { repository.updatePresence("offline") }
        }
    }

    val conversations by remember(currentUserId) {
        repository.observeConversations()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val incomingRequests by remember(currentUserId) {
        repository.observeIncomingFriendRequests()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val blockedUsers by remember(currentUserId) {
        repository.observeBlockedUsers()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val incomingCalls by remember(currentUserId) {
        repository.observeIncomingCalls()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val callHistory by remember(currentUserId) {
        repository.observeCallHistory()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val studyStatuses by remember(currentUserId) {
        repository.observeFriendsStudyStatuses()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val statusNotes by remember(currentUserId) {
        repository.observeStatusNotes()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val mySubjects by remember(currentUserId) {
        repository.observeMySubjects()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val myTodayLogs by remember(currentUserId) {
        repository.observeStudyLogsForUser(currentUserId)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    // Filter out direct chats with blocked users
    val blockedSet = remember(blockedUsers) { blockedUsers.map { it.blockedUserId }.toSet() }
    val visibleConversations = remember(conversations, blockedSet, currentUserId) {
        conversations.filter { conv ->
            if (conv.type == "direct") {
                val otherUid = conv.participants.firstOrNull { it != currentUserId }
                otherUid == null || !blockedSet.contains(otherUid)
            } else {
                true
            }
        }
    }

    val friendUids = remember(visibleConversations, currentUserId, blockedSet) {
        visibleConversations
            .filter { it.type == "direct" }
            .flatMap { it.participants }
            .filter { it != currentUserId && !blockedSet.contains(it) }
            .distinct()
    }

    val allPeerUids = remember(friendUids, callHistory, currentUserId) {
        (friendUids + callHistory.flatMap { listOf(it.callerId, it.calleeId) })
            .filter { it.isNotBlank() && it != currentUserId }
            .distinct()
    }

    val peerProfiles by remember(allPeerUids) {
        repository.observeUsersProfiles(allPeerUids)
    }.collectAsStateWithLifecycle(initialValue = emptyMap())

    LaunchedEffect(friendUids, profileState) {
        if (profileState is ProfileState.Ready) {
            repository.syncStudySharedWith(friendUids)
            repository.syncNotesSharedWith(friendUids)
        }
    }

    // Fallback message alerts & delivered receipts when background sync service is turned off
    var convInitialized by remember(currentUserId) { mutableStateOf(false) }
    var lastMessageTimes by remember(currentUserId) { mutableStateOf<Map<String, Long>>(emptyMap()) }
    val deliveredInSession = remember(currentUserId) { HashSet<String>() }

    LaunchedEffect(conversations, activeConversationId, settingsState.notifyMessages) {
        val currentMap = conversations.associate { conv ->
            conv.id to (conv.lastMessageTimestamp?.toDate()?.time ?: 0L)
        }
        if (!AppRuntimeState.syncServiceRunning) {
            conversations.forEach { conv ->
                val ts = currentMap[conv.id] ?: 0L
                val sender = conv.lastMessageSenderId
                if (conv.id != activeConversationId && sender.isNotBlank() && sender != currentUserId) {
                    if (deliveredInSession.add("${conv.id}_$ts")) {
                        launch { repository.markConversationMessagesDelivered(conv.id) }
                    }
                }
            }
        }
        if (!convInitialized) {
            if (conversations.isNotEmpty()) {
                lastMessageTimes = currentMap
            }
            convInitialized = true
            return@LaunchedEffect
        }
        if (!AppRuntimeState.syncServiceRunning && settingsState.notifyMessages) {
            conversations.forEach { conv ->
                val prevTs = lastMessageTimes[conv.id] ?: 0L
                val newTs = currentMap[conv.id] ?: 0L
                if (newTs > prevTs &&
                    conv.lastMessageSenderId.isNotBlank() &&
                    conv.lastMessageSenderId != currentUserId &&
                    conv.id != activeConversationId
                ) {
                    val senderName = if (conv.type == "group") {
                        conv.title.ifBlank { "Group Chat" }
                    } else {
                        conv.participantNames[conv.lastMessageSenderId] ?: conv.title.ifBlank { "New Message" }
                    }
                    NotificationHelper.showMessageNotification(
                        context = context,
                        conversationId = conv.id,
                        title = senderName,
                        body = conv.lastMessage
                    )
                }
            }
        }
        lastMessageTimes = currentMap
    }

    // Fallback friend-request alerts when background sync service is turned off
    var knownRequestIds by remember(currentUserId) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(incomingRequests, settingsState.notifyFriendRequests) {
        val currentIds = incomingRequests.map { it.id }.toSet()
        val prev = knownRequestIds
        if (prev == null) {
            knownRequestIds = currentIds
            return@LaunchedEffect
        }
        if (!AppRuntimeState.syncServiceRunning && settingsState.notifyFriendRequests) {
            incomingRequests.filter { !prev.contains(it.id) }.forEach { req ->
                NotificationHelper.showFriendRequestNotification(
                    context = context,
                    requestId = req.id,
                    fromDisplayName = req.fromDisplayName,
                    fromUsername = req.fromUsername
                )
            }
        }
        knownRequestIds = currentIds
    }

    // Show CallScreen immediately for incoming calls & automatically mark concurrent calls as "busy"
    var notifiedCallIds by remember(currentUserId) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(incomingCalls, activeCallId, settingsState.notifyCalls) {
        val activeIncoming = incomingCalls.filter { it.status == "ringing" || it.status == "waiting" }
        val currentActive = activeCallId
        if (currentActive != null) {
            activeIncoming.filter { it.id != currentActive }.forEach { otherCall ->
                AppRuntimeState.processScope.launch {
                    repository.updateCallStatus(otherCall.id, "busy")
                }
            }
        } else {
            val ringing = activeIncoming.firstOrNull()
            if (ringing != null) {
                if (ringing.status == "ringing") {
                    AppRuntimeState.processScope.launch {
                        repository.updateCallStatus(ringing.id, "waiting")
                    }
                }
                activeCallId = ringing.id
                if (!AppRuntimeState.syncServiceRunning && settingsState.notifyCalls && !notifiedCallIds.contains(ringing.id)) {
                    notifiedCallIds = notifiedCallIds + ringing.id
                    NotificationHelper.showIncomingCallNotification(
                        context = context,
                        callId = ringing.id,
                        callerName = ringing.callerName.ifBlank { "PulseChat User" },
                        callType = ringing.callType
                    )
                }
            }
        }
    }

    fun openConversationGuarded(convId: String) {
        if (chatPrefs.lockedConversationIds.contains(convId) && !ChatLockSessionManager.isUnlocked(currentUserId)) {
            pendingUnlockConversationId = convId
        } else {
            activeConversationId = convId
        }
    }

    fun handleToggleArchive(convId: String, currentlyArchived: Boolean) {
        scope.launch {
            val res = repository.setConversationArchived(convId, !currentlyArchived)
            if (res.isSuccess) {
                Toast.makeText(
                    context,
                    if (currentlyArchived) "Chat unarchived" else "Chat archived",
                    Toast.LENGTH_SHORT
                ).show()
                if (!currentlyArchived && activeConversationId == convId) {
                    activeConversationId = null
                }
            }
        }
    }

    fun handleToggleLock(convId: String, currentlyLocked: Boolean) {
        val needsPinSetup = !currentlyLocked && chatPrefs.lockPinHash.isBlank()
        val needsUnlockAuth = !ChatLockSessionManager.isUnlocked(currentUserId) && chatPrefs.lockPinHash.isNotBlank()
        if (needsPinSetup || needsUnlockAuth) {
            pendingLockToggleAction = convId to currentlyLocked
        } else {
            scope.launch {
                val res = repository.setConversationLocked(convId, !currentlyLocked)
                if (res.isSuccess) {
                    Toast.makeText(
                        context,
                        if (currentlyLocked) "Chat unlocked" else "Chat locked",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun startCallSession(
        calleeId: String,
        calleeName: String,
        calleeAvatar: String,
        callType: String,
        convId: String = ""
    ) {
        scope.launch {
            val res = repository.startCall(
                calleeId = calleeId,
                calleeName = calleeName,
                calleeAvatar = calleeAvatar,
                conversationId = convId,
                callType = callType
            )
            if (res.isSuccess) {
                activeCallId = res.getOrThrow()
            } else {
                Toast.makeText(
                    context,
                    res.exceptionOrNull()?.message ?: "Could not start call.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val activeConversation = remember(conversations, activeConversationId) {
        conversations.find { it.id == activeConversationId }
    }

    val activeMessages by remember(activeConversationId) {
        if (activeConversationId != null) {
            repository.observeMessages(activeConversationId!!)
        } else {
            flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        when (val state = profileState) {
            ProfileState.Loading -> {
                var showSlowRecovery by remember(profileRetryKey) { mutableStateOf(false) }
                LaunchedEffect(profileRetryKey) {
                    delay(6000L)
                    showSlowRecovery = true
                }
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = if (showSlowRecovery) "Taking longer than expected to load your profile..." else "Connecting to PulseChat...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (showSlowRecovery) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(
                                    onClick = { profileRetryKey++ },
                                    modifier = Modifier.testTag("profile_loading_retry_button")
                                ) {
                                    Text("Retry")
                                }
                                Button(
                                    onClick = onSignOut,
                                    modifier = Modifier.testTag("profile_loading_sign_out_button")
                                ) {
                                    Text("Sign Out")
                                }
                            }
                        }
                    }
                }
            }
            is ProfileState.Error -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = "Could Not Load Profile",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { profileRetryKey++ },
                                modifier = Modifier.testTag("profile_error_retry_button")
                            ) {
                                Text("Retry")
                            }
                            OutlinedButton(
                                onClick = onSignOut,
                                modifier = Modifier.testTag("profile_error_sign_out_button")
                            ) {
                                Text("Sign Out")
                            }
                        }
                    }
                }
            }
            ProfileState.Missing -> {
                CompleteProfileScreen(
                    repository = repository,
                    initialDisplayName = Firebase.auth.currentUser?.displayName ?: "",
                    onProfileSaved = { profileRetryKey++ },
                    onSignOut = onSignOut
                )
            }
            is ProfileState.Ready -> {
                val userProfile = state.profile
                when {
                    activeCallId != null -> {
                        CallScreen(
                            callId = activeCallId!!,
                            currentUserId = currentUserId,
                            peerProfiles = peerProfiles,
                            repository = repository,
                            onCallFinished = {
                                NotificationHelper.cancelNotification(context, activeCallId ?: "")
                                activeCallId = null
                            }
                        )
                    }
                    activeConversationId != null -> {
                        val convId = activeConversationId!!
                        ChatScreen(
                            conversationId = convId,
                            currentUserId = currentUserId,
                            conversation = activeConversation,
                            allConversations = visibleConversations,
                            messages = activeMessages,
                            repository = repository,
                            isDarkTheme = isDarkTheme,
                            isArchived = chatPrefs.archivedConversationIds.contains(convId),
                            isLocked = chatPrefs.lockedConversationIds.contains(convId),
                            chatWallpaper = settingsState.chatWallpaper,
                            customWallpaperPath = settingsState.customWallpaperPath,
                            onSelectWallpaper = { wallpaper ->
                                preferences.setChatWallpaper(wallpaper)
                            },
                            onSelectCustomWallpaperUri = { uri ->
                                scope.launch {
                                    val res = preferences.setCustomWallpaperImage(uri)
                                    if (res.isFailure) {
                                        Toast.makeText(context, "Could not apply wallpaper image.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onResetWallpaper = {
                                preferences.resetChatWallpaper()
                            },
                            onToggleArchive = {
                                handleToggleArchive(convId, chatPrefs.archivedConversationIds.contains(convId))
                            },
                            onToggleLock = {
                                handleToggleLock(convId, chatPrefs.lockedConversationIds.contains(convId))
                            },
                            onStartCall = { calleeId, calleeName, calleeAvatar ->
                                startCallSession(calleeId, calleeName, calleeAvatar, "audio", convId)
                            },
                            onStartVideoCall = { calleeId, calleeName, calleeAvatar ->
                                startCallSession(calleeId, calleeName, calleeAvatar, "video", convId)
                            },
                            onBack = {
                                activeConversationId = null
                            }
                        )
                    }
                    showAdminReleaseScreen -> {
                        AdminReleaseControlScreen(
                            isAdmin = isReleaseAdmin,
                            latestRelease = latestRelease,
                            adminConfig = adminConfig,
                            registeredInstallationsCount = registeredInstallationsCount,
                            releaseHistory = releaseHistory,
                            isDispatchingWorkflow = isDispatchingWorkflow,
                            adminFeedback = adminFeedback,
                            onSaveGitHubRepo = { owner, repo ->
                                updateViewModel.saveGitHubRepoSettings(owner, repo)
                            },
                            onTriggerServerWorkflow = { versionName, releaseNotes, mandatory ->
                                updateViewModel.triggerReleaseViaServer(versionName, releaseNotes, mandatory)
                            },
                            onRollbackRelease = { targetRelease ->
                                updateViewModel.rollbackToRelease(targetRelease)
                            },
                            onClearFeedback = {
                                updateViewModel.clearAdminFeedback()
                            },
                            onBack = {
                                showAdminReleaseScreen = false
                            }
                        )
                    }
                    showSettingsScreen -> {
                        SettingsScreen(
                            currentProfile = userProfile,
                            settingsState = settingsState,
                            preferences = preferences,
                            blockedUsers = blockedUsers,
                            repository = repository,
                            onEditProfile = { showProfileEditor = true },
                            isReleaseAdmin = isReleaseAdmin,
                            hasUpdateAvailable = isUpdateAvailable,
                            onCheckForUpdates = {
                                updateViewModel.checkForUpdatesManually { statusMsg ->
                                    Toast.makeText(context, statusMsg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onOpenAdminReleaseControl = { showAdminReleaseScreen = true },
                            onSignOut = onSignOut,
                            onBack = { showSettingsScreen = false }
                        )
                    }
                    else -> {
                        ConversationListScreen(
                            currentUserId = currentUserId,
                            currentProfile = userProfile,
                            conversations = visibleConversations,
                            peerProfiles = peerProfiles,
                            chatPrefs = chatPrefs,
                            callHistory = callHistory,
                            incomingRequests = incomingRequests,
                            activeHomeTab = activeHomeTab,
                            onSelectHomeTab = { activeHomeTab = it },
                            friendUids = friendUids,
                            studyStatuses = studyStatuses,
                            statusNotes = statusNotes,
                            mySubjects = mySubjects,
                            myTodayLogs = myTodayLogs,
                            repository = repository,
                            preferences = preferences,
                            onOpenConversation = { convId ->
                                openConversationGuarded(convId)
                            },
                            onToggleArchive = { convId, archived ->
                                handleToggleArchive(convId, archived)
                            },
                            onToggleLock = { convId, locked ->
                                handleToggleLock(convId, locked)
                            },
                            onStartAudioCall = { calleeId, calleeName, calleeAvatar ->
                                startCallSession(calleeId, calleeName, calleeAvatar, "audio")
                            },
                            onStartVideoCall = { calleeId, calleeName, calleeAvatar ->
                                startCallSession(calleeId, calleeName, calleeAvatar, "video")
                            },
                            onEditProfile = {
                                showProfileEditor = true
                            },
                            onOpenSettings = {
                                showSettingsScreen = true
                            }
                        )
                    }
                }

                if (showProfileEditor) {
                    ProfileSetupDialog(
                        repository = repository,
                        currentProfile = userProfile,
                        initialDisplayName = Firebase.auth.currentUser?.displayName ?: "User",
                        canDismiss = true,
                        onDismiss = { showProfileEditor = false },
                        onProfileSaved = { showProfileEditor = false }
                    )
                }

                if (pendingUnlockConversationId != null) {
                    val targetId = pendingUnlockConversationId!!
                    ChatLockDialog(
                        existingPinHash = chatPrefs.lockPinHash,
                        title = "Unlock Chat",
                        subtitle = "Use biometric or enter your 4-digit PIN",
                        repository = repository,
                        onUnlocked = {
                            ChatLockSessionManager.markUnlocked(currentUserId)
                            pendingUnlockConversationId = null
                            activeConversationId = targetId
                        },
                        onDismiss = { pendingUnlockConversationId = null }
                    )
                }

                if (pendingLockToggleAction != null) {
                    val (targetId, currentlyLocked) = pendingLockToggleAction!!
                    ChatLockDialog(
                        existingPinHash = chatPrefs.lockPinHash,
                        title = if (currentlyLocked) "Unlock Chat" else "Lock Chat",
                        subtitle = "Confirm identity to update chat lock",
                        repository = repository,
                        onUnlocked = {
                            ChatLockSessionManager.markUnlocked(currentUserId)
                            pendingLockToggleAction = null
                            scope.launch {
                                val res = repository.setConversationLocked(targetId, !currentlyLocked)
                                if (res.isSuccess) {
                                    Toast.makeText(
                                        context,
                                        if (currentlyLocked) "Chat unlocked" else "Chat locked",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        onDismiss = { pendingLockToggleAction = null }
                    )
                }

                if (shouldShowUpdateDialog && latestRelease != null) {
                    UpdateAvailableDialog(
                        release = latestRelease!!,
                        isMandatory = isMandatoryUpdate,
                        downloadState = otaDownloadState,
                        onUpdateNow = { updateViewModel.startUpdateDownloadAndInstall() },
                        onLater = { updateViewModel.dismissOptionalDialog() },
                        onRetry = { updateViewModel.startUpdateDownloadAndInstall() },
                        onRecheckInstallPermission = { updateViewModel.recheckInstallPermissionAndLaunch() },
                        onLaunchInstaller = { updateViewModel.recheckInstallPermissionAndLaunch() }
                    )
                }
            }
        }
    }
}
