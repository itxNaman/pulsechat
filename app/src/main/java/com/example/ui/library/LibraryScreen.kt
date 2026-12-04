package com.example.ui.library

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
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
import coil.compose.AsyncImage
import com.example.data.model.PomodoroConfig
import com.example.data.model.StudyCategory
import com.example.data.model.StudyLog
import com.example.data.model.StudyPrivacySettings
import com.example.data.model.StudyStatus
import com.example.data.model.StudySubject
import com.example.data.model.StudyTimerMode
import com.example.data.model.StudyTopic
import com.example.data.model.UserProfile
import com.example.data.music.SpotifyItem
import com.example.data.music.SpotifyNowPlaying
import com.example.data.music.SpotifyService
import com.example.data.prefs.AppPreferences
import com.example.data.repository.ChatRepository
import com.example.data.repository.StudoraRepository
import com.example.service.StudyTimerController
import com.example.ui.chat.UserAvatar
import com.example.ui.components.BreathingFocusAura
import com.example.ui.components.BreathingPulseDot
import com.example.ui.components.rememberAmbientHaptic
import com.example.ui.profile.AVATAR_PRESETS
import com.example.ui.theme.LocalAmbientUiSettings
import com.example.ui.theme.ambientCircadianBackdrop
import com.example.util.FocusSoundscape
import com.example.util.FocusSoundscapePlayer
import com.example.util.StudoraEngine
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
    preferences: AppPreferences? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appPrefs = preferences ?: remember(context) { AppPreferences(context) }
    val studoraRepository = remember(repository) { StudoraRepository(repository.firestoreDb()) }
    val settingsState by appPrefs.settings.collectAsStateWithLifecycle()
    val soundscapeState by FocusSoundscapePlayer.state.collectAsStateWithLifecycle()
    val ambientUi = LocalAmbientUiSettings.current
    val performHaptic = rememberAmbientHaptic()

    val timerState by StudyTimerController.timerState.collectAsStateWithLifecycle()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val allMyLogsStream by remember(currentUserId) {
        studoraRepository.observeAllMyStudyLogs()
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val effectiveAllLogs = remember(allMyLogsStream, myTodayLogs) {
        if (allMyLogsStream.isNotEmpty()) allMyLogsStream else myTodayLogs
    }
    val myTopics by remember(currentUserId) {
        studoraRepository.observeMyTopics()
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val myNotes by remember(currentUserId) {
        studoraRepository.observeMyNotes()
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val sharedWithMeNotes by remember(currentUserId) {
        studoraRepository.observeSharedWithMeNotes()
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val noteShareRefs by remember(currentUserId) {
        studoraRepository.observeNoteShareRefs()
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val myGoals by remember(currentUserId) {
        studoraRepository.observeMyGoals()
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val myRooms by remember(currentUserId) {
        studoraRepository.observeMyStudyRooms()
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val studyPrivacy by remember(currentUserId) {
        studoraRepository.observeStudyPrivacy()
    }.collectAsStateWithLifecycle(initialValue = StudyPrivacySettings(userId = currentUserId))
    val leaderboardProfiles by remember(currentUserId) {
        studoraRepository.observeFriendsLeaderboard()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val friendProfiles = remember(friendUids, peerProfiles) {
        friendUids.mapNotNull { peerProfiles[it] }
    }
    val myProfile = peerProfiles[currentUserId]

    val (currentStreakDays, _) = remember(effectiveAllLogs) {
        StudoraEngine.computeStreaks(effectiveAllLogs)
    }

    val anyStudying = timerState.isRunning || studyStatuses.any { it.studying }
    LaunchedEffect(anyStudying) {
        while (anyStudying) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    // Auto-complete Countdown or Pomodoro session when target expires while active
    LaunchedEffect(timerState.isActive, timerState.isRunning, nowMs) {
        if (timerState.isActive && timerState.isRunning) {
            val reachedCountdown = timerState.timerMode == StudyTimerMode.COUNTDOWN &&
                timerState.currentDisplaySeconds(nowMs) <= 0L
            val reachedPomodoro = timerState.timerMode == StudyTimerMode.POMODORO &&
                timerState.currentPomodoroSnapshot(nowMs)?.isFinished == true
            if (reachedCountdown || reachedPomodoro) {
                StudyTimerController.stopAndSave(context, friendUids)
                FocusSoundscapePlayer.pause()
                Toast.makeText(
                    context,
                    if (reachedPomodoro) "Pomodoro complete! Focus time saved." else "Countdown complete! Focus session saved.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    LaunchedEffect(studyPrivacy.leaderboardOptIn, effectiveAllLogs.size, friendUids.size) {
        if (studyPrivacy.leaderboardOptIn && repository.currentUserId() != null) {
            studoraRepository.syncLeaderboardSummary(
                optedIn = true,
                myProfile = myProfile,
                allLogs = effectiveAllLogs,
                friendUids = friendUids
            )
        }
    }

    var selectedSubjectName by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("study") }
    var selectedTopicName by remember { mutableStateOf("") }
    var selectedTimerMode by remember { mutableStateOf(StudyTimerMode.STOPWATCH) }
    var countdownMinutes by remember { mutableIntStateOf(25) }
    var showCustomCountdownDialog by remember { mutableStateOf(false) }
    var pomodoroConfig by remember { mutableStateOf(PomodoroConfig()) }
    var showPomodoroConfigDialog by remember { mutableStateOf(false) }
    var timerNote by remember { mutableStateOf("") }
    var timerChapter by remember { mutableStateOf("") }
    var timerObjective by remember { mutableStateOf("") }
    var showIntentionEditor by remember { mutableStateOf(false) }
    var showSubjectSheet by remember { mutableStateOf(false) }
    var showLogsAndSubjectsSheet by remember { mutableStateOf(false) }
    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var showArchivedSubjects by remember { mutableStateOf(false) }
    var topicManageSubject by remember { mutableStateOf<StudySubject?>(null) }
    var quickLogSubject by remember { mutableStateOf<StudySubject?>(null) }
    var selectedFriendStatus by remember { mutableStateOf<StudyStatus?>(null) }
    var sheetSegmentIndex by remember { mutableIntStateOf(0) } // 0 = Today's Log, 1 = Subjects
    var activeSubScreen by remember { mutableStateOf<StudoraSubScreen?>(null) }
    val libraryListState = rememberLazyListState()

    // Spotify state (live API data only — no mock data)
    var spotifyNowPlaying by remember { mutableStateOf<SpotifyNowPlaying?>(null) }
    var spotifyPlaylists by remember { mutableStateOf<List<SpotifyItem>>(emptyList()) }
    var isSpotifyLoading by remember { mutableStateOf(false) }
    var spotifyStatusError by remember { mutableStateOf<String?>(null) }
    var showSpotifyPasteDialog by remember { mutableStateOf(false) }
    var showSpotifyConnectSheet by remember { mutableStateOf(false) }

    LaunchedEffect(settingsState.spotifyAccessToken) {
        if (settingsState.isSpotifyConnected) {
            isSpotifyLoading = true
            spotifyStatusError = null
            spotifyNowPlaying = SpotifyService.fetchCurrentlyPlaying(appPrefs)
            SpotifyService.fetchUserPlaylists(appPrefs)
                .onSuccess { spotifyPlaylists = it }
                .onFailure { spotifyStatusError = it.message }
            isSpotifyLoading = false
        } else {
            spotifyNowPlaying = null
            spotifyPlaylists = emptyList()
            spotifyStatusError = null
        }
    }

    val activeSubjects = remember(mySubjects) {
        mySubjects.filter { !it.archived }
    }

    LaunchedEffect(activeSubjects) {
        if (selectedSubjectName.isBlank() && activeSubjects.isNotEmpty()) {
            selectedSubjectName = activeSubjects.first().name
            selectedCategory = activeSubjects.first().category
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
    val myTotalTodaySec = myTodayStudySec + myTodayOtherSec

    if (selectedFriendStatus != null) {
        FriendLibraryDetailDialog(
            friendStatus = selectedFriendStatus!!,
            repository = repository,
            nowMs = nowMs,
            onDismiss = { selectedFriendStatus = null }
        )
        return
    }

    val effectiveSubjects = remember(activeSubjects) {
        if (activeSubjects.isNotEmpty()) activeSubjects
        else listOf(
            StudySubject(id = "default_math", name = "Math", category = "study"),
            StudySubject(id = "default_gym", name = "Workout", category = "fitness"),
            StudySubject(id = "default_proj", name = "Deep Project", category = "project")
        )
    }

    val currentSubjectLabel = when {
        timerState.isActive -> timerState.subjectName.ifBlank { "Focus Session" }
        selectedSubjectName.isNotBlank() -> selectedSubjectName
        else -> "General Study"
    }
    val currentCategoryKey = if (timerState.isActive) timerState.category else selectedCategory

    // Sub-screen navigation host (History, Analytics, Notes, Rooms, Goals, Leaderboard)
    when (activeSubScreen) {
        StudoraSubScreen.HISTORY -> {
            StudoraHistoryScreen(
                allLogs = effectiveAllLogs,
                subjects = mySubjects,
                studoraRepository = studoraRepository,
                onBack = { activeSubScreen = null }
            )
            return
        }
        StudoraSubScreen.ANALYTICS -> {
            StudoraAnalyticsScreen(
                allLogs = effectiveAllLogs,
                onBack = { activeSubScreen = null }
            )
            return
        }
        StudoraSubScreen.NOTES -> {
            StudoraNotesScreen(
                myNotes = myNotes,
                sharedWithMeNotes = sharedWithMeNotes,
                noteShareRefs = noteShareRefs,
                subjects = mySubjects,
                myProfile = myProfile,
                friendProfiles = friendProfiles,
                studoraRepository = studoraRepository,
                onBack = { activeSubScreen = null }
            )
            return
        }
        StudoraSubScreen.ROOMS -> {
            StudoraRoomsScreen(
                rooms = myRooms,
                currentUserId = currentUserId,
                myProfile = myProfile,
                currentSubjectName = currentSubjectLabel,
                friendProfiles = friendProfiles,
                studoraRepository = studoraRepository,
                onBack = { activeSubScreen = null }
            )
            return
        }
        StudoraSubScreen.GOALS -> {
            StudoraGoalsScreen(
                goals = myGoals,
                allLogs = effectiveAllLogs,
                subjects = mySubjects,
                topics = myTopics,
                notes = myNotes,
                myProfile = myProfile,
                currentUserId = currentUserId,
                studoraRepository = studoraRepository,
                onBack = { activeSubScreen = null }
            )
            return
        }
        StudoraSubScreen.LEADERBOARD -> {
            StudoraLeaderboardScreen(
                leaderboardProfiles = leaderboardProfiles,
                privacySettings = studyPrivacy,
                currentUserId = currentUserId,
                myProfile = myProfile,
                allLogs = effectiveAllLogs,
                friendUids = friendUids,
                studoraRepository = studoraRepository,
                onBack = { activeSubScreen = null }
            )
            return
        }
        null -> Unit
    }

    LazyColumn(
        state = libraryListState,
        modifier = modifier
            .fillMaxSize()
            .ambientCircadianBackdrop(
                mood = ambientUi.circadianMood,
                intensity = 1.05f,
                centerYFraction = 0.16f
            )
            .testTag("library_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Calm Studio Top Strip (clean title + circadian badge + clickable Today pill)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Focus Studio",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BreathingPulseDot(
                            color = if (activeFriendsCount > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                            },
                            isPulsing = activeFriendsCount > 0,
                            dotSize = 7.dp,
                            testTag = "library_friends_focusing_pulse"
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = when (activeFriendsCount) {
                                0 -> "Quiet studio right now"
                                1 -> "1 friend focusing now"
                                else -> "$activeFriendsCount friends focusing now"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (ambientUi.circadianMood != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val mood = ambientUi.circadianMood
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = mood.primaryGlow.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, mood.primaryGlow.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    appPrefs.setCircadianMode(settingsState.circadianMode.next())
                                }
                                .testTag("library_circadian_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BreathingPulseDot(
                                    color = mood.primaryGlow,
                                    isPulsing = true,
                                    dotSize = 7.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${mood.phase.label} · Tap to shift",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mood.primaryGlow,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.80f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            performHaptic(HapticFeedbackType.TextHandleMove)
                            sheetSegmentIndex = 0
                            showLogsAndSubjectsSheet = true
                        }
                        .testTag("library_today_summary_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = formatDurationCompact(myTotalTodaySec),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 2. Centered Airy Focus Stage (Stopwatch / Countdown / Pomodoro + Subject/Topic + CTA)
        item {
            val isRunning = timerState.isRunning
            val activePomo = if (timerState.isActive) timerState.currentPomodoroSnapshot(nowMs) else null
            val displaySeconds = if (timerState.isActive) {
                timerState.currentDisplaySeconds(nowMs)
            } else {
                when (selectedTimerMode) {
                    StudyTimerMode.STOPWATCH -> 0L
                    StudyTimerMode.COUNTDOWN -> countdownMinutes * 60L
                    StudyTimerMode.POMODORO -> pomodoroConfig.focusMinutes * 60L
                }
            }
            val heroPrimary = ambientUi.circadianMood?.primaryGlow ?: MaterialTheme.colorScheme.primary
            val heroSecondary = ambientUi.circadianMood?.secondaryGlow ?: MaterialTheme.colorScheme.secondary
            val heroBrush = Brush.verticalGradient(
                colors = if (isRunning) {
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        heroPrimary.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.78f)
                    )
                } else {
                    listOf(
                        heroPrimary.copy(alpha = if (ambientUi.circadianMood != null) 0.20f else 0f),
                        heroSecondary.copy(alpha = if (ambientUi.circadianMood != null) 0.11f else 0f),
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.76f)
                    )
                }
            )

            val subjectTopics = remember(myTopics, currentSubjectLabel) {
                myTopics.filter { !it.archived && it.subjectName.equals(currentSubjectLabel, ignoreCase = true) }
            }

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        isRunning -> heroPrimary.copy(alpha = 0.72f)
                        ambientUi.circadianMood != null -> heroPrimary.copy(alpha = 0.42f)
                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(heroBrush, RoundedCornerShape(28.dp))
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    BreathingFocusAura(
                        isRunning = isRunning,
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryColor = heroSecondary,
                        modifier = Modifier.matchParentSize()
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (!timerState.isActive) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                StudyTimerMode.entries.forEachIndexed { idx, mode ->
                                    SegmentedButton(
                                        selected = selectedTimerMode == mode,
                                        onClick = {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            selectedTimerMode = mode
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(idx, StudyTimerMode.entries.size),
                                        modifier = Modifier.testTag("timer_mode_${mode.key}"),
                                        label = { Text(mode.label, maxLines = 1) }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        } else if (activePomo != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (activePomo.isBreak) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                },
                                modifier = Modifier.testTag("pomodoro_active_phase_badge")
                            ) {
                                Text(
                                    text = "${activePomo.phase.label} · Round ${activePomo.roundIndex}/${activePomo.totalRounds}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        // Single interactive Subject Selector Pill
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(enabled = !timerState.isActive) { showSubjectSheet = true }
                                .testTag("library_subject_selector_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = categoryIcon(currentCategoryKey),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = buildString {
                                        append(currentSubjectLabel)
                                        val topic = if (timerState.isActive) timerState.topicName else selectedTopicName
                                        if (topic.isNotBlank()) append(" · $topic")
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!timerState.isActive) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Choose subject",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (!timerState.isActive && subjectTopics.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedTopicName.isBlank(),
                                        onClick = { selectedTopicName = "" },
                                        label = { Text("Any topic") }
                                    )
                                }
                                items(subjectTopics, key = { it.id }) { topic ->
                                    FilterChip(
                                        selected = selectedTopicName == topic.name,
                                        onClick = {
                                            selectedTopicName = if (selectedTopicName == topic.name) "" else topic.name
                                        },
                                        label = { Text(topic.name) }
                                    )
                                }
                            }
                        }

                        if (!timerState.isActive && selectedTimerMode == StudyTimerMode.COUNTDOWN) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf(15, 25, 45, 60)) { mins ->
                                    FilterChip(
                                        selected = countdownMinutes == mins,
                                        onClick = { countdownMinutes = mins },
                                        label = { Text("${mins}m") },
                                        modifier = Modifier.testTag("countdown_preset_$mins")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = countdownMinutes !in listOf(15, 25, 45, 60),
                                        onClick = { showCustomCountdownDialog = true },
                                        label = {
                                            Text(
                                                if (countdownMinutes !in listOf(15, 25, 45, 60)) "${countdownMinutes}m" else "Custom"
                                            )
                                        },
                                        modifier = Modifier.testTag("countdown_custom_button")
                                    )
                                }
                            }
                        } else if (!timerState.isActive && selectedTimerMode == StudyTimerMode.POMODORO) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showPomodoroConfigDialog = true }
                                    .testTag("pomodoro_config_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val summaryText = if (pomodoroConfig.noBreaks) {
                                        "${pomodoroConfig.focusMinutes}m focus · ${pomodoroConfig.rounds} rounds · No breaks"
                                    } else {
                                        "${pomodoroConfig.focusMinutes}m / ${pomodoroConfig.shortBreakMinutes}m / ${pomodoroConfig.longBreakMinutes}m · ${pomodoroConfig.rounds}r"
                                    }
                                    Text(summaryText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = formatHms(displaySeconds),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontFeatureSettings = "tnum",
                                letterSpacing = 2.sp
                            ),
                            fontWeight = FontWeight.Bold,
                            color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("library_timer_display")
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        if (!timerState.isActive) {
                            if (showIntentionEditor) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = timerNote,
                                        onValueChange = { if (it.length <= 100) timerNote = it },
                                        placeholder = { Text("Intention for this session...") },
                                        singleLine = true,
                                        trailingIcon = {
                                            IconButton(onClick = { showIntentionEditor = false }) {
                                                Icon(Icons.Default.Check, contentDescription = "Done")
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("library_timer_note_input")
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = timerChapter,
                                            onValueChange = { if (it.length <= 80) timerChapter = it },
                                            placeholder = { Text("Chapter (optional)") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("library_timer_chapter_input")
                                        )
                                        OutlinedTextField(
                                            value = timerObjective,
                                            onValueChange = { if (it.length <= 100) timerObjective = it },
                                            placeholder = { Text("Objective") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("library_timer_objective_input")
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { showIntentionEditor = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.EditNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val preview = listOf(timerNote, timerChapter, timerObjective)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · ")
                                    Text(
                                        text = preview.ifBlank { "Add chapter, objective or intention" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (preview.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            val activeMeta = listOf(timerState.chapter, timerState.objective, timerState.note)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            Text(
                                text = when {
                                    activeMeta.isNotBlank() -> activeMeta
                                    timerState.isRunning -> "Session active in background"
                                    else -> "Paused"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        if (!timerState.isActive) {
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
                                        friendUids = friendUids,
                                        mode = selectedTimerMode,
                                        topicName = selectedTopicName,
                                        chapter = timerChapter,
                                        objective = timerObjective,
                                        targetSeconds = countdownMinutes * 60L,
                                        pomodoroConfig = pomodoroConfig
                                    )
                                    performHaptic(HapticFeedbackType.LongPress)
                                    FocusSoundscapePlayer.syncWithTimer(
                                        isTimerRunning = true,
                                        preferredSoundscape = settingsState.focusSoundscape,
                                        volume = settingsState.focusSoundscapeVolume
                                    )
                                    Toast.makeText(context, "Focus session live", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("library_start_timer_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Start Focus", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (activePomo?.isBreak == true && timerState.isRunning) {
                                    FilledTonalButton(
                                        onClick = {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            StudyTimerController.skipBreak(context, friendUids)
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .testTag("library_skip_break_button")
                                    ) {
                                        Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Skip Break")
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            if (timerState.isRunning) {
                                                StudyTimerController.pauseTimer(context, friendUids)
                                                FocusSoundscapePlayer.pause()
                                            } else {
                                                StudyTimerController.resumeTimer(context, friendUids)
                                                FocusSoundscapePlayer.syncWithTimer(
                                                    isTimerRunning = true,
                                                    preferredSoundscape = settingsState.focusSoundscape,
                                                    volume = settingsState.focusSoundscapeVolume
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(50.dp)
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
                                            performHaptic(HapticFeedbackType.LongPress)
                                            StudyTimerController.stopAndSave(context, friendUids)
                                            FocusSoundscapePlayer.pause()
                                            timerNote = ""
                                            timerChapter = ""
                                            timerObjective = ""
                                            showIntentionEditor = false
                                            Toast.makeText(context, "Session saved", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .weight(1.25f)
                                            .height(50.dp)
                                            .testTag("library_finish_save_button")
                                    ) {
                                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Finish")
                                    }

                                    IconButton(
                                        onClick = {
                                            performHaptic(HapticFeedbackType.TextHandleMove)
                                            StudyTimerController.discard(context, friendUids)
                                            FocusSoundscapePlayer.pause()
                                        },
                                        modifier = Modifier.testTag("library_discard_timer_button")
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Discard Timer",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2a. Studora Suite Hub (History, Analytics, Notes, Rooms, Goals & Badges, Leaderboard)
        item {
            StudoraSuiteHubCard(
                sessionsCount = effectiveAllLogs.size,
                streakDays = currentStreakDays,
                notesCount = myNotes.size + sharedWithMeNotes.size,
                roomsCount = myRooms.size,
                activeGoalsCount = myGoals.count { !it.archived },
                leaderboardJoined = studyPrivacy.leaderboardOptIn,
                onNavigate = { activeSubScreen = it }
            )
        }

        // 2b. Offline Procedural Focus Soundscapes
        item {
            FocusSoundscapeCard(
                selectedSoundscape = settingsState.focusSoundscape,
                isPlaying = soundscapeState.isPlaying,
                volume = settingsState.focusSoundscapeVolume,
                onSelectSoundscape = { mode ->
                    performHaptic(HapticFeedbackType.TextHandleMove)
                    if (mode == FocusSoundscape.OFF) {
                        appPrefs.setFocusSoundscape(FocusSoundscape.OFF)
                        FocusSoundscapePlayer.stop()
                    } else if (settingsState.focusSoundscape == mode) {
                        if (soundscapeState.isPlaying) {
                            FocusSoundscapePlayer.pause()
                        } else {
                            FocusSoundscapePlayer.selectSoundscape(
                                soundscape = mode,
                                volume = settingsState.focusSoundscapeVolume,
                                playImmediately = true
                            )
                        }
                    } else {
                        appPrefs.setFocusSoundscape(mode)
                        FocusSoundscapePlayer.selectSoundscape(
                            soundscape = mode,
                            volume = settingsState.focusSoundscapeVolume,
                            playImmediately = true
                        )
                    }
                },
                onVolumeChange = { newVol ->
                    appPrefs.setFocusSoundscapeVolume(newVol)
                    FocusSoundscapePlayer.setVolume(newVol)
                }
            )
        }

        // 2c. Spotify Focus Integration (OAuth PKCE playlists/playback + zero-config link pinning)
        item {
            SpotifyFocusCard(
                isConnected = settingsState.isSpotifyConnected,
                displayName = settingsState.spotifyDisplayName,
                nowPlaying = spotifyNowPlaying,
                playlists = spotifyPlaylists,
                pinnedItems = settingsState.pinnedSpotifyItems,
                isLoading = isSpotifyLoading,
                statusError = spotifyStatusError,
                onOpenPasteLink = { showSpotifyPasteDialog = true },
                onOpenConnectSheet = { showSpotifyConnectSheet = true },
                onRefresh = {
                    scope.launch {
                        isSpotifyLoading = true
                        spotifyStatusError = null
                        spotifyNowPlaying = SpotifyService.fetchCurrentlyPlaying(appPrefs)
                        SpotifyService.fetchUserPlaylists(appPrefs)
                            .onSuccess { spotifyPlaylists = it }
                            .onFailure { spotifyStatusError = it.message }
                        isSpotifyLoading = false
                    }
                },
                onPlaybackCommand = { action ->
                    scope.launch {
                        SpotifyService.sendPlaybackCommand(appPrefs, action)
                            .onSuccess {
                                delay(350L)
                                spotifyNowPlaying = SpotifyService.fetchCurrentlyPlaying(appPrefs)
                            }
                            .onFailure { err ->
                                Toast.makeText(context, err.message ?: "Spotify command unavailable.", Toast.LENGTH_SHORT).show()
                            }
                    }
                },
                onOpenItem = { item ->
                    SpotifyService.openInSpotify(context, item.uri, item.webUrl)
                },
                onRemovePinnedItem = { uri ->
                    appPrefs.removePinnedSpotifyItem(uri)
                }
            )
        }

        // 3. Calm Studio Journal & Focus Topics Bar
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.EditNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Studio Journal & Topics",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatDurationCompact(myTotalTodaySec),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                sheetSegmentIndex = 0
                                showLogsAndSubjectsSheet = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("library_manage_sheet_button")
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Logs (${myTodayLogs.size})")
                        }
                        OutlinedButton(
                            onClick = {
                                sheetSegmentIndex = 1
                                showLogsAndSubjectsSheet = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("library_manage_subjects_button")
                        ) {
                            Icon(Icons.Default.School, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Topics (${mySubjects.size})")
                        }
                    }
                }
            }
        }

        // 4. Compact Friends Desk (shows serene compact tiles only when friends exist)
        if (friendStatuses.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Studying With You",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    // Subject Selector Sheet (clean picker + quick-add)
    if (showSubjectSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSubjectSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Choose Focus Topic",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = {
                            showSubjectSheet = false
                            showAddSubjectDialog = true
                        },
                        modifier = Modifier.testTag("library_add_subject_inline")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New")
                    }
                }

                effectiveSubjects.forEach { subj ->
                    val isSelected = selectedSubjectName == subj.name && selectedCategory == subj.category
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = if (isSelected) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                selectedSubjectName = subj.name
                                selectedCategory = subj.category
                                showSubjectSheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = categoryIcon(subj.category),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(subj.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    StudyCategory.fromKey(subj.category).label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    // Today's Logs & Subjects Management Sheet (keeps main canvas clutter-free!)
    if (showLogsAndSubjectsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLogsAndSubjectsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Studio Activity",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${formatDurationCompact(myTodayStudySec)} study · ${formatDurationCompact(myTodayOtherSec)} active today",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { showAddSubjectDialog = true },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
                            .testTag("library_add_custom_item_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New Subject",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = sheetSegmentIndex == 0,
                        onClick = { sheetSegmentIndex = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        label = { Text("Today (${myTodayLogs.size})") }
                    )
                    SegmentedButton(
                        selected = sheetSegmentIndex == 1,
                        onClick = { sheetSegmentIndex = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        label = { Text("Subjects (${mySubjects.size})") }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (sheetSegmentIndex == 0) {
                        if (myTodayLogs.isEmpty()) {
                            item {
                                Text(
                                    text = "No completed sessions logged yet today.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            items(myTodayLogs, key = { it.id }) { log ->
                                StudyLogRow(log = log)
                            }
                        }
                    } else {
                        val visibleSubjects = mySubjects.filter { it.archived == showArchivedSubjects }
                        if (mySubjects.isNotEmpty()) {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = !showArchivedSubjects,
                                        onClick = { showArchivedSubjects = false },
                                        label = { Text("Active (${mySubjects.count { !it.archived }})") }
                                    )
                                    FilterChip(
                                        selected = showArchivedSubjects,
                                        onClick = { showArchivedSubjects = true },
                                        label = { Text("Archived (${mySubjects.count { it.archived }})") }
                                    )
                                }
                            }
                        }
                        if (visibleSubjects.isEmpty()) {
                            item {
                                OutlinedButton(
                                    onClick = { showAddSubjectDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (showArchivedSubjects) "No archived subjects" else "Add Math, Fitness, or a Project")
                                }
                            }
                        } else {
                            items(visibleSubjects, key = { it.id }) { subject ->
                                val subTopicsCount = myTopics.count {
                                    it.subjectName.equals(subject.name, ignoreCase = true) && !it.archived
                                }
                                SubjectManageCard(
                                    subject = subject,
                                    topicsCount = subTopicsCount,
                                    onStartTimer = {
                                        selectedSubjectName = subject.name
                                        selectedCategory = subject.category
                                        selectedTopicName = ""
                                        showLogsAndSubjectsSheet = false
                                        StudyTimerController.startTimer(
                                            context = context,
                                            subjectName = subject.name,
                                            category = subject.category,
                                            note = timerNote,
                                            friendUids = friendUids,
                                            mode = selectedTimerMode,
                                            topicName = selectedTopicName,
                                            chapter = timerChapter,
                                            objective = timerObjective,
                                            targetSeconds = countdownMinutes * 60L,
                                            pomodoroConfig = pomodoroConfig
                                        )
                                        Toast.makeText(context, "Started ${subject.name}", Toast.LENGTH_SHORT).show()
                                    },
                                    onManageTopics = { topicManageSubject = subject },
                                    onToggleArchive = {
                                        scope.launch {
                                            studoraRepository.toggleSubjectArchived(subject.id, !subject.archived)
                                        }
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
                }
            }
        }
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

    if (showSpotifyPasteDialog) {
        SpotifyPasteLinkDialog(
            onDismiss = { showSpotifyPasteDialog = false },
            onAddItem = { item ->
                appPrefs.addPinnedSpotifyItem(item)
                showSpotifyPasteDialog = false
                Toast.makeText(context, "Added ${item.title} to Focus Studio", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showSpotifyConnectSheet) {
        SpotifyConnectSheet(
            isConnected = settingsState.isSpotifyConnected,
            displayName = settingsState.spotifyDisplayName,
            initialClientId = settingsState.spotifyClientId,
            onAuthorize = { clientIdInput ->
                val cleanId = clientIdInput.trim()
                appPrefs.setSpotifyClientId(cleanId)
                SpotifyService.startOAuthFlow(context, appPrefs, cleanId)
                    .onFailure { err ->
                        Toast.makeText(context, err.message ?: "Could not open Spotify login.", Toast.LENGTH_LONG).show()
                    }
                    .onSuccess {
                        showSpotifyConnectSheet = false
                    }
            },
            onDisconnect = {
                appPrefs.clearSpotifySession()
                showSpotifyConnectSheet = false
                Toast.makeText(context, "Disconnected Spotify account", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showSpotifyConnectSheet = false }
        )
    }

    if (showCustomCountdownDialog) {
        CustomCountdownDialog(
            initialMinutes = countdownMinutes,
            onDismiss = { showCustomCountdownDialog = false },
            onConfirm = { mins ->
                countdownMinutes = mins
                showCustomCountdownDialog = false
            }
        )
    }

    if (showPomodoroConfigDialog) {
        PomodoroConfigDialog(
            initial = pomodoroConfig,
            onDismiss = { showPomodoroConfigDialog = false },
            onConfirm = { updated ->
                pomodoroConfig = updated
                showPomodoroConfigDialog = false
            }
        )
    }

    topicManageSubject?.let { subj ->
        val subjectTopics = remember(myTopics, subj.name) {
            myTopics.filter { it.subjectName.equals(subj.name, ignoreCase = true) }
        }
        SubjectTopicsDialog(
            subject = subj,
            topics = subjectTopics,
            onDismiss = { topicManageSubject = null },
            onAddTopic = { topicName ->
                scope.launch {
                    val res = studoraRepository.addTopic(subj.id, subj.name, topicName)
                    if (res.isFailure) {
                        Toast.makeText(context, res.exceptionOrNull()?.message ?: "Could not add topic", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onToggleTopicArchived = { topic ->
                scope.launch {
                    studoraRepository.toggleTopicArchived(topic.id, !topic.archived)
                }
            },
            onDeleteTopic = { topic ->
                scope.launch {
                    studoraRepository.deleteTopic(topic.id)
                }
            }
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
        color = if (status.studying) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("friend_library_card_${status.userId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                UserAvatar(name = status.displayName, avatarKey = status.avatarUrl, size = 46)
                if (status.studying) {
                    BreathingPulseDot(
                        color = MaterialTheme.colorScheme.primary,
                        isPulsing = true,
                        dotSize = 9.dp,
                        borderColor = MaterialTheme.colorScheme.surface,
                        testTag = "friend_studying_pulse_${status.userId}"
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
                    text = status.currentSubject.ifBlank { "Focusing" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatHms(elapsed),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = if (totalTodaySec > 0L) "${formatDurationCompact(totalTodaySec)} today" else "Idle",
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
    topicsCount: Int,
    onStartTimer: () -> Unit,
    onManageTopics: () -> Unit,
    onToggleArchive: () -> Unit,
    onQuickLog: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = AVATAR_PRESETS.find { it.first == "avatar_${subject.colorKey}" }?.second
        ?: MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    Text(
                        "${StudyCategory.fromKey(subject.category).label} · $topicsCount topics",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!subject.archived) {
                    IconButton(onClick = onStartTimer) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Start Timer", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = onToggleArchive) {
                    Icon(
                        imageVector = if (subject.archived) Icons.Default.Unarchive else Icons.Default.Archive,
                        contentDescription = if (subject.archived) "Restore Subject" else "Archive Subject",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onQuickLog) {
                    Text("+ Log Session")
                }
                TextButton(onClick = onManageTopics) {
                    Text("Topics ($topicsCount)")
                }
            }
        }
    }
}

@Composable
private fun SubjectTopicsDialog(
    subject: StudySubject,
    topics: List<StudyTopic>,
    onDismiss: () -> Unit,
    onAddTopic: (String) -> Unit,
    onToggleTopicArchived: (StudyTopic) -> Unit,
    onDeleteTopic: (StudyTopic) -> Unit
) {
    var topicName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${subject.name} Topics", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = topicName,
                        onValueChange = { if (it.length <= 100) topicName = it },
                        placeholder = { Text("Add topic (e.g., Integration)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = topicName.trim().isNotEmpty(),
                        onClick = {
                            onAddTopic(topicName.trim())
                            topicName = ""
                        }
                    ) {
                        Text("Add")
                    }
                }
                if (topics.isEmpty()) {
                    Text("No topics under ${subject.name} yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    topics.forEach { t ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (t.archived) "${t.name} (archived)" else t.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onToggleTopicArchived(t) }) {
                                Icon(
                                    imageVector = if (t.archived) Icons.Default.Unarchive else Icons.Default.Archive,
                                    contentDescription = if (t.archived) "Restore Topic" else "Archive Topic"
                                )
                            }
                            IconButton(onClick = { onDeleteTopic(t) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Topic", tint = MaterialTheme.colorScheme.error)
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
        title = { Text("Add Focus Topic", fontWeight = FontWeight.Bold) },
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

@Composable
private fun FocusSoundscapeCard(
    selectedSoundscape: FocusSoundscape,
    isPlaying: Boolean,
    volume: Float,
    onSelectSoundscape: (FocusSoundscape) -> Unit,
    onVolumeChange: (Float) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.78f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("focus_soundscape_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (selectedSoundscape == FocusSoundscape.OFF) {
                            Icons.Default.VolumeOff
                        } else {
                            Icons.Default.Waves
                        },
                        contentDescription = null,
                        tint = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Focus Soundscape",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (isPlaying) {
                        Spacer(modifier = Modifier.width(6.dp))
                        BreathingPulseDot(
                            color = MaterialTheme.colorScheme.primary,
                            isPulsing = true,
                            dotSize = 7.dp,
                            testTag = "soundscape_playing_pulse"
                        )
                    }
                }
                Text(
                    text = when {
                        selectedSoundscape == FocusSoundscape.OFF -> "Offline studio audio"
                        isPlaying -> "${selectedSoundscape.subtitle} · Live"
                        else -> "${selectedSoundscape.subtitle} · Ready"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FocusSoundscape.entries.forEach { mode ->
                    val isSelected = selectedSoundscape == mode
                    val activeHighlight = isSelected && (mode == FocusSoundscape.OFF || isPlaying)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = when {
                            activeHighlight && mode != FocusSoundscape.OFF ->
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
                            else -> MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectSoundscape(mode) }
                            .testTag("soundscape_chip_${mode.key}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (activeHighlight && mode != FocusSoundscape.OFF) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = selectedSoundscape != FocusSoundscape.OFF) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "Soundscape Volume",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Slider(
                        value = volume,
                        onValueChange = onVolumeChange,
                        valueRange = 0.1f..1.0f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("soundscape_volume_slider")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyFocusCard(
    isConnected: Boolean,
    displayName: String,
    nowPlaying: SpotifyNowPlaying?,
    playlists: List<SpotifyItem>,
    pinnedItems: List<SpotifyItem>,
    isLoading: Boolean,
    statusError: String?,
    onOpenPasteLink: () -> Unit,
    onOpenConnectSheet: () -> Unit,
    onRefresh: () -> Unit,
    onPlaybackCommand: (String) -> Unit,
    onOpenItem: (SpotifyItem) -> Unit,
    onRemovePinnedItem: (String) -> Unit
) {
    val spotifyGreen = Color(0xFF1DB954)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.78f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isConnected || pinnedItems.isNotEmpty()) {
                spotifyGreen.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("spotify_focus_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(spotifyGreen.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = "Spotify",
                            tint = spotifyGreen,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Spotify Focus",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isConnected) {
                                displayName.ifBlank { "Spotify Connected" }
                            } else {
                                "Pin real links or connect account"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isConnected) spotifyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isConnected) {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("spotify_refresh_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = spotifyGreen)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh Spotify")
                        }
                    }
                }
            }

            if (nowPlaying != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = spotifyGreen.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, spotifyGreen.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (nowPlaying.albumArtUrl.isNotBlank()) {
                            AsyncImage(
                                model = nowPlaying.albumArtUrl,
                                contentDescription = nowPlaying.trackName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = nowPlaying.trackName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = nowPlaying.artistName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onPlaybackCommand(if (nowPlaying.isPlaying) "pause" else "play") },
                            modifier = Modifier.testTag("spotify_playback_toggle")
                        ) {
                            Icon(
                                imageVector = if (nowPlaying.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (nowPlaying.isPlaying) "Pause Spotify" else "Play Spotify",
                                tint = spotifyGreen
                            )
                        }
                        IconButton(
                            onClick = { onPlaybackCommand("next") },
                            modifier = Modifier.testTag("spotify_playback_next")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Next Track",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (!statusError.isNullOrBlank()) {
                Text(
                    text = statusError,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            val allItems = remember(playlists, pinnedItems) {
                (pinnedItems + playlists).distinctBy { it.uri }
            }

            if (allItems.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(allItems, key = { it.uri }) { item ->
                        val isPinned = pinnedItems.any { it.uri == item.uri }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .width(208.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenItem(item) }
                                .testTag("spotify_item_${item.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (item.artworkUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = item.artworkUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(spotifyGreen.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = spotifyGreen)
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isPinned) {
                                    IconButton(
                                        onClick = { onRemovePinnedItem(item.uri) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove pinned Spotify link",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = "Open in Spotify",
                                        tint = spotifyGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Paste a Spotify playlist/track link or connect your account to launch focus music directly from Studio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenPasteLink,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("spotify_add_link_button")
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Link")
                }
                OutlinedButton(
                    onClick = onOpenConnectSheet,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("spotify_connect_button")
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = spotifyGreen, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isConnected) "Account" else "Connect")
                }
            }
        }
    }
}

@Composable
private fun SpotifyPasteLinkDialog(
    onDismiss: () -> Unit,
    onAddItem: (SpotifyItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    var linkInput by remember { mutableStateOf("") }
    var isFetching by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Spotify Link", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste any open.spotify.com playlist, album, or track URL to fetch its title and cover art.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = linkInput,
                    onValueChange = {
                        linkInput = it
                        errorMsg = null
                    },
                    placeholder = { Text("https://open.spotify.com/playlist/...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("spotify_link_input")
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = linkInput.isNotBlank() && !isFetching,
                onClick = {
                    isFetching = true
                    errorMsg = null
                    scope.launch {
                        SpotifyService.fetchSpotifyOEmbed(linkInput)
                            .onSuccess { item ->
                                isFetching = false
                                onAddItem(item)
                            }
                            .onFailure { err ->
                                isFetching = false
                                errorMsg = err.message ?: "Could not fetch Spotify link."
                            }
                    }
                },
                modifier = Modifier.testTag("spotify_link_confirm_button")
            ) {
                if (isFetching) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("Pin to Studio")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpotifyConnectSheet(
    isConnected: Boolean,
    displayName: String,
    initialClientId: String,
    onAuthorize: (String) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hasClientId = initialClientId.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = if (isConnected) "Spotify Account ($displayName)" else "Connect Spotify",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Uses Spotify OAuth 2.0 PKCE to load your playlists and control active Spotify playback during focus sessions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("spotify_oauth_status_card")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (hasClientId) "Spotify App Configured" else "Spotify OAuth Setup Needed",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasClientId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (hasClientId) {
                            "Ready to sign in via Spotify OAuth PKCE."
                        } else {
                            "Set SPOTIFY_CLIENT_ID in the AI Studio Secrets panel for full account login, or pin any Spotify link directly with Add Link."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Redirect URI for Spotify Dashboard", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(SpotifyService.REDIRECT_URI, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Spotify Redirect URI", SpotifyService.REDIRECT_URI))
                            Toast.makeText(context, "Copied redirect URI", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Redirect URI")
                    }
                }
            }

            Button(
                onClick = { onAuthorize(initialClientId) },
                enabled = hasClientId,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("spotify_authorize_button")
            ) {
                Text(if (isConnected) "Reconnect Spotify" else "Authorize with Spotify", fontWeight = FontWeight.SemiBold)
            }

            if (isConnected) {
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("spotify_disconnect_button")
                ) {
                    Text("Disconnect Spotify", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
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
