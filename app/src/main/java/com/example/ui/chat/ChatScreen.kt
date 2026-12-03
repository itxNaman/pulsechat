package com.example.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.ai.PulseAiViewModel
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.UserProfile
import com.example.data.prefs.ChatWallpaper
import com.example.data.repository.ChatRepository
import com.example.ui.ai.ChatSummaryBottomSheet
import com.example.ui.ai.SmartReplyAiBar
import com.example.ui.components.BreathingPulseDot
import com.example.ui.components.rememberAmbientHaptic
import com.example.ui.theme.BubbleIncomingDark
import com.example.ui.theme.BubbleIncomingLight
import com.example.ui.theme.BubbleOutgoingDark
import com.example.ui.theme.BubbleOutgoingLight
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TickReadColor
import com.example.service.AppRuntimeState
import com.example.util.MediaUtils
import com.example.util.VoiceNotePlayer
import com.example.util.VoiceNoteRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    conversationId: String,
    currentUserId: String,
    conversation: Conversation?,
    allConversations: List<Conversation>,
    messages: List<ChatMessage>,
    repository: ChatRepository,
    isDarkTheme: Boolean,
    isArchived: Boolean = false,
    isLocked: Boolean = false,
    chatWallpaper: ChatWallpaper = ChatWallpaper.DEFAULT,
    customWallpaperPath: String = "",
    onSelectWallpaper: (ChatWallpaper) -> Unit = {},
    onSelectCustomWallpaperUri: (Uri) -> Unit = {},
    onResetWallpaper: () -> Unit = {},
    onToggleArchive: () -> Unit = {},
    onToggleLock: () -> Unit = {},
    onStartCall: (calleeId: String, calleeName: String, calleeAvatar: String) -> Unit,
    onStartVideoCall: (calleeId: String, calleeName: String, calleeAvatar: String) -> Unit = { _, _, _ -> },
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val performHaptic = rememberAmbientHaptic()

    var textInput by remember { mutableStateOf("") }
    var replyingToMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var selectedMessageForOptions by remember { mutableStateOf<ChatMessage?>(null) }
    var isSending by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showDrawingPad by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showInChatSearch by remember { mutableStateOf(false) }
    var messageSearchQuery by remember { mutableStateOf("") }
    var previewImageMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardMessageTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showContactInfoDialog by remember { mutableStateOf(false) }
    var showAiSummarySheet by remember { mutableStateOf(false) }
    var showWallpaperSheet by remember { mutableStateOf(false) }
    var peerProfile by remember { mutableStateOf<UserProfile?>(null) }
    var isTypingPublished by remember { mutableStateOf(false) }

    val aiViewModel: PulseAiViewModel = viewModel(key = "pulse_ai_chat_$conversationId")
    val summaryState by aiViewModel.summaryState.collectAsStateWithLifecycle()
    val smartReplyState by aiViewModel.smartReplyState.collectAsStateWithLifecycle()
    val polishDraftState by aiViewModel.polishDraftState.collectAsStateWithLifecycle()

    // Voice Recording state
    val voiceRecorder = remember { VoiceNoteRecorder(context) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    val playingMessageId by VoiceNotePlayer.playingMessageId.collectAsStateWithLifecycle()

    val filteredMessages = remember(messages, showInChatSearch, messageSearchQuery) {
        if (!showInChatSearch || messageSearchQuery.isBlank()) {
            messages
        } else {
            val q = messageSearchQuery.trim().lowercase()
            messages.filter {
                it.text.lowercase().contains(q) || it.mediaName.lowercase().contains(q)
            }
        }
    }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            recordingSeconds = 0
            while (isRecordingVoice) {
                delay(1000L)
                recordingSeconds++
            }
        }
    }

    val isGroup = conversation?.type == "group"
    val otherUid = conversation?.participants?.firstOrNull { it != currentUserId }
    val livePeerProfile by remember(otherUid, isGroup) {
        if (!isGroup && otherUid != null) {
            repository.observeUserProfile(otherUid)
        } else {
            kotlinx.coroutines.flow.flowOf(null)
        }
    }.collectAsStateWithLifecycle(initialValue = null)

    // Batch-mark received messages as read (1 WriteBatch -> blue double tick on sender's phone)
    // Also clears conversation lastMessageReadBy so the home blue dot never lingers
    LaunchedEffect(messages, conversation?.lastMessageSenderId, conversation?.lastMessageReadBy) {
        val unreadIds = messages
            .filter { it.senderId != currentUserId && (!it.readBy.contains(currentUserId) || it.status != "read") }
            .map { it.id }
        if (unreadIds.isNotEmpty()) {
            repository.markMessagesRead(conversationId, unreadIds)
        } else if (
            conversation != null &&
            conversation.lastMessageSenderId.isNotBlank() &&
            conversation.lastMessageSenderId != currentUserId &&
            !conversation.lastMessageReadBy.contains(currentUserId)
        ) {
            repository.markConversationLastMessageRead(conversationId)
        }
        if (messages.isNotEmpty() && !showInChatSearch) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    // Throttled typing indicator (only updates on state transitions)
    LaunchedEffect(textInput) {
        if (textInput.isNotBlank()) {
            if (!isTypingPublished) {
                isTypingPublished = true
                repository.setTypingStatus(conversationId, isTyping = true)
            }
            delay(3500L)
            if (isTypingPublished) {
                isTypingPublished = false
                repository.setTypingStatus(conversationId, isTyping = false)
            }
        } else if (isTypingPublished) {
            isTypingPublished = false
            repository.setTypingStatus(conversationId, isTyping = false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.stopAndDiscard()
            VoiceNotePlayer.stop()
            AppRuntimeState.processScope.launch {
                repository.setTypingStatus(conversationId, isTyping = false)
            }
        }
    }

    // Photo Picker (compressed JPEG Base64 <= 280KB to pass Firestore rule cap reliably)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isSending = true
                val compressed = MediaUtils.compressImageToDataUri(context, uri)
                if (compressed.isFailure) {
                    isSending = false
                    Toast.makeText(
                        context,
                        compressed.exceptionOrNull()?.message ?: "Could not process selected photo.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }

                val (dataUri, byteCount) = compressed.getOrThrow()
                val sendRes = repository.sendMessage(
                    conversationId = conversationId,
                    text = textInput,
                    mediaType = "image",
                    mediaUrl = dataUri,
                    mediaName = "photo_${System.currentTimeMillis()}.jpg",
                    mediaSize = byteCount,
                    knownParticipants = conversation?.participants
                )
                isSending = false
                if (sendRes.isSuccess) {
                    textInput = ""
                    replyingToMessage = null
                } else {
                    Toast.makeText(
                        context,
                        sendRes.exceptionOrNull()?.message ?: "Failed to send photo.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // Document Picker
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isSending = true
                val fileRes = MediaUtils.readDocumentToDataUri(context, uri)
                if (fileRes.isFailure) {
                    isSending = false
                    Toast.makeText(
                        context,
                        fileRes.exceptionOrNull()?.message ?: "Could not attach file.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }

                val (dataUri, fileName, byteCount) = fileRes.getOrThrow()
                val sendRes = repository.sendMessage(
                    conversationId = conversationId,
                    text = textInput,
                    mediaType = "file",
                    mediaUrl = dataUri,
                    mediaName = fileName,
                    mediaSize = byteCount,
                    knownParticipants = conversation?.participants
                )
                isSending = false
                if (sendRes.isSuccess) {
                    textInput = ""
                    replyingToMessage = null
                } else {
                    Toast.makeText(
                        context,
                        sendRes.exceptionOrNull()?.message ?: "Failed to send file.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // Mic Permission Launcher for Voice Notes
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (voiceRecorder.startRecording()) {
                isRecordingVoice = true
            } else {
                Toast.makeText(context, "Could not start voice recording.", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Microphone permission is required for voice messages.", Toast.LENGTH_SHORT).show()
        }
    }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onSelectCustomWallpaperUri(uri)
        }
    }

    val displayTitle = if (isGroup) {
        conversation?.title?.ifBlank { "Group Chat" } ?: "Group Chat"
    } else {
        livePeerProfile?.displayName?.ifBlank { null }
            ?: conversation?.participantNames?.get(otherUid)
            ?: conversation?.title?.ifBlank { "Chat" }
            ?: "Chat"
    }
    val avatarKey = if (isGroup) {
        ""
    } else {
        livePeerProfile?.avatarUrl?.ifBlank { null }
            ?: conversation?.participantAvatars?.get(otherUid)
            ?: ""
    }
    val isOtherTyping = conversation?.typingUsers?.any { it != currentUserId } == true
    val peerPresenceLabel = remember(isGroup, isOtherTyping, livePeerProfile, conversation?.participants) {
        when {
            isOtherTyping -> "typing..."
            isGroup -> "${conversation?.participants?.size ?: 0} members"
            livePeerProfile?.status == "online" -> "Online"
            livePeerProfile?.lastSeen != null -> "Last seen ${formatLastSeen(livePeerProfile?.lastSeen)}"
            else -> "Offline"
        }
    }
    val isPeerOnline = !isGroup && !isOtherTyping && livePeerProfile?.status == "online"

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            if (!isGroup && otherUid != null) {
                                peerProfile = livePeerProfile
                                showContactInfoDialog = true
                                scope.launch {
                                    peerProfile = repository.getUserProfile(otherUid, forceRefresh = true).getOrNull() ?: livePeerProfile
                                }
                            }
                        }
                    ) {
                        if (isGroup) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Group, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        } else {
                            UserAvatar(name = displayTitle, avatarKey = avatarKey, size = 38)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isPeerOnline) {
                                    BreathingPulseDot(
                                        color = StatusOnline,
                                        isPulsing = true,
                                        dotSize = 6.dp,
                                        testTag = "chat_peer_online_pulse"
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    text = peerPresenceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isOtherTyping || isPeerOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (!isGroup && otherUid != null) {
                        IconButton(
                            onClick = { onStartVideoCall(otherUid, displayTitle, avatarKey) },
                            modifier = Modifier.testTag("chat_video_call_button")
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = "Video Call", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(
                            onClick = { onStartCall(otherUid, displayTitle, avatarKey) },
                            modifier = Modifier.testTag("chat_voice_call_button")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = "Voice Call", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    IconButton(
                        onClick = {
                            showAiSummarySheet = true
                            aiViewModel.summarizeChat(
                                messages = messages,
                                currentUserId = currentUserId,
                                chatTitle = displayTitle
                            )
                        },
                        modifier = Modifier.testTag("chat_ai_summarize_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Catch-Up Summary",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("chat_more_button")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Chat Options")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (showInChatSearch) "Hide Search" else "Search Messages") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showInChatSearch = !showInChatSearch
                                    if (!showInChatSearch) messageSearchQuery = ""
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Chat Wallpaper") },
                                leadingIcon = { Icon(Icons.Default.Wallpaper, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showWallpaperSheet = true
                                },
                                modifier = Modifier.testTag("chat_wallpaper_menu_item")
                            )
                            DropdownMenuItem(
                                text = { Text(if (isArchived) "Unarchive Chat" else "Archive Chat") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleArchive()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isLocked) "Unlock Chat" else "Lock Chat") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleLock()
                                }
                            )
                            if (!isGroup && otherUid != null) {
                                DropdownMenuItem(
                                    text = { Text("Block User", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showOverflowMenu = false
                                        scope.launch {
                                            val res = repository.blockUser(otherUid)
                                            if (res.isSuccess) {
                                                Toast.makeText(context, "$displayTitle blocked", Toast.LENGTH_SHORT).show()
                                                onBack()
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding()
                .background(MaterialTheme.colorScheme.background)
        ) {
            AnimatedVisibility(visible = showInChatSearch) {
                OutlinedTextField(
                    value = messageSearchQuery,
                    onValueChange = { messageSearchQuery = it },
                    placeholder = { Text("Search in conversation...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            messageSearchQuery = ""
                            showInChatSearch = false
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Close search")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                ChatWallpaperBackdrop(
                    wallpaper = chatWallpaper,
                    customWallpaperPath = customWallpaperPath,
                    isDarkTheme = isDarkTheme,
                    modifier = Modifier.matchParentSize()
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                            Text(
                                text = "Messages are verified and secured via Firebase",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                items(filteredMessages, key = { it.id }) { message ->
                    val isMine = message.senderId == currentUserId
                    MessageBubble(
                        message = message,
                        isMine = isMine,
                        isGroup = isGroup,
                        isDarkTheme = isDarkTheme,
                        isPlayingAudio = playingMessageId == message.id,
                        onLongClick = {
                            selectedMessageForOptions = message
                        },
                        onSwipeReply = {
                            replyingToMessage = message
                        },
                        onImageClick = {
                            previewImageMessage = message
                        },
                        onAudioToggleClick = {
                            VoiceNotePlayer.togglePlay(context, message.id, message.mediaUrl)
                        },
                        onFileClick = {
                            val opened = MediaUtils.openCachedFile(
                                context = context,
                                dataUri = message.mediaUrl,
                                fileName = message.mediaName.ifBlank { "attachment" }
                            )
                            if (!opened) {
                                Toast.makeText(context, "No app available to open this file.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDownloadMediaClick = {
                            scope.launch {
                                val res = MediaUtils.saveAttachmentToDownloads(
                                    context = context,
                                    dataUri = message.mediaUrl,
                                    fileName = message.mediaName,
                                    mediaType = message.mediaType
                                )
                                Toast.makeText(
                                    context,
                                    res.getOrElse { it.message ?: "Download failed." },
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onReactionClick = { emoji ->
                            scope.launch {
                                repository.toggleReaction(conversationId, message.id, emoji)
                            }
                        }
                    )
                }
                }
            }

            // Quoted Reply Preview
            AnimatedVisibility(visible = replyingToMessage != null) {
                if (replyingToMessage != null) {
                    val reply = replyingToMessage!!
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Replying to ${reply.senderName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = reply.text.ifBlank { reply.mediaName.ifBlank { reply.mediaType } },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { replyingToMessage = null }) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel reply")
                            }
                        }
                    }
                }
            }

            // AI Smart Replies & Draft Polish strip
            if (!isRecordingVoice) {
                SmartReplyAiBar(
                    hasDraftText = textInput.isNotBlank(),
                    smartReplyState = smartReplyState,
                    polishDraftState = polishDraftState,
                    onRequestSmartReplies = {
                        aiViewModel.generateSmartReplies(
                            messages = messages,
                            currentUserId = currentUserId,
                            chatTitle = displayTitle
                        )
                    },
                    onSelectReply = { selectedReply ->
                        textInput = selectedReply
                    },
                    onDismissSmartReplies = { aiViewModel.clearSmartReplies() },
                    onRequestPolishDraft = {
                        aiViewModel.polishDraft(
                            draft = textInput,
                            messages = messages,
                            currentUserId = currentUserId,
                            onPolished = { polished -> textInput = polished }
                        )
                    },
                    onDismissPolishError = { aiViewModel.clearPolishDraft() }
                )
            }

            // Bottom Input Bar or Active Voice Recorder Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                if (isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = {
                                voiceRecorder.stopAndDiscard()
                                isRecordingVoice = false
                            },
                            modifier = Modifier.testTag("cancel_voice_button")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Cancel Recording", tint = MaterialTheme.colorScheme.error)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val formattedTime = String.format(
                                Locale.getDefault(),
                                "Recording %02d:%02d",
                                recordingSeconds / 60,
                                recordingSeconds % 60
                            )
                            Text(
                                text = formattedTime,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        IconButton(
                            onClick = {
                                isRecordingVoice = false
                                val encoded = voiceRecorder.stopAndEncode()
                                if (encoded == null) {
                                    Toast.makeText(context, "Voice note failed or exceeded size limit.", Toast.LENGTH_SHORT).show()
                                } else {
                                    val (dataUri, byteCount, durSec) = encoded
                                    isSending = true
                                    scope.launch {
                                        val res = repository.sendMessage(
                                            conversationId = conversationId,
                                            text = "",
                                            mediaType = "audio",
                                            mediaUrl = dataUri,
                                            mediaName = "${durSec}s",
                                            mediaSize = byteCount,
                                            knownParticipants = conversation?.participants
                                        )
                                        isSending = false
                                        if (res.isFailure) {
                                            Toast.makeText(
                                                context,
                                                res.exceptionOrNull()?.message ?: "Failed to send voice note.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                .testTag("send_voice_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send Voice Note",
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { showAttachSheet = true },
                            enabled = !isSending,
                            modifier = Modifier.testTag("chat_attach_media_button")
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = "Attach Media", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(
                            onClick = { showDrawingPad = true },
                            enabled = !isSending,
                            modifier = Modifier.testTag("chat_open_drawing_button")
                        ) {
                            Icon(Icons.Default.Brush, contentDescription = "Draw Sketch", tint = MaterialTheme.colorScheme.secondary)
                        }

                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text("Message...") },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                                .testTag("chat_message_input")
                        )

                        if (textInput.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    val cleanText = textInput.trim()
                                    if (cleanText.isBlank()) return@IconButton

                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    val reply = replyingToMessage
                                    val participantsSnapshot = conversation?.participants
                                    // Clear input immediately for snappy WhatsApp-like feel
                                    textInput = ""
                                    replyingToMessage = null
                                    scope.launch {
                                        val res = repository.sendMessage(
                                            conversationId = conversationId,
                                            text = cleanText,
                                            mediaType = "none",
                                            replyToMessageId = reply?.id ?: "",
                                            replyToText = reply?.text ?: "",
                                            replyToSenderName = reply?.senderName ?: "",
                                            knownParticipants = participantsSnapshot
                                        )
                                        if (res.isFailure) {
                                            textInput = cleanText
                                            Toast.makeText(
                                                context,
                                                res.exceptionOrNull()?.message ?: "Failed to send message.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape
                                    )
                                    .testTag("chat_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    if (isSending) return@IconButton
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        if (voiceRecorder.startRecording()) {
                                            isRecordingVoice = true
                                        } else {
                                            Toast.makeText(context, "Could not start recording.", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                enabled = !isSending,
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape
                                    )
                                    .testTag("chat_record_voice_button")
                            ) {
                                if (isSending) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = "Record Voice Message",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Attachment Picker Sheet (Photo vs Document)
    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Share Media or File",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showAttachSheet = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .padding(vertical = 12.dp)
                        .testTag("attach_photo_option"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Photo, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text("Photo from Gallery", style = MaterialTheme.typography.bodyLarge)
                        Text("Automatically compressed for fast delivery", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showAttachSheet = false
                            documentPickerLauncher.launch(arrayOf("*/*"))
                        }
                        .padding(vertical = 12.dp)
                        .testTag("attach_document_option"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text("Document or PDF", style = MaterialTheme.typography.bodyLarge)
                        Text("Up to 290 KB per document", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showAttachSheet = false
                            showDrawingPad = true
                        }
                        .padding(vertical = 12.dp)
                        .testTag("attach_drawing_option"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Brush, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text("Freehand Drawing", style = MaterialTheme.typography.bodyLarge)
                        Text("Sketch and send directly in this chat", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showDrawingPad) {
        DrawingPadDialog(
            recipientLabel = displayTitle,
            onDismiss = { showDrawingPad = false },
            onSendDrawing = { dataUri, byteCount, drawingCaption ->
                showDrawingPad = false
                isSending = true
                val reply = replyingToMessage
                replyingToMessage = null
                scope.launch {
                    val sendRes = repository.sendMessage(
                        conversationId = conversationId,
                        text = drawingCaption,
                        mediaType = "image",
                        mediaUrl = dataUri,
                        mediaName = "sketch_${System.currentTimeMillis()}.jpg",
                        mediaSize = byteCount,
                        replyToMessageId = reply?.id ?: "",
                        replyToText = reply?.text ?: "",
                        replyToSenderName = reply?.senderName ?: "",
                        knownParticipants = conversation?.participants
                    )
                    isSending = false
                    if (sendRes.isFailure) {
                        Toast.makeText(
                            context,
                            sendRes.exceptionOrNull()?.message ?: "Failed to send drawing.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if (showAiSummarySheet) {
        ChatSummaryBottomSheet(
            chatTitle = displayTitle,
            summaryState = summaryState,
            onRefresh = {
                aiViewModel.summarizeChat(
                    messages = messages,
                    currentUserId = currentUserId,
                    chatTitle = displayTitle
                )
            },
            onDismiss = { showAiSummarySheet = false }
        )
    }

    if (showWallpaperSheet) {
        ChatWallpaperPickerSheet(
            selectedWallpaper = chatWallpaper,
            customWallpaperPath = customWallpaperPath,
            isDarkTheme = isDarkTheme,
            onSelectPreset = { preset ->
                onSelectWallpaper(preset)
            },
            onPickCustomPhoto = {
                wallpaperPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onResetDefault = {
                onResetWallpaper()
                showWallpaperSheet = false
            },
            onDismiss = { showWallpaperSheet = false }
        )
    }

    // Full-screen Image Preview Dialog with Download button
    if (previewImageMessage != null) {
        val imgMsg = previewImageMessage!!
        val bmp = remember(imgMsg.mediaUrl) { MediaUtils.decodeBase64Bitmap(imgMsg.mediaUrl) }
        Dialog(onDismissRequest = { previewImageMessage = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.padding(8.dp)) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Full photo preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(420.dp)
                        )
                    } else {
                        AsyncImage(
                            model = imgMsg.mediaUrl,
                            contentDescription = "Full photo preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(420.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.align(Alignment.TopEnd),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (imgMsg.mediaUrl.startsWith("data:")) {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val res = MediaUtils.saveAttachmentToDownloads(
                                            context = context,
                                            dataUri = imgMsg.mediaUrl,
                                            fileName = imgMsg.mediaName,
                                            mediaType = imgMsg.mediaType
                                        )
                                        Toast.makeText(
                                            context,
                                            res.getOrElse { it.message ?: "Download failed." },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .testTag("preview_download_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = "Save to Phone", tint = Color.White)
                            }
                        }
                        IconButton(
                            onClick = { previewImageMessage = null },
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }
            }
        }
    }

    // Message Context Actions Sheet
    if (selectedMessageForOptions != null) {
        val message = selectedMessageForOptions!!
        val isMine = message.senderId == currentUserId

        ModalBottomSheet(
            onDismissRequest = { selectedMessageForOptions = null },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    listOf("❤️", "👍", "😂", "😮", "😢", "🔥").forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 28.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    scope.launch {
                                        repository.toggleReaction(conversationId, message.id, emoji)
                                    }
                                    selectedMessageForOptions = null
                                }
                                .padding(6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            replyingToMessage = message
                            selectedMessageForOptions = null
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text("Reply to message", style = MaterialTheme.typography.bodyLarge)
                }

                if (!message.isDeletedForEveryone) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                forwardMessageTarget = message
                                selectedMessageForOptions = null
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("Forward message", style = MaterialTheme.typography.bodyLarge)
                    }
                }

                if (!message.isDeletedForEveryone && message.mediaUrl.startsWith("data:")) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedMessageForOptions = null
                                scope.launch {
                                    val res = MediaUtils.saveAttachmentToDownloads(
                                        context = context,
                                        dataUri = message.mediaUrl,
                                        fileName = message.mediaName,
                                        mediaType = message.mediaType
                                    )
                                    Toast.makeText(
                                        context,
                                        res.getOrElse { it.message ?: "Download failed." },
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("Save attachment to phone", style = MaterialTheme.typography.bodyLarge)
                    }
                }

                if (message.text.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("PulseChat message", message.text)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                selectedMessageForOptions = null
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("Copy text", style = MaterialTheme.typography.bodyLarge)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            scope.launch {
                                repository.deleteMessageForMe(conversationId, message.id)
                            }
                            selectedMessageForOptions = null
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text("Delete for me", style = MaterialTheme.typography.bodyLarge)
                }

                if (isMine && !message.isDeletedForEveryone) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    repository.deleteMessageForEveryone(conversationId, message.id)
                                }
                                selectedMessageForOptions = null
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("Delete for everyone", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Forward Message Dialog
    if (forwardMessageTarget != null) {
        val msgToForward = forwardMessageTarget!!
        AlertDialog(
            onDismissRequest = { forwardMessageTarget = null },
            title = { Text("Forward to...", fontWeight = FontWeight.Bold) },
            text = {
                val targets = allConversations.filter { it.id != conversationId }
                if (targets.isEmpty()) {
                    Text("No other conversations available.")
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp)) {
                        items(targets, key = { it.id }) { targetConv ->
                            val targetName = if (targetConv.type == "group") {
                                targetConv.title.ifBlank { "Group" }
                            } else {
                                val peer = targetConv.participants.firstOrNull { it != currentUserId }
                                targetConv.participantNames[peer] ?: targetConv.title.ifBlank { "Chat" }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        forwardMessageTarget = null
                                        scope.launch {
                                            val res = repository.sendMessage(
                                                conversationId = targetConv.id,
                                                text = msgToForward.text,
                                                mediaType = msgToForward.mediaType,
                                                mediaUrl = msgToForward.mediaUrl,
                                                mediaName = msgToForward.mediaName,
                                                mediaSize = msgToForward.mediaSize,
                                                knownParticipants = targetConv.participants
                                            )
                                            if (res.isSuccess) {
                                                Toast.makeText(context, "Forwarded to $targetName", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(name = targetName, avatarKey = "", size = 36)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(targetName, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { forwardMessageTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Contact Info Sheet
    if (showContactInfoDialog && otherUid != null) {
        AlertDialog(
            onDismissRequest = { showContactInfoDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(name = displayTitle, avatarKey = avatarKey, size = 48)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(peerProfile?.displayName ?: displayTitle, fontWeight = FontWeight.Bold)
                        peerProfile?.username?.takeIf { it.isNotBlank() }?.let { uname ->
                            Text("@$uname", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            text = {
                val info = livePeerProfile ?: peerProfile
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = info?.bio?.ifBlank { "PulseChat user" } ?: "Loading profile...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Status: $peerPresenceLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isPeerOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        showContactInfoDialog = false
                        onStartVideoCall(otherUid, displayTitle, avatarKey)
                    }) {
                        Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Video")
                    }
                    Button(onClick = {
                        showContactInfoDialog = false
                        onStartCall(otherUid, displayTitle, avatarKey)
                    }) {
                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Call")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showContactInfoDialog = false }) { Text("Close") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    isGroup: Boolean,
    isDarkTheme: Boolean,
    isPlayingAudio: Boolean,
    onLongClick: () -> Unit,
    onSwipeReply: () -> Unit,
    onImageClick: () -> Unit,
    onAudioToggleClick: () -> Unit,
    onFileClick: () -> Unit,
    onDownloadMediaClick: () -> Unit,
    onReactionClick: (String) -> Unit
) {
    val bubbleColor = if (isMine) {
        if (isDarkTheme) BubbleOutgoingDark else BubbleOutgoingLight
    } else {
        if (isDarkTheme) BubbleIncomingDark else BubbleIncomingLight
    }

    val bubbleShape = if (isMine) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val maxSwipePx = remember(density) { with(density) { 68.dp.toPx() } }
    val triggerPx = remember(density) { with(density) { 46.dp.toPx() } }
    var dragOffsetPx by remember(message.id) { mutableFloatStateOf(0f) }
    var triggeredReplyHaptic by remember(message.id) { mutableStateOf(false) }
    val animatedOffsetPx by animateFloatAsState(targetValue = dragOffsetPx, label = "swipe_reply")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(message.id) {
                detectHorizontalDragGestures(
                    onDragStart = { triggeredReplyHaptic = false },
                    onHorizontalDrag = { change, dragAmount ->
                        val next = (dragOffsetPx + dragAmount).coerceIn(0f, maxSwipePx)
                        if (next > 4f) {
                            change.consume()
                        }
                        dragOffsetPx = next
                        if (next >= triggerPx && !triggeredReplyHaptic) {
                            triggeredReplyHaptic = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    onDragEnd = {
                        if (dragOffsetPx >= triggerPx) {
                            onSwipeReply()
                        }
                        dragOffsetPx = 0f
                        triggeredReplyHaptic = false
                    },
                    onDragCancel = {
                        dragOffsetPx = 0f
                        triggeredReplyHaptic = false
                    }
                )
            }
    ) {
        if (animatedOffsetPx > 6f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp)
                    .size(32.dp)
                    .alpha((animatedOffsetPx / triggerPx).coerceIn(0f, 1f))
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = "Reply",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                .padding(vertical = 2.dp),
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            Card(
                shape = bubbleShape,
                colors = CardDefaults.cardColors(containerColor = bubbleColor),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier
                    .widthIn(min = 60.dp, max = 300.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = onLongClick
                    )
                    .testTag("message_bubble_${message.id}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (isGroup && !isMine) {
                        Text(
                            text = message.senderName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }

                    if (message.replyToMessageId.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(6.dp)) {
                                Text(
                                    text = message.replyToSenderName,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = message.replyToText,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Image / Sketch Media Preview + Quick Save Button
                    if (!message.isDeletedForEveryone && message.mediaType == "image" && message.mediaUrl.isNotBlank()) {
                        val bitmap = remember(message.mediaUrl) { MediaUtils.decodeBase64Bitmap(message.mediaUrl) }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "Attached photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onImageClick() }
                                )
                            } else {
                                AsyncImage(
                                    model = message.mediaUrl,
                                    contentDescription = "Attached photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onImageClick() }
                                )
                            }
                            if (message.mediaUrl.startsWith("data:")) {
                                IconButton(
                                    onClick = onDownloadMediaClick,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(34.dp)
                                        .background(Color.Black.copy(alpha = 0.52f), CircleShape)
                                        .testTag("download_media_${message.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Download Photo",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    // Voice Note Bubble + Download
                    if (!message.isDeletedForEveryone && message.mediaType == "audio" && message.mediaUrl.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                                .clickable { onAudioToggleClick() }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlayingAudio) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlayingAudio) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isPlayingAudio) "Playing voice note..." else "Voice message",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = message.mediaName.ifBlank { "Audio" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onDownloadMediaClick,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Save Voice Note",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    // Document / File Attachment Bubble + Download
                    if (!message.isDeletedForEveryone && message.mediaType == "file" && message.mediaUrl.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                                .clickable { onFileClick() }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = "Document",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.mediaName.ifBlank { "Document" },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sizeLabel = if (message.mediaSize > 0) "${(message.mediaSize / 1024).coerceAtLeast(1)} KB • Tap to open" else "Tap to open"
                                Text(
                                    text = sizeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onDownloadMediaClick,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("download_file_${message.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Download File",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                // Text Content
                if (message.isDeletedForEveryone) {
                    Text(
                        text = "This message was deleted",
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                } else if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val timeStr = if (message.createdAt != null) {
                        SimpleDateFormat("h:mm a", Locale.getDefault()).format(message.createdAt.toDate())
                    } else ""

                    Text(
                        text = timeStr,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )

                    if (isMine) {
                        Spacer(modifier = Modifier.width(4.dp))
                        val isReadByRecipient = message.status == "read" ||
                            message.readBy.any { it.isNotBlank() && it != message.senderId }
                        when {
                            isReadByRecipient -> Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = "Read",
                                tint = TickReadColor,
                                modifier = Modifier.size(15.dp)
                            )
                            message.status == "delivered" -> Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = "Delivered",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                modifier = Modifier.size(15.dp)
                            )
                            message.status == "sent" -> Icon(
                                imageVector = Icons.Default.Done,
                                contentDescription = "Sent",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                modifier = Modifier.size(15.dp)
                            )
                            else -> Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = "Pending",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
                }
            }

            if (message.reactions.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val counts = message.reactions.values.groupingBy { it }.eachCount()
                    counts.forEach { (emoji, count) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            tonalElevation = 2.dp,
                            modifier = Modifier.clickable { onReactionClick(emoji) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = emoji, fontSize = 12.sp)
                                if (count > 1) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(text = "$count", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatLastSeen(timestamp: com.google.firebase.Timestamp?): String {
    if (timestamp == null) return "recently"
    val date = timestamp.toDate()
    val diffMs = System.currentTimeMillis() - date.time
    return when {
        diffMs < 60_000L -> "just now"
        diffMs < 24 * 60 * 60 * 1000L -> "today at ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)}"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
    }
}
