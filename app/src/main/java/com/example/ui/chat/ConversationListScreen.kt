package com.example.ui.chat

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.example.data.model.CallSession
import com.example.data.model.ChatPrefs
import com.example.data.model.Conversation
import com.example.data.model.FriendRequest
import com.example.data.model.StatusNote
import com.example.data.model.StudyLog
import com.example.data.model.StudyStatus
import com.example.data.model.StudySubject
import com.example.data.model.UserProfile
import com.example.data.prefs.AppPreferences
import com.example.data.repository.ChatRepository
import com.example.ui.call.CallLogsTabContent
import com.example.ui.components.BreathingPulseDot
import com.example.ui.components.rememberAmbientHaptic
import com.example.ui.library.LibraryTabContent
import com.example.ui.notes.EditStatusNoteSheet
import com.example.ui.notes.FriendNotePlayerSheet
import com.example.ui.notes.StatusNotesTray
import com.example.ui.settings.sharePulseChatApp
import com.example.ui.theme.CircadianAmbientLayer
import com.example.ui.theme.LocalAmbientUiSettings
import com.example.ui.theme.StatusOnline
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(
    currentUserId: String,
    currentProfile: UserProfile?,
    conversations: List<Conversation>,
    peerProfiles: Map<String, UserProfile> = emptyMap(),
    chatPrefs: ChatPrefs = ChatPrefs(),
    callHistory: List<CallSession> = emptyList(),
    incomingRequests: List<FriendRequest>,
    activeHomeTab: Int,
    onSelectHomeTab: (Int) -> Unit,
    friendUids: List<String>,
    studyStatuses: List<StudyStatus>,
    statusNotes: List<StatusNote> = emptyList(),
    mySubjects: List<StudySubject>,
    myTodayLogs: List<StudyLog>,
    repository: ChatRepository,
    preferences: AppPreferences? = null,
    onOpenConversation: (String) -> Unit,
    onToggleArchive: (conversationId: String, currentlyArchived: Boolean) -> Unit = { _, _ -> },
    onToggleLock: (conversationId: String, currentlyLocked: Boolean) -> Unit = { _, _ -> },
    onStartAudioCall: (calleeId: String, calleeName: String, calleeAvatar: String) -> Unit = { _, _, _ -> },
    onStartVideoCall: (calleeId: String, calleeName: String, calleeAvatar: String) -> Unit = { _, _, _ -> },
    onEditProfile: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val performHaptic = rememberAmbientHaptic()
    val ambientUi = LocalAmbientUiSettings.current
    var searchQuery by remember { mutableStateOf("") }
    var showUserSearchDialog by remember { mutableStateOf(false) }
    var searchDialogInitialTab by remember { mutableIntStateOf(0) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var processingRequestIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var invitesExpanded by remember { mutableStateOf(true) }
    var showArchivedChats by remember { mutableStateOf(false) }
    var showLockedChats by remember { mutableStateOf(false) }
    var pendingUnlockFolderOpen by remember { mutableStateOf(false) }
    var selectedConversationForActions by remember { mutableStateOf<Conversation?>(null) }
    var showEditNoteSheet by remember { mutableStateOf(false) }
    var editingExistingNote by remember { mutableStateOf<StatusNote?>(null) }
    var selectedFriendNote by remember { mutableStateOf<StatusNote?>(null) }
    val scope = rememberCoroutineScope()

    val isLockedSessionOpen = ChatLockSessionManager.isUnlocked(currentUserId)

    val studyingFriendsCount = remember(studyStatuses, currentUserId) {
        studyStatuses.count { it.userId != currentUserId && it.studying }
    }

    val filteredConversations = remember(conversations, searchQuery, currentUserId, peerProfiles) {
        if (searchQuery.isBlank()) conversations
        else {
            val q = searchQuery.trim().lowercase()
            conversations.filter { conv ->
                val title = if (conv.type == "group") conv.title
                else {
                    val otherUid = conv.participants.firstOrNull { it != currentUserId }
                    peerProfiles[otherUid]?.displayName?.ifBlank { null }
                        ?: conv.participantNames[otherUid]
                        ?: conv.title
                }
                title.lowercase().contains(q) || conv.lastMessage.lowercase().contains(q)
            }
        }
        }
    }

    val lockedSet = remember(chatPrefs.lockedConversationIds) { chatPrefs.lockedConversationIds.toSet() }
    val archivedSet = remember(chatPrefs.archivedConversationIds) { chatPrefs.archivedConversationIds.toSet() }

    val activeConvs = remember(filteredConversations, lockedSet, archivedSet) {
        filteredConversations.filter { !lockedSet.contains(it.id) && !archivedSet.contains(it.id) }
    }
    val archivedConvs = remember(filteredConversations, lockedSet, archivedSet) {
        filteredConversations.filter { !lockedSet.contains(it.id) && archivedSet.contains(it.id) }
    }
    val lockedConvs = remember(filteredConversations, lockedSet) {
        filteredConversations.filter { lockedSet.contains(it.id) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        CircadianAmbientLayer(
            mood = ambientUi.circadianMood,
            intensity = 1.05f,
            modifier = Modifier.matchParentSize()
        )
        Scaffold(
            containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(
                            name = currentProfile?.displayName ?: "User",
                            avatarKey = currentProfile?.avatarUrl ?: "",
                            size = 38,
                            modifier = Modifier.clickable { onEditProfile() }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = when (activeHomeTab) {
                                    1 -> "Focus Studio"
                                    2 -> "Calls"
                                    else -> "PulseChat"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "@${currentProfile?.username ?: "me"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            searchDialogInitialTab = 0
                            showUserSearchDialog = true
                        },
                        modifier = Modifier.testTag("action_search_friends")
                    ) {
                        if (incomingRequests.isNotEmpty()) {
                            BadgedBox(
                                badge = { Badge { Text("${incomingRequests.size}") } }
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = "Find Friends")
                            }
                        } else {
                            Icon(Icons.Default.PersonAdd, contentDescription = "Find Friends")
                        }
                    }
                    IconButton(
                        onClick = { showCreateGroupDialog = true },
                        modifier = Modifier.testTag("action_create_group")
                    ) {
                        Icon(Icons.Default.GroupAdd, contentDescription = "Create Group")
                    }
                    IconButton(
                        onClick = { sharePulseChatApp(context, currentProfile?.username) },
                        modifier = Modifier.testTag("action_share_app")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share PulseChat")
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("action_open_settings")
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        floatingActionButton = {
            if (activeHomeTab == 0) {
                FloatingActionButton(
                    onClick = {
                        searchDialogInitialTab = 0
                        showUserSearchDialog = true
                    },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("fab_discover")
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "New Chat")
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.86f),
                tonalElevation = 2.dp
            ) {
                val navItemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                )
                NavigationBarItem(
                    selected = activeHomeTab == 0,
                    onClick = {
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onSelectHomeTab(0)
                    },
                    colors = navItemColors,
                    icon = {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chats")
                    },
                    label = { Text("Chats") },
                    modifier = Modifier.testTag("nav_tab_chats")
                )
                NavigationBarItem(
                    selected = activeHomeTab == 1,
                    onClick = {
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onSelectHomeTab(1)
                    },
                    colors = navItemColors,
                    icon = {
                        if (studyingFriendsCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge { Text("$studyingFriendsCount") }
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Focus")
                            }
                        } else {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Focus")
                        }
                    },
                    label = { Text("Focus") },
                    modifier = Modifier.testTag("nav_tab_library")
                )
                NavigationBarItem(
                    selected = activeHomeTab == 2,
                    onClick = {
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onSelectHomeTab(2)
                    },
                    colors = navItemColors,
                    icon = {
                        Icon(Icons.Default.Call, contentDescription = "Calls")
                    },
                    label = { Text("Calls") },
                    modifier = Modifier.testTag("nav_tab_calls")
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (activeHomeTab == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search messages or people...") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("conversation_search_bar")
                )
            }

            when (activeHomeTab) {
                0 -> {
                    StatusNotesTray(
                        currentUserId = currentUserId,
                        currentProfile = currentProfile,
                        statusNotes = statusNotes,
                        peerProfiles = peerProfiles,
                        onClickMyNote = { existing ->
                            editingExistingNote = existing
                            showEditNoteSheet = true
                        },
                        onClickFriendNote = { note ->
                            selectedFriendNote = note
                        }
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("conversation_list_lazy"),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp)
                    ) {
                        // Inline Pending Friend Invites card (replaces dedicated Requests tab!)
                        if (incomingRequests.isNotEmpty()) {
                            item(key = "inline_friend_invites") {
                                InlineFriendRequestsBanner(
                                    requests = incomingRequests,
                                    expanded = invitesExpanded,
                                    processingIds = processingRequestIds,
                                    onToggleExpand = { invitesExpanded = !invitesExpanded },
                                    onAccept = { req ->
                                        processingRequestIds = processingRequestIds + req.id
                                        scope.launch {
                                            val res = repository.respondToFriendRequest(req.id, accept = true)
                                            processingRequestIds = processingRequestIds - req.id
                                            if (res.isSuccess) {
                                                Toast.makeText(
                                                    context,
                                                    "Connected with @${req.fromUsername}!",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    res.exceptionOrNull()?.message ?: "Could not accept request.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    },
                                    onReject = { req ->
                                        processingRequestIds = processingRequestIds + req.id
                                        scope.launch {
                                            val res = repository.respondToFriendRequest(req.id, accept = false)
                                            processingRequestIds = processingRequestIds - req.id
                                            if (res.isSuccess) {
                                                Toast.makeText(context, "Invite declined.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        if (filteredConversations.isEmpty()) {
                            item(key = "empty_chats_state") {
                                EmptyChatState(
                                    hasSearch = searchQuery.isNotBlank(),
                                    onDiscoverClick = { showUserSearchDialog = true }
                                )
                            }
                        } else {
                            // Locked Chats Quick Access Folder
                            if (lockedConvs.isNotEmpty()) {
                                item(key = "locked_folder_header") {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                if (showLockedChats) {
                                                    showLockedChats = false
                                                } else if (isLockedSessionOpen) {
                                                    showLockedChats = true
                                                } else {
                                                    pendingUnlockFolderOpen = true
                                                }
                                            }
                                            .testTag("locked_chats_banner"),
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (showLockedChats && isLockedSessionOpen) Icons.Default.LockOpen else Icons.Default.Lock,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Locked Chats",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = if (showLockedChats && isLockedSessionOpen) {
                                                        "Unlocked • Tap to hide"
                                                    } else {
                                                        "Tap to unlock private threads"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (isLockedSessionOpen && showLockedChats) {
                                                TextButton(
                                                    onClick = {
                                                        ChatLockSessionManager.relock(currentUserId)
                                                        showLockedChats = false
                                                    }
                                                ) {
                                                    Text("Relock")
                                                }
                                            } else {
                                                Badge { Text("${lockedConvs.size}") }
                                            }
                                        }
                                    }
                                }

                                if (showLockedChats && isLockedSessionOpen) {
                                    items(lockedConvs, key = { "locked_${it.id}" }) { conversation ->
                                        ConversationListItem(
                                            conversation = conversation,
                                            currentUserId = currentUserId,
                                            peerProfiles = peerProfiles,
                                            isLocked = true,
                                            isArchived = archivedSet.contains(conversation.id),
                                            onClick = { onOpenConversation(conversation.id) },
                                            onLongClick = { selectedConversationForActions = conversation }
                                        )
                                    }
                                    item(key = "locked_divider") {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            // Normal Active Chats
                            items(activeConvs, key = { it.id }) { conversation ->
                                ConversationListItem(
                                    conversation = conversation,
                                    currentUserId = currentUserId,
                                    peerProfiles = peerProfiles,
                                    isLocked = false,
                                    isArchived = false,
                                    onClick = { onOpenConversation(conversation.id) },
                                    onLongClick = { selectedConversationForActions = conversation }
                                )
                            }

                            // Archived Chats Drawer
                            if (archivedConvs.isNotEmpty()) {
                                item(key = "archived_drawer_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showArchivedChats = !showArchivedChats }
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                            .testTag("archived_chats_toggle"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Archive,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = "Archived Chats (${archivedConvs.size})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = if (showArchivedChats) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null
                                        )
                                    }
                                }

                                if (showArchivedChats) {
                                    items(archivedConvs, key = { "arch_${it.id}" }) { conversation ->
                                        ConversationListItem(
                                            conversation = conversation,
                                            currentUserId = currentUserId,
                                            peerProfiles = peerProfiles,
                                            isLocked = false,
                                            isArchived = true,
                                            onClick = { onOpenConversation(conversation.id) },
                                            onLongClick = { selectedConversationForActions = conversation }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    LibraryTabContent(
                        currentUserId = currentUserId,
                        friendUids = friendUids,
                        studyStatuses = studyStatuses,
                        peerProfiles = peerProfiles,
                        mySubjects = mySubjects,
                        myTodayLogs = myTodayLogs,
                        repository = repository,
                        preferences = preferences,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    CallLogsTabContent(
                        calls = callHistory,
                        currentUserId = currentUserId,
                        peerProfiles = peerProfiles,
                        onStartAudioCall = onStartAudioCall,
                        onStartVideoCall = onStartVideoCall,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        }
    }

    if (pendingUnlockFolderOpen) {
        ChatLockDialog(
            existingPinHash = chatPrefs.lockPinHash,
            title = "Unlock Locked Chats",
            subtitle = "Use biometric or enter your 4-digit PIN",
            repository = repository,
            onUnlocked = {
                ChatLockSessionManager.markUnlocked(currentUserId)
                pendingUnlockFolderOpen = false
                showLockedChats = true
            },
            onDismiss = { pendingUnlockFolderOpen = false }
        )
    }

    if (selectedConversationForActions != null) {
        val conv = selectedConversationForActions!!
        val isConvArchived = archivedSet.contains(conv.id)
        val isConvLocked = lockedSet.contains(conv.id)
        val convLabel = if (conv.type == "group") {
            conv.title.ifBlank { "Group Chat" }
        } else {
            val otherUid = conv.participants.firstOrNull { it != currentUserId }
            peerProfiles[otherUid]?.displayName?.ifBlank { null }
                ?: conv.participantNames[otherUid]
                ?: conv.title.ifBlank { "Chat" }
        }

        ModalBottomSheet(
            onDismissRequest = { selectedConversationForActions = null },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(
                    text = convLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedConversationForActions = null
                            onToggleArchive(conv.id, isConvArchived)
                        }
                        .padding(vertical = 12.dp)
                        .testTag("sheet_toggle_archive"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isConvArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(if (isConvArchived) "Unarchive chat" else "Archive chat", style = MaterialTheme.typography.bodyLarge)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedConversationForActions = null
                            onToggleLock(conv.id, isConvLocked)
                        }
                        .padding(vertical = 12.dp)
                        .testTag("sheet_toggle_lock"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isConvLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(if (isConvLocked) "Unlock chat" else "Lock chat", style = MaterialTheme.typography.bodyLarge)
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showUserSearchDialog) {
        SearchUserDialog(
            repository = repository,
            currentUserId = currentUserId,
            initialTab = searchDialogInitialTab,
            onDismiss = { showUserSearchDialog = false },
            onStartChat = { friend ->
                scope.launch {
                    val result = repository.startDirectConversation(friend)
                    if (result.isSuccess) {
                        onOpenConversation(result.getOrThrow())
                    }
                }
            }
        )
    }

    if (showCreateGroupDialog) {
        val friendProfiles = remember(conversations, currentUserId, peerProfiles) {
            val list = mutableListOf<UserProfile>()
            conversations.filter { it.type == "direct" }.forEach { conv ->
                val otherUid = conv.participants.firstOrNull { it != currentUserId }
                if (otherUid != null) {
                    val live = peerProfiles[otherUid]
                    val name = live?.displayName?.ifBlank { null } ?: conv.participantNames[otherUid] ?: "User"
                    val avatar = live?.avatarUrl?.ifBlank { null } ?: conv.participantAvatars[otherUid] ?: ""
                    list.add(UserProfile(userId = otherUid, displayName = name, avatarUrl = avatar))
                }
            }
            list.distinctBy { it.userId }
        }

        CreateGroupDialog(
            repository = repository,
            availableFriends = friendProfiles,
            onDismiss = { showCreateGroupDialog = false },
            onGroupCreated = { newConvId ->
                onOpenConversation(newConvId)
            }
        )
    }

    if (showEditNoteSheet) {
        EditStatusNoteSheet(
            currentProfile = currentProfile,
            initialNote = editingExistingNote,
            onDismiss = { showEditNoteSheet = false },
            onSave = { noteText, track ->
                repository.saveStatusNote(
                    noteText = noteText,
                    track = track,
                    friendUids = friendUids
                )
            },
            onClear = {
                repository.clearStatusNote()
            }
        )
    }

    if (selectedFriendNote != null) {
        val friendNote = selectedFriendNote!!
        FriendNotePlayerSheet(
            note = friendNote,
            liveProfile = peerProfiles[friendNote.userId],
            onDismiss = { selectedFriendNote = null },
            onReplyInChat = { targetUid ->
                selectedFriendNote = null
                val existingConv = conversations.firstOrNull {
                    it.type == "direct" && it.participants.contains(targetUid)
                }
                if (existingConv != null) {
                    onOpenConversation(existingConv.id)
                } else {
                    val targetProfile = peerProfiles[targetUid] ?: UserProfile(
                        userId = targetUid,
                        displayName = friendNote.displayName,
                        username = friendNote.username,
                        avatarUrl = friendNote.avatarUrl
                    )
                    scope.launch {
                        val result = repository.startDirectConversation(targetProfile)
                        if (result.isSuccess) {
                            onOpenConversation(result.getOrThrow())
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun InlineFriendRequestsBanner(
    requests: List<FriendRequest>,
    expanded: Boolean,
    processingIds: Set<String>,
    onToggleExpand: () -> Unit,
    onAccept: (FriendRequest) -> Unit,
    onReject: (FriendRequest) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("inline_friend_invites_banner")
    ) {
        if (requests.size == 1) {
            val req = requests.first()
            val isBusy = processingIds.contains(req.id)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UserAvatar(name = req.fromDisplayName, avatarKey = req.fromAvatarUrl, size = 34)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${req.fromDisplayName} wants to connect",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "@${req.fromUsername}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = 10.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    IconButton(
                        onClick = { onAccept(req) },
                        modifier = Modifier.testTag("accept_request_${req.id}")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Accept", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        onClick = { onReject(req) },
                        modifier = Modifier.testTag("reject_request_${req.id}")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Decline", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        } else {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpand),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonAdd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${requests.size} Friend Invites",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse invites" else "Expand invites"
                    )
                }

                if (expanded) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        requests.forEach { req ->
                            val isBusy = processingIds.contains(req.id)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    UserAvatar(name = req.fromDisplayName, avatarKey = req.fromAvatarUrl, size = 34)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(req.fromDisplayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text("@${req.fromUsername}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier
                                                .padding(horizontal = 10.dp)
                                                .size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        IconButton(
                                            onClick = { onAccept(req) },
                                            modifier = Modifier.testTag("accept_request_${req.id}")
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = "Accept", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton(
                                            onClick = { onReject(req) },
                                            modifier = Modifier.testTag("reject_request_${req.id}")
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Decline", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationListItem(
    conversation: Conversation,
    currentUserId: String,
    peerProfiles: Map<String, UserProfile> = emptyMap(),
    isLocked: Boolean = false,
    isArchived: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val isGroup = conversation.type == "group"
    val otherUid = conversation.participants.firstOrNull { it != currentUserId }
    val livePeer = otherUid?.let { peerProfiles[it] }
    val displayTitle = if (isGroup) {
        conversation.title.ifBlank { "Group Chat" }
    } else {
        livePeer?.displayName?.ifBlank { null }
            ?: conversation.participantNames[otherUid]
            ?: conversation.title.ifBlank { "Direct Chat" }
    }
    val avatarKey = if (isGroup) {
        ""
    } else {
        livePeer?.avatarUrl?.ifBlank { null }
            ?: conversation.participantAvatars[otherUid]
            ?: ""
    }

    val isOtherTyping = conversation.typingUsers.any { it != currentUserId }
    // Blue dot & bold state strictly clear once currentUserId is recorded in lastMessageReadBy
    val hasUnreadIncoming = conversation.lastMessageSenderId.isNotBlank() &&
        conversation.lastMessageSenderId != currentUserId &&
        conversation.lastMessage.isNotBlank() &&
        !conversation.lastMessageReadBy.contains(currentUserId)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (hasUnreadIncoming) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            Color.Transparent
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("conversation_item_${conversation.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isPeerOnline = !isGroup && livePeer?.status == "online"
            Box(contentAlignment = Alignment.BottomEnd) {
                if (isGroup) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Group, contentDescription = null, tint = Color.White)
                    }
                } else {
                    UserAvatar(name = displayTitle, avatarKey = avatarKey, size = 50)
                    if (isPeerOnline) {
                        BreathingPulseDot(
                            color = StatusOnline,
                            isPulsing = true,
                            dotSize = 9.dp,
                            borderColor = MaterialTheme.colorScheme.background,
                            testTag = "peer_online_dot_${conversation.id}"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (hasUnreadIncoming) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isLocked) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Locked",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                        } else if (isArchived) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Archive,
                                contentDescription = "Archived",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = formatTimestamp(conversation.lastMessageTimestamp ?: conversation.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasUnreadIncoming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (hasUnreadIncoming) FontWeight.Bold else FontWeight.Normal
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isOtherTyping) {
                        Text(
                            text = "typing...",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Text(
                            text = conversation.lastMessage.ifBlank { "No messages yet" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (hasUnreadIncoming) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (hasUnreadIncoming) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasUnreadIncoming) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .testTag("unread_dot_${conversation.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyChatState(
    hasSearch: Boolean,
    onDiscoverClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (hasSearch) Icons.Default.Search else Icons.Default.PersonAdd,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = if (hasSearch) "No matching chats" else "Start a conversation",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (hasSearch) {
                "Try another name or keyword"
            } else {
                "Connect by exact @username or phone contacts to chat, study, and share vibes."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!hasSearch) {
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onDiscoverClick,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Find Friends")
            }
        }
    }
}

fun formatTimestamp(timestamp: Timestamp?): String {
    if (timestamp == null) return ""
    val date = timestamp.toDate()
    val now = Date()
    val diff = now.time - date.time

    return if (diff < 24 * 60 * 60 * 1000L) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
    } else if (diff < 7 * 24 * 60 * 60 * 1000L) {
        SimpleDateFormat("EEE", Locale.getDefault()).format(date)
    } else {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
    }
}
