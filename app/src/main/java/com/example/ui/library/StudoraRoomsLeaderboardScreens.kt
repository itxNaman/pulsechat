package com.example.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.LeaderboardProfile
import com.example.data.model.RoomPresenceStatus
import com.example.data.model.StudyLog
import com.example.data.model.StudyPrivacySettings
import com.example.data.model.StudyRoom
import com.example.data.model.UserProfile
import com.example.data.repository.StudoraRepository
import com.example.ui.chat.UserAvatar
import com.example.util.StudoraEngine
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudoraRoomsScreen(
    rooms: List<StudyRoom>,
    currentUserId: String,
    myProfile: UserProfile?,
    currentSubjectName: String,
    friendProfiles: List<UserProfile>,
    studoraRepository: StudoraRepository,
    onBack: () -> Unit
) {
    var selectedRoomId by remember { mutableStateOf<String?>(null) }
    val selectedRoom = remember(rooms, selectedRoomId) {
        rooms.find { it.id == selectedRoomId }
    }

    BackHandler {
        if (selectedRoom != null) {
            selectedRoomId = null
        } else {
            onBack()
        }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var myRoomStatus by remember { mutableStateOf(RoomPresenceStatus.STUDYING) }

    val ownedRoomsCount = remember(rooms, currentUserId) {
        rooms.count { it.ownerUid == currentUserId }
    }

    if (selectedRoom != null) {
        val presenceList by remember(selectedRoom.id) {
            studoraRepository.observeRoomPresence(selectedRoom.id)
        }.collectAsStateWithLifecycle(initialValue = emptyList())

        val presenceByUid = remember(presenceList) {
            presenceList.associateBy { it.userId }
        }
        val isOwner = selectedRoom.ownerUid == currentUserId

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(
                                onClick = { selectedRoomId = null },
                                modifier = Modifier.testTag("room_detail_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Rooms")
                            }
                        },
                        title = {
                            Column {
                                Text(selectedRoom.name, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${selectedRoom.members.size}/20 members",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        actions = {
                            if (isOwner && selectedRoom.members.size < 20) {
                                IconButton(
                                    onClick = { showInviteDialog = true },
                                    modifier = Modifier.testTag("room_invite_button")
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = "Invite Friend")
                                }
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val res = if (isOwner) {
                                            studoraRepository.deleteStudyRoom(selectedRoom.id)
                                        } else {
                                            studoraRepository.leaveStudyRoom(selectedRoom)
                                        }
                                        if (res.isSuccess) {
                                            selectedRoomId = null
                                            Toast.makeText(
                                                context,
                                                if (isOwner) "Room deleted" else "Left room",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("room_leave_delete_button")
                            ) {
                                Icon(
                                    imageVector = if (isOwner) Icons.Default.DeleteOutline else Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = if (isOwner) "Delete Room" else "Leave Room",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    )
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Your Live Room Status",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        RoomPresenceStatus.entries.forEach { st ->
                                            FilterChip(
                                                selected = myRoomStatus == st,
                                                onClick = {
                                                    myRoomStatus = st
                                                    scope.launch {
                                                        studoraRepository.updateRoomPresence(
                                                            room = selectedRoom,
                                                            myProfile = myProfile,
                                                            status = st,
                                                            subjectName = currentSubjectName
                                                        )
                                                    }
                                                },
                                                label = { Text(st.label) },
                                                modifier = Modifier.testTag("room_status_${st.key}")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Text(
                                text = "Room Members",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        items(selectedRoom.members, key = { it }) { memberUid ->
                            val pres = presenceByUid[memberUid]
                            val updatedMs = pres?.updatedAt?.toDate()?.time ?: 0L
                            val isStale = StudoraEngine.isRoomPresenceStale(updatedMs)
                            val effectiveStatus = when {
                                pres == null || isStale -> "Idle"
                                else -> RoomPresenceStatus.fromKey(pres.status).label
                            }
                            val name = pres?.displayName?.ifBlank { null }
                                ?: selectedRoom.memberNames[memberUid]
                                ?: friendProfiles.find { it.userId == memberUid }?.displayName
                                ?: "Member"
                            val avatar = pres?.avatarUrl?.ifBlank { null }
                                ?: selectedRoom.memberAvatars[memberUid]
                                ?: friendProfiles.find { it.userId == memberUid }?.avatarUrl
                                ?: ""

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    UserAvatar(name = name, avatarKey = avatar, size = 38)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                            if (memberUid == selectedRoom.ownerUid) {
                                                Text(
                                                    "Host",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        val detail = buildString {
                                            append(effectiveStatus)
                                            if (pres != null && !isStale && pres.subjectName.isNotBlank() && pres.status == "studying") {
                                                append(" · ${pres.subjectName}")
                                            }
                                        }
                                        Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (isOwner && memberUid != currentUserId) {
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    studoraRepository.removeMemberFromRoom(selectedRoom, memberUid)
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.PersonRemove, contentDescription = "Remove Member", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showInviteDialog) {
            val invitable = friendProfiles.filter { it.userId !in selectedRoom.members }
            AlertDialog(
                onDismissRequest = { showInviteDialog = false },
                title = { Text("Invite Friends", fontWeight = FontWeight.Bold) },
                text = {
                    if (invitable.isEmpty()) {
                        Text("All your friends are already in this room (or add friends in Chats).", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            invitable.take(15).forEach { friend ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            scope.launch {
                                                studoraRepository.inviteFriendToRoom(selectedRoom, friend)
                                                showInviteDialog = false
                                                Toast.makeText(context, "Added ${friend.displayName}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                ) {
                                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        UserAvatar(name = friend.displayName, avatarKey = friend.avatarUrl, size = 30)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(friend.displayName, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showInviteDialog = false }) { Text("Close") }
                }
            )
        }
    } else {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("studora_rooms_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                        title = {
                            Column {
                                Text("Study Rooms", fontWeight = FontWeight.Bold)
                                Text(
                                    text = "$ownedRoomsCount/10 hosted · Invite-only with friends",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                },
                floatingActionButton = {
                    FloatingActionButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.testTag("rooms_create_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Create Study Room")
                    }
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (rooms.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 40.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        Icons.Default.Groups,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text("No Study Rooms Yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Create an invite-only quiet room and see when friends are studying.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(rooms, key = { it.id }) { room ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { selectedRoomId = room.id }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(room.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${room.members.size}/20 members" + if (room.ownerUid == currentUserId) " · Host" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text("Open", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateRoomDialog(
            friendProfiles = friendProfiles,
            onDismiss = { showCreateDialog = false },
            onCreate = { roomName, invited ->
                scope.launch {
                    val res = studoraRepository.createStudyRoom(roomName, myProfile, invited)
                    if (res.isSuccess) {
                        showCreateDialog = false
                        selectedRoomId = res.getOrNull()
                        Toast.makeText(context, "Room created", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, res.exceptionOrNull()?.message ?: "Could not create room", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun CreateRoomDialog(
    friendProfiles: List<UserProfile>,
    onDismiss: () -> Unit,
    onCreate: (String, List<UserProfile>) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val selectedUids = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Study Room", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 40) name = it },
                    label = { Text("Room name (e.g., Late Night Finals)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("room_create_name_input")
                )
                if (friendProfiles.isNotEmpty()) {
                    Text("Invite friends (optional):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    friendProfiles.take(10).forEach { friend ->
                        val picked = friend.userId in selectedUids
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (picked) selectedUids.remove(friend.userId)
                                    else if (selectedUids.size < 19) selectedUids.add(friend.userId)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(name = friend.displayName, avatarKey = friend.avatarUrl, size = 28)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(friend.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (picked) Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = friendProfiles.filter { it.userId in selectedUids }
                    onCreate(name, chosen)
                },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("room_create_confirm_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudoraLeaderboardScreen(
    leaderboardProfiles: List<LeaderboardProfile>,
    privacySettings: StudyPrivacySettings,
    currentUserId: String,
    myProfile: UserProfile?,
    allLogs: List<StudyLog>,
    friendUids: List<String>,
    studoraRepository: StudoraRepository,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var windowIndex by remember { mutableIntStateOf(0) } // 0 = 7d, 1 = 30d

    val rankedRows = remember(leaderboardProfiles, currentUserId, windowIndex) {
        StudoraEngine.rankLeaderboard(
            profiles = leaderboardProfiles,
            currentUserId = currentUserId,
            use30Days = windowIndex == 1
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("studora_leaderboard_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("Friends Leaderboard", fontWeight = FontWeight.Bold) }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Privacy & Opt-In Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Study Privacy & Opt-In", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                PrivacySwitchRow(
                                    title = "Appear on friends leaderboard",
                                    subtitle = "Fail-closed opt-in. Off by default until you join.",
                                    checked = privacySettings.leaderboardOptIn,
                                    testTag = "leaderboard_opt_in_switch",
                                    onCheckedChange = { enabled ->
                                        val next = privacySettings.copy(leaderboardOptIn = enabled)
                                        scope.launch {
                                            studoraRepository.updateStudyPrivacy(next, myProfile, allLogs, friendUids)
                                            Toast.makeText(
                                                context,
                                                if (enabled) "Joined friends leaderboard" else "Hidden from leaderboard",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                PrivacySwitchRow(
                                    title = "Share live study activity",
                                    subtitle = "Let friends see when you are actively studying",
                                    checked = privacySettings.showActivityToFriends,
                                    testTag = "privacy_show_activity_switch",
                                    onCheckedChange = { enabled ->
                                        scope.launch {
                                            studoraRepository.updateStudyPrivacy(
                                                privacySettings.copy(showActivityToFriends = enabled),
                                                myProfile,
                                                allLogs,
                                                friendUids
                                            )
                                        }
                                    }
                                )
                                PrivacySwitchRow(
                                    title = "Share study durations & totals",
                                    subtitle = "Display today's total focus time to friends",
                                    checked = privacySettings.showStudyTime,
                                    testTag = "privacy_show_time_switch",
                                    onCheckedChange = { enabled ->
                                        scope.launch {
                                            studoraRepository.updateStudyPrivacy(
                                                privacySettings.copy(showStudyTime = enabled),
                                                myProfile,
                                                allLogs,
                                                friendUids
                                            )
                                        }
                                    }
                                )
                                PrivacySwitchRow(
                                    title = "Share subject & topic names",
                                    subtitle = "Show what topic you're studying right now",
                                    checked = privacySettings.showTopics,
                                    testTag = "privacy_show_topics_switch",
                                    onCheckedChange = { enabled ->
                                        scope.launch {
                                            studoraRepository.updateStudyPrivacy(
                                                privacySettings.copy(showTopics = enabled),
                                                myProfile,
                                                allLogs,
                                                friendUids
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // 7d / 30d Switcher
                    item {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = windowIndex == 0,
                                onClick = { windowIndex = 0 },
                                shape = SegmentedButtonDefaults.itemShape(0, 2),
                                modifier = Modifier.testTag("leaderboard_window_7d"),
                                label = { Text("Last 7 Days") }
                            )
                            SegmentedButton(
                                selected = windowIndex == 1,
                                onClick = { windowIndex = 1 },
                                shape = SegmentedButtonDefaults.itemShape(1, 2),
                                modifier = Modifier.testTag("leaderboard_window_30d"),
                                label = { Text("Last 30 Days") }
                            )
                        }
                    }

                    if (rankedRows.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.Leaderboard,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("No ranked friends yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Turn on 'Appear on friends leaderboard' above to sync your study totals with friends.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(rankedRows, key = { it.profile.userId }) { row ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (row.isCurrentUser) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (row.isCurrentUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "#${row.rank}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (row.rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(36.dp)
                                    )
                                    UserAvatar(
                                        name = row.profile.displayName.ifBlank { "Friend" },
                                        avatarKey = row.profile.avatarUrl,
                                        size = 38
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = row.profile.displayName.ifBlank { "@${row.profile.username}" },
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (row.isCurrentUser) {
                                                Text(
                                                    "(You)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${row.profile.totalSessionsCount} sessions logged",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = formatDurationCompact(row.durationSec),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
