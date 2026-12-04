package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.LeaderboardProfile
import com.example.data.model.PomodoroConfig
import com.example.data.model.PomodoroPhase
import com.example.data.model.StudyGoal
import com.example.data.model.StudyGoalKind
import com.example.data.model.StudyLog
import com.example.data.model.StudyNote
import com.example.data.model.StudySubject
import com.example.data.model.StudyTimerMode
import com.example.data.model.StudyTopic
import com.example.data.prefs.AppPreferences
import com.example.data.repository.ChatRepository
import com.example.ui.library.LibraryTabContent
import com.example.ui.theme.MyApplicationTheme
import com.example.util.HistoryRangeFilter
import com.example.util.StudoraEngine
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudoraUnitAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var repository: ChatRepository
    private lateinit var preferences: AppPreferences

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            val created = FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:147008028333:android:cf4e8156cbdb03a8339024")
                    .setProjectId("gen-lang-client-0555986509")
                    .setApiKey("fake-api-key-for-studora-tests")
                    .build()
            )
            val dbId = context.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(created, dbId).apply {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                    .build()
            }
            created
        } else {
            FirebaseApp.getInstance()
        }
        val dbId = context.getString(R.string.firestore_database_id)
        repository = ChatRepository(FirebaseFirestore.getInstance(app, dbId))
        preferences = AppPreferences(context)
    }

    @Test
    fun pomodoroEngine_buildsScheduleAndCountsOnlyFocusSeconds() {
        val config = PomodoroConfig(
            focusMinutes = 25,
            shortBreakMinutes = 5,
            longBreakMinutes = 15,
            rounds = 4,
            noBreaks = false
        )
        val schedule = StudoraEngine.buildPomodoroSchedule(config)
        // 4 focus + 3 breaks (no trailing break after round 4)
        assertEquals(7, schedule.size)
        assertEquals(PomodoroPhase.FOCUS, schedule[0].phase)
        assertEquals(PomodoroPhase.SHORT_BREAK, schedule[1].phase)

        val continuous = StudoraEngine.buildPomodoroSchedule(config.copy(noBreaks = true))
        assertEquals(4, continuous.size)
        assertTrue(continuous.all { it.phase == PomodoroPhase.FOCUS })

        // During short break at 27m (25m focus + 2m into 5m break), studiedFocusSec stays 1500s
        val inBreakSnap = StudoraEngine.evaluatePomodoro(config, activeRunningSec = 27 * 60L, skippedBreakSec = 0L)
        assertEquals(PomodoroPhase.SHORT_BREAK, inBreakSnap.phase)
        assertTrue(inBreakSnap.isBreak)
        assertEquals(1500L, inBreakSnap.studiedFocusSec)

        // Skipping remaining 3m break moves immediately into Round 2 Focus
        val afterSkip = StudoraEngine.evaluatePomodoro(config, activeRunningSec = 27 * 60L, skippedBreakSec = 3 * 60L)
        assertEquals(PomodoroPhase.FOCUS, afterSkip.phase)
        assertEquals(2, afterSkip.roundIndex)
        assertEquals(1500L, afterSkip.studiedFocusSec)
    }

    @Test
    fun streaksHistoryGoalsAchievementsLeaderboardAndExport_workCorrectly() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 4, 23, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = baseCal.timeInMillis
        val ydayCal = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val twoDaysAgoCal = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -2) }
        val dayBeforeCal = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -3) }

        val logs = listOf(
            StudyLog(
                id = "l1",
                subjectName = "Math",
                topicName = "Calculus",
                chapter = "Ch 4",
                mode = StudyTimerMode.POMODORO.key,
                durationSeconds = 3600L,
                startAtMs = ydayCal.timeInMillis,
                dateKey = StudoraEngine.dateKeyForMillis(ydayCal.timeInMillis)
            ),
            StudyLog(
                id = "l2",
                subjectName = "Physics",
                topicName = "Optics",
                mode = StudyTimerMode.STOPWATCH.key,
                durationSeconds = 1800L,
                startAtMs = twoDaysAgoCal.timeInMillis,
                dateKey = StudoraEngine.dateKeyForMillis(twoDaysAgoCal.timeInMillis)
            ),
            StudyLog(
                id = "l3",
                subjectName = "Chemistry",
                mode = StudyTimerMode.COUNTDOWN.key,
                durationSeconds = 900L,
                startAtMs = dayBeforeCal.timeInMillis,
                dateKey = StudoraEngine.dateKeyForMillis(dayBeforeCal.timeInMillis)
            ),
            // Short <60s session must not extend streak
            StudyLog(
                id = "l_short",
                subjectName = "Math",
                durationSeconds = 30L,
                dateKey = "2026-11-20"
            )
        )

        // Decision 28: no session on Dec 4 yet, but Dec 3, Dec 2, Dec 1 gives currentStreak=3
        val (curStreak, bestStreak) = StudoraEngine.computeStreaks(logs, nowMs)
        assertEquals(3, curStreak)
        assertEquals(3, bestStreak)

        val filtered = StudoraEngine.filterHistoryLogs(
            logs = logs,
            range = HistoryRangeFilter.WEEK,
            subjectFilter = "Math",
            modeFilter = StudyTimerMode.POMODORO.key,
            query = "calculus",
            nowMs = nowMs
        )
        assertEquals(1, filtered.size)
        assertEquals("l1", filtered[0].id)

        val analytics = StudoraEngine.computeAnalytics(logs, daysWindow = 7, nowMs = nowMs)
        assertEquals(6300L, analytics.totalSeconds)
        assertEquals(3, analytics.subjectBreakdowns.size)
        assertEquals(2, analytics.topicBreakdowns.size)

        val goals = listOf(
            StudyGoal(id = "g1", title = "Daily Math", kind = StudyGoalKind.DAILY.key, targetMinutes = 30, subjectName = "Math"),
            StudyGoal(id = "g2", title = "Weekly Focus", kind = StudyGoalKind.WEEKLY.key, targetMinutes = 60, subjectName = "")
        )
        val goalProgress = StudoraEngine.evaluateGoals(goals, logs, nowMs)
        assertFalse(goalProgress[0].completed) // No Math log on Dec 4 itself
        assertTrue(goalProgress[1].completed) // 105 mins across Dec 1-3 beats 60m weekly target

        val badges = StudoraEngine.computeAchievements(logs, nowMs)
        assertEquals(12, badges.size)
        assertTrue(badges.first { it.id == "first_step" }.unlocked)
        assertTrue(badges.first { it.id == "deep_hour" }.unlocked)
        assertTrue(badges.first { it.id == "pomodoro_pro" }.unlocked)
        assertTrue(badges.first { it.id == "streak_3" }.unlocked)
        assertTrue(badges.first { it.id == "subjects_3" }.unlocked)
        assertTrue(badges.first { it.id == "night_owl" }.unlocked)

        val ranked = StudoraEngine.rankLeaderboard(
            profiles = listOf(
                LeaderboardProfile(userId = "u1", displayName = "Alice", optedIn = true, last7DaysSec = 3600L),
                LeaderboardProfile(userId = "u2", displayName = "Bob", optedIn = true, last7DaysSec = 3600L),
                LeaderboardProfile(userId = "u3", displayName = "Charlie", optedIn = true, last7DaysSec = 1800L),
                LeaderboardProfile(userId = "u4", displayName = "Hidden", optedIn = false, last7DaysSec = 99999L)
            ),
            currentUserId = "u1",
            use30Days = false
        )
        assertEquals(3, ranked.size)
        assertEquals(1, ranked[0].rank)
        assertEquals(1, ranked[1].rank) // Tie rank
        assertEquals(3, ranked[2].rank)

        val jsonText = StudoraEngine.buildStudyDataExportJson(
            userId = "u1",
            displayName = "Alice",
            subjects = listOf(StudySubject(id = "s1", name = "Math")),
            topics = listOf(StudyTopic(id = "t1", subjectId = "s1", subjectName = "Math", name = "Calculus")),
            logs = logs,
            notes = listOf(StudyNote(id = "n1", title = "Note", body = "Body")),
            goals = goals,
            nowMs = nowMs
        )
        val parsed = JSONObject(jsonText)
        assertEquals("u1", parsed.getString("userId"))
        assertEquals(4, parsed.getJSONArray("sessions").length())
    }

    @Test
    fun libraryScreen_timerModesAndStudoraSuiteSubScreensNavigateProperly() {
        val sampleLogs = listOf(
            StudyLog(
                id = "log_today",
                userId = "uid_me",
                subjectName = "Math",
                topicName = "Linear Algebra",
                mode = StudyTimerMode.POMODORO.key,
                durationSeconds = 1800L,
                dateKey = StudoraEngine.dateKeyForMillis(System.currentTimeMillis()),
                startAtMs = System.currentTimeMillis() - 1800_000L
            )
        )

        composeRule.setContent {
            MyApplicationTheme {
                LibraryTabContent(
                    currentUserId = "uid_me",
                    friendUids = emptyList(),
                    studyStatuses = emptyList(),
                    mySubjects = listOf(StudySubject(id = "sub_1", name = "Math", category = "study")),
                    myTodayLogs = sampleLogs,
                    repository = repository,
                    preferences = preferences
                )
            }
        }

        // Switch Timer modes on Hero card
        composeRule.onNodeWithTag("timer_mode_countdown").performClick()
        composeRule.onNodeWithTag("countdown_preset_45").performClick()
        composeRule.onNodeWithText("00:45:00").assertIsDisplayed()

        composeRule.onNodeWithTag("timer_mode_pomodoro").performClick()
        composeRule.onNodeWithTag("pomodoro_config_button").performClick()
        composeRule.onNodeWithText("Pomodoro Settings").assertIsDisplayed()
        composeRule.onNodeWithTag("pomodoro_config_save_button").performClick()

        // Open History and come back
        composeRule.onNodeWithTag("library_list")
            .performScrollToNode(hasTestTag("studora_suite_hub"))
        composeRule.onNodeWithTag("studora_nav_history").performClick()
        composeRule.onNodeWithText("Study History").assertIsDisplayed()
        composeRule.onNodeWithTag("studora_history_back_button").performClick()

        // Open Analytics and come back
        composeRule.onNodeWithTag("studora_nav_analytics").performClick()
        composeRule.onNodeWithText("Focus Analytics").assertIsDisplayed()
        composeRule.onNodeWithTag("studora_analytics_back_button").performClick()

        // Open Notes & Shared Notes and come back
        composeRule.onNodeWithTag("studora_nav_notes").performClick()
        composeRule.onNodeWithText("Study Notes").assertIsDisplayed()
        composeRule.onNodeWithTag("studora_notes_back_button").performClick()

        // Open Study Rooms and come back
        composeRule.onNodeWithTag("studora_nav_rooms").performClick()
        composeRule.onNodeWithText("Study Rooms").assertIsDisplayed()
        composeRule.onNodeWithTag("studora_rooms_back_button").performClick()

        // Open Goals & Badges and come back
        composeRule.onNodeWithTag("studora_nav_goals").performClick()
        composeRule.onNodeWithText("Goals & Badges").assertIsDisplayed()
        composeRule.onNodeWithTag("goals_tab_achievements").performClick()
        composeRule.onNodeWithText("First Step").assertIsDisplayed()
        composeRule.onNodeWithTag("studora_goals_back_button").performClick()

        // Open Leaderboard and come back
        composeRule.onNodeWithTag("studora_nav_leaderboard").performClick()
        composeRule.onNodeWithText("Friends Leaderboard").assertIsDisplayed()
        composeRule.onNodeWithTag("leaderboard_opt_in_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("studora_leaderboard_back_button").performClick()
    }
}
