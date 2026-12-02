package com.example.ui.library

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.PulseAiViewModel
import com.example.data.model.StudyCategory
import com.example.data.model.StudyLog
import com.example.data.model.StudyStatus
import com.example.data.model.StudySubject
import com.example.data.model.UserProfile
import com.example.data.repository.ChatRepository
import com.example.service.StudyTimerController
import com.example.ui.ai.StudyBuddyBottomSheet
import com.example.ui.ai.StudyBuddyLauncherCard
import com.example.ui.chat.UserAvatar
import com.example.ui.profile.AVATAR_PRESETS
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTabContent(
    currentUserId: String,
    friendUids: List<String>,
    studyStatuses: List<StudyStatus>,
    peerProfiles: Map<String, UserProfile> = emptyMap(),
    mySubjects: List<StudySubject>,
    myTodayLogs: List<StudyLog>,
    repository: ChatRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val timerState by StudyTimerController.timerState.collectAsStateWithLifecycle()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val anyStudying = timerState.isRunning || studyStatuses.any { it.studying }
    LaunchedEffect(anyStudying) {
        while (anyStudying) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    var selectedSubjectName by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("study") }
    var timerNote by remember { mutableStateOf("") }
    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var quickLogSubject by remember { mutableStateOf<StudySubject?>(null) }
    var selectedFriendStatus by remember { mutableStateOf<StudyStatus?>(null) }
    var selectedBottomSection by remember { mutableIntStateOf(0) } // 0 = Today's Log, 1 = My Subjects
    var showStudyBuddySheet by remember { mutableStateOf(false) }
    var studyBuddyInitialTab by remember { mutableIntStateOf(0) }

    val aiViewModel: PulseAiViewModel = viewModel(key = "pulse_ai_study_$currentUserId")
    val studyBuddyTurns by aiViewModel.studyBuddyTurns.collectAsStateWithLifecycle()
    val studyBuddyState by aiViewModel.studyBuddyState.collectAsStateWithLifecycle()
    val studyQuizState by aiViewModel.studyQuizState.collectAsStateWithLifecycle()

    LaunchedEffect(mySubjects) {
        if (selectedSubjectName.isBlank() && mySubjects.isNotEmpty()) {
            selectedSubjectName = mySubjects.first().name
            selectedCategory = mySubjects.first().category
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val todayKey = remember { repository.todayDateKey() }
    val friendStatuses = remember(studyStatuses, currentUserId, peerProfiles) {
        studyStatuses
            .filter { it.userId != currentUserId }
            .map { st ->
                val live = peerProfiles[st.userId]
                if (live != null) {
                    st.copy(
                        displayName = live.displayName.ifBlank { st.displayName },
                        username = live.username.ifBlank { st.username },
                        avatarUrl = live.avatarUrl.ifBlank { st.avatarUrl }
                    )
                } else {
                    st
                }
            }
    }
    val activeFriendsCount = remember(friendStatuses) {
        friendStatuses.count { it.studying }
    }

    val myTodayStudySec = remember(myTodayLogs, todayKey) {
        myTodayLogs.filter { it.category == "study" }.sumOf { it.durationSeconds }
    }
    val myTodayOtherSec = remember(myTodayLogs, todayKey) {
        myTodayLogs.filter { it.category != "study" }.sumOf { it.durationSeconds }
    }

    if (selectedFriendStatus != null) {
        FriendLibraryDetailDialog(
            friendStatus = selectedFriendStatus!!,
            repository = repository,
            nowMs = nowMs,
            onDismiss = { selectedFriendStatus = null }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("library_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 1. Editorial Studio Header (calm, candid summary strip)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeFriendsCount > 0) Color(0xFF16A34A)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when (activeFriendsCount) {
                                0 -> "Quiet studio right now"
                                1 -> "1 friend in focus"
                                else -> "$activeFriendsCount friends in focus"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Focus Studio",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "TODAY",
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                        )
                        Text(
                            text = formatDurationCompact(myTodayStudySec + myTodayOtherSec),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // 2. Refined Unified Focus Timer Card
        item {
            val isRunning = timerState.isRunning
            val displayElapsedSec = timerState.currentElapsedSeconds(nowMs)
            val cardBrush = Brush.verticalGradient(
                colors = if (isRunning) {
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.06f)
                    )
                } else {
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                    )
                }
            )

            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (isRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .background(cardBrush, RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val activeBadge = when {
                            timerState.isRunning -> "LIVE IN BACKGROUND"
                            timerState.isActive -> "PAUSED"
                            else -> "READY"
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (timerState.isRunning) Color(0xFF16A34A).copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = activeBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (timerState.isRunning) Color(0xFF16A34A)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        if (!timerState.isActive) {
                            Text(
                                text = "${formatDurationCompact(myTodayStudySec)} study • ${formatDurationCompact(myTodayOtherSec)} active",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = formatHms(displayElapsedSec),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFeatureSettings = "tnum",
                            letterSpacing = 1.5.sp
                        ),
                        fontWeight = FontWeight.Bold,
                        color = if (timerState.isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("library_timer_display")
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    val activeSubtitle = if (timerState.isActive) {
                        "${StudyCategory.fromKey(timerState.category).label} • ${timerState.subjectName}"
                    } else if (selectedSubjectName.isNotBlank()) {
                        "${StudyCategory.fromKey(selectedCategory).label} • $selectedSubjectName"
                    } else {
                        "Pick a subject, fitness, or project"
                    }
                    Text(
                        text = activeSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    if (!timerState.isActive) {
                        val quickPicks = if (mySubjects.isNotEmpty()) {
                            mySubjects
                        } else {
                            listOf(
                                StudySubject(id = "default_math", name = "Math", category = "study"),
                                StudySubject(id = "default_gym", name = "Workout", category = "fitness"),
                                StudySubject(id = "default_proj", name = "My Project", category = "project")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            quickPicks.forEach { subj ->
                                FilterChip(
                                    selected = selectedSubjectName == subj.name && selectedCategory == subj.category,
                                    onClick = {
                                        selectedSubjectName = subj.name
                                        selectedCategory = subj.category
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = categoryIcon(subj.category),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text(subj.name) }
                                )
                            }
                            FilterChip(
                                selected = false,
                                onClick = { showAddSubjectDialog = true },
                                leadingIcon = {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("New") },
                                modifier = Modifier.testTag("library_add_subject_inline")
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = timerNote,
                            onValueChange = { if (it.length <= 120) timerNote = it },
                            placeholder = { Text("Intention for this session (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_timer_note_input")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = {
                                val targetName = selectedSubjectName.ifBlank { "General Study" }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!granted) {
                                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                StudyTimerController.startTimer(
                                    context = context,
                                    subjectName = targetName,
                                    category = selectedCategory,
                                    note = timerNote,
                                    friendUids = friendUids
                                )
                                Toast.makeText(context, "Focus session live", Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("library_start_timer_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start Focus Timer", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (timerState.isRunning) {
                                        StudyTimerController.pauseTimer(context, friendUids)
                                    } else {
                                        StudyTimerController.resumeTimer(context, friendUids)
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("library_pause_resume_button")
                            ) {
                                Icon(
                                    imageVector = if (timerState.isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (timerState.isRunning) "Pause" else "Resume")
                            }

                            Button(
                                onClick = {
                                    StudyTimerController.stopAndSave(context, friendUids)
                                    timerNote = ""
                                    Toast.makeText(context, "Saved to today's log", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp)
                                    .testTag("library_finish_save_button")
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Finish")
                            }

                            IconButton(
                                onClick = { StudyTimerController.discard(context, friendUids) },
                                modifier = Modifier.testTag("library_discard_timer_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Discard Timer", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // 2b. AI Study Buddy Card (Ask Buddy + Notes Photo + Practice Quiz)
        item {
            StudyBuddyLauncherCard(
                selectedSubjectName = selectedSubjectName,
                onOpenTutor = {
                    studyBuddyInitialTab = 0
                    showStudyBuddySheet = true
                },
                onOpenQuiz = {
                    studyBuddyInitialTab = 1
                    showStudyBuddySheet = true
                }
            )
        }

        // 3. Candid Friends Row (horizontal cards instead of cluttered stacked banners)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Friends Desk",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (friendStatuses.isNotEmpty()) {
                        Text(
                            text = "Tap a friend for today's breakdown",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (friendStatuses.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.School, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "When friends start a timer or log subjects, they appear candidly right here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(friendStatuses, key = { it.userId }) { status ->
                            CandidFriendTile(
                                status = status,
                                nowMs = nowMs,
                                todayKey = todayKey,
                                onClick = { selectedFriendStatus = status }
                            )
                        }
                    }
                }
            }
        }

        // 4. Clean 2-Segment Toggle: Today's Log vs My Subjects (zero scroll bloat!)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                        SegmentedButton(
                            selected = selectedBottomSection == 0,
                            onClick = { selectedBottomSection = 0 },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            label = { Text("Today's Log (${myTodayLogs.size})", maxLines = 1) }
                        )
                        SegmentedButton(
                            selected = selectedBottomSection == 1,
                            onClick = { selectedBottomSection = 1 },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            label = { Text("Subjects (${mySubjects.size})", maxLines = 1) }
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = { showAddSubjectDialog = true },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
                            .testTag("library_add_custom_item_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New Subject or Activity",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        if (selectedBottomSection == 0) {
            if (myTodayLogs.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No completed sessions logged yet today. Start the focus timer above or switch to Subjects to quick-log.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(myTodayLogs, key = { it.id }) { log ->
                    StudyLogRow(log = log)
                }
            }
        } else {
            if (mySubjects.isEmpty()) {
                item {
                    OutlinedButton(
                        onClick = { showAddSubjectDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add Math, Fitness, or a Project")
                    }
                }
            } else {
                items(mySubjects, key = { it.id }) { subject ->
                    SubjectManageCard(
                        subject = subject,
                        onStartTimer = {
                            selectedSubjectName = subject.name
                            selectedCategory = subject.category
                            StudyTimerController.startTimer(
                                context = context,
                                subjectName = subject.name,
                                category = subject.category,
                                note = timerNote,
                                friendUids = friendUids
                            )
                            Toast.makeText(context, "Started ${subject.name} timer", Toast.LENGTH_SHORT).show()
                        },
                        onQuickLog = { quickLogSubject = subject },
                        onDelete = {
                            scope.launch {
                                repository.deleteStudySubject(subject.id)
                            }
                        }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(48.dp)) }
    }

    if (showAddSubjectDialog) {
        AddSubjectDialog(
            onDismiss = { showAddSubjectDialog = false },
            onSave = { name, category, colorKey ->
                scope.launch {
                    val res = repository.addStudySubject(name = name, category = category, colorKey = colorKey)
                    if (res.isSuccess) {
                        selectedSubjectName = name
                        selectedCategory = category
                        showAddSubjectDialog = false
                    } else {
                        Toast.makeText(context, res.exceptionOrNull()?.message ?: "Could not add item", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (quickLogSubject != null) {
        val subj = quickLogSubject!!
        QuickLogDialog(
            subject = subj,
            onDismiss = { quickLogSubject = null },
            onSave = { minutes, note ->
                scope.launch {
                    val res = repository.logCompletedStudySession(
                        subjectName = subj.name,
                        category = subj.category,
                        note = note,
                        durationSeconds = (minutes * 60L).coerceAtLeast(60L),
                        friendUids = friendUids
                    )
                    if (res.isSuccess) {
                        Toast.makeText(context, "Logged $minutes min of ${subj.name}", Toast.LENGTH_SHORT).show()
                        quickLogSubject = null
                    } else {
                        Toast.makeText(context, res.exceptionOrNull()?.message ?: "Failed to log activity", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showStudyBuddySheet) {
        val activeSubject = if (timerState.isActive) timerState.subjectName else selectedSubjectName
        val activeCategory = if (timerState.isActive) timerState.category else selectedCategory
        StudyBuddyBottomSheet(
            initialTab = studyBuddyInitialTab,
            subjectName = activeSubject,
            category = activeCategory,
            turns = studyBuddyTurns,
            tutorState = studyBuddyState,
            quizState = studyQuizState,
            onAskBuddy = { question, bmp ->
                aiViewModel.askStudyBuddy(
                    question = question,
                    subjectName = activeSubject,
                    category = activeCategory,
                    noteBitmap = bmp
                )
            },
            onClearTutorChat = { aiViewModel.clearStudyBuddyChat() },
            onGenerateQuiz = { focusTopic ->
                aiViewModel.generateStudyQuiz(
                    subjectName = activeSubject,
                    focusTopic = focusTopic
                )
            },
            onDismiss = { showStudyBuddySheet = false }
        )
    }
}

@Composable
private fun CandidFriendTile(
    status: StudyStatus,
    nowMs: Long,
    todayKey: String,
    onClick: () -> Unit
) {
    val isToday = status.todayDateKey == todayKey
    val totalTodaySec = if (isToday) (status.todayStudySeconds + status.todayActivitySeconds) else 0L

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (status.studying) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("friend_library_card_${status.userId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                UserAvatar(name = status.displayName, avatarKey = status.avatarUrl, size = 50)
                if (status.studying) {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF16A34A))
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = status.displayName.ifBlank { "@${status.username}" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(2.dp))

            if (status.studying && status.sessionStartedAtMs > 0L) {
                val elapsed = ((nowMs - status.sessionStartedAtMs) / 1000L).coerceAtLeast(0L)
                Text(
                    text = status.currentSubject.ifBlank { "Studying" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatHms(elapsed),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = Color(0xFF16A34A),
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = if (totalTodaySec > 0L) "${formatDurationCompact(totalTodaySec)} today" else "Idle today",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendLibraryDetailDialog(
    friendStatus: StudyStatus,
    repository: ChatRepository,
    nowMs: Long,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }

    val logs by remember(friendStatus.userId) {
        repository.observeStudyLogsForUser(friendStatus.userId)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val subjectTotals = remember(logs) {
        logs.groupBy { it.subjectName to it.category }
            .map { (key, entries) ->
                Triple(key.first, key.second, entries.sumOf { it.durationSeconds })
            }
            .sortedByDescending { it.third }
    }

    val totalStudySec = remember(logs) {
        logs.filter { it.category == "study" }.sumOf { it.durationSeconds }
    }
    val totalActivitySec = remember(logs) {
        logs.filter { it.category != "study" }.sumOf { it.durationSeconds }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("friend_library_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            UserAvatar(name = friendStatus.displayName, avatarKey = friendStatus.avatarUrl, size = 36)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(friendStatus.displayName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                if (friendStatus.username.isNotBlank()) {
                                    Text("@${friendStatus.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (friendStatus.studying) {
                    item {
                        val elapsed = if (friendStatus.sessionStartedAtMs > 0L) {
                            ((nowMs - friendStatus.sessionStartedAtMs) / 1000L).coerceAtLeast(0L)
                        } else 0L
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(
                                    text = "IN SESSION • ${formatHms(elapsed)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${StudyCategory.fromKey(friendStatus.currentCategory).label}: ${friendStatus.currentSubject}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (friendStatus.currentNote.isNotBlank()) {
                                    Text(
                                        text = friendStatus.currentNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SummaryStatBox(
                            title = "Study Today",
                            value = formatDurationCompact(totalStudySec),
                            icon = Icons.Default.School,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryStatBox(
                            title = "Fitness & Projects",
                            value = formatDurationCompact(totalActivitySec),
                            icon = Icons.Default.FitnessCenter,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    Text(
                        text = "Subjects & Activities",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (subjectTotals.isEmpty()) {
                    item {
                        Text(
                            text = "No completed sessions logged yet today.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(subjectTotals) { (subjName, cat, sec) ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(categoryIcon(cat), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(subjName, fontWeight = FontWeight.SemiBold)
                                        Text(StudyCategory.fromKey(cat).label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(
                                    text = formatDurationCompact(sec),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Today's Session Timeline",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(logs, key = { it.id }) { log ->
                    StudyLogRow(log = log)
                }
            }
        }
    }
}

@Composable
private fun SummaryStatBox(
    title: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SubjectManageCard(
    subject: StudySubject,
    onStartTimer: () -> Unit,
    onQuickLog: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = AVATAR_PRESETS.find { it.first == "avatar_${subject.colorKey}" }?.second
        ?: MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(categoryIcon(subject.category), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(subject.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                Text(StudyCategory.fromKey(subject.category).label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onQuickLog) {
                Text("+ Log")
            }
            IconButton(onClick = onStartTimer) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Start Timer", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun StudyLogRow(log: StudyLog) {
    val timeStr = remember(log.createdAt) {
        log.createdAt?.let { SimpleDateFormat("h:mm a", Locale.getDefault()).format(it.toDate()) } ?: ""
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(categoryIcon(log.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(log.subjectName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                if (log.note.isNotBlank()) {
                    Text(log.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (timeStr.isNotBlank()) {
                    Text(timeStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
            Text(
                text = formatDurationCompact(log.durationSeconds),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    }
}

@Composable
private fun AddSubjectDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, category: String, colorKey: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("study") }
    var colorKey by remember { mutableStateOf("emerald") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Subject, Fitness or Project", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudyCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat.key,
                            onClick = { category = cat.key },
                            label = { Text(cat.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = {
                        Text(
                            when (category) {
                                "fitness" -> "Fitness activity (e.g., Gym, Running)"
                                "project" -> "Project name (e.g., Robotics App)"
                                else -> "Subject name (e.g., Math, Physics)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_subject_name_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("emerald", "blue", "purple", "amber", "rose", "teal").forEach { key ->
                        val color = AVATAR_PRESETS.find { it.first == "avatar_$key" }?.second ?: Color.Gray
                        val selected = colorKey == key
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(color)
                                .clickable { colorKey = key },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                if (error != null) {
                    Text(error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = name.trim()
                    if (clean.isEmpty()) {
                        error = "Please enter a name."
                        return@Button
                    }
                    onSave(clean, category, colorKey)
                },
                modifier = Modifier.testTag("confirm_add_subject_button")
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun QuickLogDialog(
    subject: StudySubject,
    onDismiss: () -> Unit,
    onSave: (minutes: Int, note: String) -> Unit
) {
    var minutesText by remember { mutableStateOf("30") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log ${subject.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60).forEach { mins ->
                        FilterChip(
                            selected = minutesText == mins.toString(),
                            onClick = { minutesText = mins.toString() },
                            label = { Text("${mins}m") }
                        )
                    }
                }
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Duration (minutes)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 200) note = it },
                    label = { Text("What did you accomplish?") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val mins = minutesText.toIntOrNull()?.coerceIn(1, 1440) ?: 30
                    onSave(mins, note)
                }
            ) {
                Text("Save Log")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun categoryIcon(category: String): ImageVector = when (category) {
    "fitness" -> Icons.Default.FitnessCenter
    "project" -> Icons.Default.Code
    else -> Icons.Default.School
}

fun formatHms(totalSeconds: Long): String {
    val sec = totalSeconds.coerceAtLeast(0L)
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return String.format(Locale.getDefault(), "%02d:%02d:%02d", h, m, s)
}

fun formatDurationCompact(totalSeconds: Long): String {
    val sec = totalSeconds.coerceAtLeast(0L)
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        m > 0 -> "${m}m"
        sec > 0 -> "${sec}s"
        else -> "0m"
    }
}
