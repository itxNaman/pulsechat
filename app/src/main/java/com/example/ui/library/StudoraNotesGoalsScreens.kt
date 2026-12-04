package com.example.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.SharedStudyNote
import com.example.data.model.StudyGoal
import com.example.data.model.StudyGoalKind
import com.example.data.model.StudyLog
import com.example.data.model.StudyNote
import com.example.data.model.StudyNoteShareRef
import com.example.data.model.StudySubject
import com.example.data.model.StudyTopic
import com.example.data.model.UserProfile
import com.example.data.repository.StudoraRepository
import com.example.ui.chat.UserAvatar
import com.example.util.GoalProgress
import com.example.util.StudoraEngine
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudoraNotesScreen(
    myNotes: List<StudyNote>,
    sharedWithMeNotes: List<SharedStudyNote>,
    noteShareRefs: List<StudyNoteShareRef>,
    subjects: List<StudySubject>,
    myProfile: UserProfile?,
    friendProfiles: List<UserProfile>,
    studoraRepository: StudoraRepository,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) } // 0 = My Notes, 1 = Shared With Me
    var query by remember { mutableStateOf("") }
    var editingNote by remember { mutableStateOf<StudyNote?>(null) }
    var showCreateEditor by remember { mutableStateOf(false) }
    var shareTargetNote by remember { mutableStateOf<StudyNote?>(null) }
    var viewingSharedNote by remember { mutableStateOf<SharedStudyNote?>(null) }

    val cleanQuery = query.trim().lowercase()
    val filteredMine = remember(myNotes, cleanQuery) {
        if (cleanQuery.isEmpty()) myNotes
        else myNotes.filter {
            it.title.lowercase().contains(cleanQuery) ||
                it.body.lowercase().contains(cleanQuery) ||
                it.subjectName.lowercase().contains(cleanQuery)
        }
    }
    val filteredShared = remember(sharedWithMeNotes, cleanQuery) {
        if (cleanQuery.isEmpty()) sharedWithMeNotes
        else sharedWithMeNotes.filter {
            it.title.lowercase().contains(cleanQuery) ||
                it.body.lowercase().contains(cleanQuery) ||
                it.subjectName.lowercase().contains(cleanQuery) ||
                it.ownerDisplayName.lowercase().contains(cleanQuery)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("studora_notes_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("Study Notes", fontWeight = FontWeight.Bold) }
                )
            },
            floatingActionButton = {
                if (tabIndex == 0) {
                    FloatingActionButton(
                        onClick = { showCreateEditor = true },
                        modifier = Modifier.testTag("notes_add_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "New Note")
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = tabIndex == 0,
                            onClick = { tabIndex = 0 },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("notes_tab_mine"),
                            label = { Text("My Notes (${myNotes.size})") }
                        )
                        SegmentedButton(
                            selected = tabIndex == 1,
                            onClick = { tabIndex = 1 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("notes_tab_shared"),
                            label = { Text("Shared (${sharedWithMeNotes.size})") }
                        )
                    }

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search notes...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notes_search_input")
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (tabIndex == 0) {
                            if (filteredMine.isEmpty()) {
                                item {
                                    Text(
                                        text = "No private study notes yet. Tap + to create one.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 24.dp)
                                    )
                                }
                            } else {
                                items(filteredMine, key = { it.id }) { note ->
                                    val shareCount = noteShareRefs.count { it.noteId == note.id }
                                    MyNoteCard(
                                        note = note,
                                        shareCount = shareCount,
                                        onEdit = { editingNote = note },
                                        onShare = { shareTargetNote = note },
                                        onDelete = {
                                            scope.launch {
                                                studoraRepository.deleteStudyNote(note.id)
                                                Toast.makeText(context, "Note deleted", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            if (filteredShared.isEmpty()) {
                                item {
                                    Text(
                                        text = "Friends haven't shared any note snapshots with you yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 24.dp)
                                    )
                                }
                            } else {
                                items(filteredShared, key = { it.id }) { shared ->
                                    SharedNoteCard(
                                        note = shared,
                                        onOpen = { viewingSharedNote = shared },
                                        onRemove = {
                                            scope.launch {
                                                studoraRepository.removeSharedNoteCopy(shared.id)
                                                Toast.makeText(context, "Removed shared copy", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateEditor || editingNote != null) {
        NoteEditorDialog(
            initialNote = editingNote,
            subjects = subjects,
            onDismiss = {
                showCreateEditor = false
                editingNote = null
            },
            onSave = { title, body, subjectName ->
                val existingId = editingNote?.id
                scope.launch {
                    val res = studoraRepository.saveStudyNote(existingId, title, body, subjectName)
                    if (res.isSuccess) {
                        showCreateEditor = false
                        editingNote = null
                        Toast.makeText(context, "Note saved", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Could not save note",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    shareTargetNote?.let { note ->
        val activeShares = noteShareRefs.filter { it.noteId == note.id }
        ShareNoteWithFriendDialog(
            note = note,
            activeShares = activeShares,
            friendProfiles = friendProfiles,
            onDismiss = { shareTargetNote = null },
            onShareToFriend = { friend ->
                scope.launch {
                    val res = studoraRepository.shareNoteWithFriend(note, myProfile, friend)
                    if (res.isSuccess) {
                        Toast.makeText(context, "Shared snapshot with ${friend.displayName}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Could not share note",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onRevokeShare = { recipientUid ->
                scope.launch {
                    val res = studoraRepository.revokeNoteShare(note.id, recipientUid)
                    if (res.isSuccess) {
                        Toast.makeText(context, "Stopped sharing note", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    viewingSharedNote?.let { shared ->
        AlertDialog(
            onDismissRequest = { viewingSharedNote = null },
            title = {
                Column {
                    Text(shared.title, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Shared by ${shared.ownerDisplayName.ifBlank { "@${shared.ownerUsername}" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (shared.subjectName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                shared.subjectName,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = shared.body.ifBlank { "(Empty note body)" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingSharedNote = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun MyNoteCard(
    note: StudyNote,
    shareCount: Int,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (shareCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Shared ($shareCount)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (note.subjectName.isNotBlank()) {
                Text(note.subjectName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            if (note.body.isNotBlank()) {
                Text(
                    text = note.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Share")
                }
                TextButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Note", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun SharedNoteCard(
    note: SharedStudyNote,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(
                    name = note.ownerDisplayName.ifBlank { "Friend" },
                    avatarKey = note.ownerAvatarUrl,
                    size = 32
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(note.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "From ${note.ownerDisplayName.ifBlank { "@${note.ownerUsername}" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove shared note")
                }
            }
            if (note.body.isNotBlank()) {
                Text(
                    text = note.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NoteEditorDialog(
    initialNote: StudyNote?,
    subjects: List<StudySubject>,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String, subjectName: String) -> Unit
) {
    var title by remember { mutableStateOf(initialNote?.title ?: "") }
    var body by remember { mutableStateOf(initialNote?.body ?: "") }
    var subjectName by remember { mutableStateOf(initialNote?.subjectName ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialNote == null) "New Study Note" else "Edit Note", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 120) title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_editor_title_input")
                )
                if (subjects.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = subjectName.isBlank(),
                                onClick = { subjectName = "" },
                                label = { Text("General") }
                            )
                        }
                        items(subjects.filter { !it.archived }, key = { it.id }) { s ->
                            FilterChip(
                                selected = subjectName == s.name,
                                onClick = { subjectName = s.name },
                                label = { Text(s.name) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = body,
                    onValueChange = { if (it.length <= 20000) body = it },
                    label = { Text("Write notes (Markdown or plain text)") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_editor_body_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, body, subjectName) },
                enabled = title.trim().isNotEmpty(),
                modifier = Modifier.testTag("note_editor_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ShareNoteWithFriendDialog(
    note: StudyNote,
    activeShares: List<StudyNoteShareRef>,
    friendProfiles: List<UserProfile>,
    onDismiss: () -> Unit,
    onShareToFriend: (UserProfile) -> Unit,
    onRevokeShare: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share Note Snapshot", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Friends receive a read-only snapshot of \"${note.title}\". You can revoke access anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (activeShares.isNotEmpty()) {
                    Text("Currently shared with:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    activeShares.forEach { ref ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                ref.recipientDisplayName.ifBlank { ref.recipientUid },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onRevokeShare(ref.recipientUid) }) {
                                Text("Stop sharing", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    HorizontalDivider()
                }
                if (friendProfiles.isEmpty()) {
                    Text("Add friends in Chats to share study notes.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Send / update snapshot:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    friendProfiles.take(12).forEach { friend ->
                        val alreadyShared = activeShares.any { it.recipientUid == friend.userId }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onShareToFriend(friend) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    UserAvatar(name = friend.displayName, avatarKey = friend.avatarUrl, size = 30)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(friend.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Text(
                                    text = if (alreadyShared) "Update" else "Share",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudoraGoalsScreen(
    goals: List<StudyGoal>,
    allLogs: List<StudyLog>,
    subjects: List<StudySubject>,
    topics: List<StudyTopic>,
    notes: List<StudyNote>,
    myProfile: UserProfile?,
    currentUserId: String,
    studoraRepository: StudoraRepository,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) } // 0 = Goals, 1 = Achievements
    var showArchived by remember { mutableStateOf(false) }
    var showGoalEditor by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<StudyGoal?>(null) }

    val goalProgressList = remember(goals, allLogs) {
        StudoraEngine.evaluateGoals(goals, allLogs)
    }
    val visibleGoals = remember(goalProgressList, showArchived) {
        goalProgressList.filter { it.goal.archived == showArchived }
    }
    val achievements = remember(allLogs) {
        StudoraEngine.computeAchievements(allLogs)
    }
    val unlockedCount = remember(achievements) { achievements.count { it.unlocked } }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = StudoraEngine.buildStudyDataExportJson(
                    userId = currentUserId,
                    displayName = myProfile?.displayName ?: "PulseChat User",
                    subjects = subjects,
                    topics = topics,
                    logs = allLogs,
                    notes = notes,
                    goals = goals
                )
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                Toast.makeText(context, "Study backup exported", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Export failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("studora_goals_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("Goals & Badges", fontWeight = FontWeight.Bold) },
                    actions = {
                        TextButton(
                            onClick = {
                                exportLauncher.launch("studora_backup_${StudoraEngine.dateKeyForMillis(System.currentTimeMillis())}.json")
                            },
                            modifier = Modifier.testTag("goals_export_json_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Export JSON", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export")
                        }
                    }
                )
            },
            floatingActionButton = {
                if (tabIndex == 0) {
                    FloatingActionButton(
                        onClick = { showGoalEditor = true },
                        modifier = Modifier.testTag("goals_add_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "New Goal")
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = tabIndex == 0,
                            onClick = { tabIndex = 0 },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("goals_tab_goals"),
                            label = { Text("Goals (${goals.count { !it.archived }})") }
                        )
                        SegmentedButton(
                            selected = tabIndex == 1,
                            onClick = { tabIndex = 1 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("goals_tab_achievements"),
                            label = { Text("Badges ($unlockedCount/12)") }
                        )
                    }

                    if (tabIndex == 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !showArchived,
                                onClick = { showArchived = false },
                                label = { Text("Active") }
                            )
                            FilterChip(
                                selected = showArchived,
                                onClick = { showArchived = true },
                                label = { Text("Archived") },
                                modifier = Modifier.testTag("goals_filter_archived")
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (tabIndex == 0) {
                            if (visibleGoals.isEmpty()) {
                                item {
                                    Text(
                                        text = if (showArchived) "No archived goals." else "No active study goals yet. Tap + to create a daily or weekly target.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 24.dp)
                                    )
                                }
                            } else {
                                items(visibleGoals, key = { it.goal.id }) { gp ->
                                    GoalProgressCard(
                                        progress = gp,
                                        onEdit = { editingGoal = gp.goal },
                                        onToggleArchive = {
                                            scope.launch {
                                                studoraRepository.toggleGoalArchived(gp.goal.id, !gp.goal.archived)
                                            }
                                        },
                                        onDelete = {
                                            scope.launch {
                                                studoraRepository.deleteStudyGoal(gp.goal.id)
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            items(achievements, key = { it.id }) { badge ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (badge.unlocked) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (badge.unlocked) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.EmojiEvents,
                                                contentDescription = null,
                                                tint = if (badge.unlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(badge.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Text(badge.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text(
                                                text = if (badge.unlocked) "Unlocked" else badge.progressLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (badge.unlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { badge.progressFraction },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            strokeCap = StrokeCap.Round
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

    if (showGoalEditor || editingGoal != null) {
        GoalEditorDialog(
            initialGoal = editingGoal,
            subjects = subjects,
            onDismiss = {
                showGoalEditor = false
                editingGoal = null
            },
            onSave = { title, kind, targetMinutes, subjectName ->
                val goalId = editingGoal?.id
                scope.launch {
                    val res = studoraRepository.saveStudyGoal(goalId, title, kind, targetMinutes, subjectName)
                    if (res.isSuccess) {
                        showGoalEditor = false
                        editingGoal = null
                        Toast.makeText(context, "Goal saved", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, res.exceptionOrNull()?.message ?: "Could not save goal", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun GoalProgressCard(
    progress: GoalProgress,
    onEdit: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val goal = progress.goal
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (progress.completed) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(goal.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val meta = buildString {
                        append(StudyGoalKind.fromKey(goal.kind).label)
                        if (goal.subjectName.isNotBlank()) append(" · ${goal.subjectName}")
                    }
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (progress.completed) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Done", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            LinearProgressIndicator(
                progress = { progress.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                strokeCap = StrokeCap.Round
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${progress.completedMinutes} / ${progress.targetMinutes} min",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Row {
                    IconButton(onClick = onToggleArchive) {
                        Icon(
                            imageVector = if (goal.archived) Icons.Default.Unarchive else Icons.Default.Archive,
                            contentDescription = if (goal.archived) "Restore Goal" else "Archive Goal"
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Goal", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalEditorDialog(
    initialGoal: StudyGoal?,
    subjects: List<StudySubject>,
    onDismiss: () -> Unit,
    onSave: (title: String, kind: StudyGoalKind, targetMinutes: Int, subjectName: String) -> Unit
) {
    var title by remember { mutableStateOf(initialGoal?.title ?: "") }
    var kind by remember { mutableStateOf(StudyGoalKind.fromKey(initialGoal?.kind)) }
    var minutesText by remember { mutableStateOf((initialGoal?.targetMinutes ?: 60).toString()) }
    var subjectName by remember { mutableStateOf(initialGoal?.subjectName ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialGoal == null) "Create Study Goal" else "Edit Goal", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudyGoalKind.entries.forEach { entry ->
                        FilterChip(
                            selected = kind == entry,
                            onClick = { kind = entry },
                            label = { Text(entry.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 80) title = it },
                    label = { Text("Goal title (e.g., Daily Deep Work)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_editor_title_input")
                )
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = {
                        Text(if (kind == StudyGoalKind.DAILY) "Target minutes (5–1440)" else "Target minutes (5–10080)")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("goal_editor_minutes_input")
                )
                if (subjects.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = subjectName.isBlank(),
                                onClick = { subjectName = "" },
                                label = { Text("All Subjects") }
                            )
                        }
                        items(subjects.filter { !it.archived }, key = { it.id }) { s ->
                            FilterChip(
                                selected = subjectName == s.name,
                                onClick = { subjectName = s.name },
                                label = { Text(s.name) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val mins = minutesText.toIntOrNull() ?: 60
                    onSave(title, kind, mins, subjectName)
                },
                enabled = title.trim().isNotEmpty(),
                modifier = Modifier.testTag("goal_editor_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
