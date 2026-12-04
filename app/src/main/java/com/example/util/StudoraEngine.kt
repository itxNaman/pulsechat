package com.example.util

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
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class PomodoroSegment(
    val phase: PomodoroPhase,
    val roundIndex: Int, // 1-based round
    val durationSec: Long
)

data class PomodoroSnapshot(
    val phase: PomodoroPhase,
    val roundIndex: Int,
    val totalRounds: Int,
    val remainingInPhaseSec: Long,
    val phaseTotalSec: Long,
    val studiedFocusSec: Long,
    val isFinished: Boolean
) {
    val isBreak: Boolean get() = phase != PomodoroPhase.FOCUS && !isFinished
}

enum class HistoryRangeFilter(val key: String, val label: String) {
    TODAY("today", "Today"),
    WEEK("7d", "7 Days"),
    MONTH("30d", "30 Days"),
    ALL("all", "All")
}

data class DayLogGroup(
    val dateKey: String,
    val displayDate: String,
    val totalSeconds: Long,
    val logs: List<StudyLog>
)

data class SubjectBreakdown(
    val subjectName: String,
    val category: String,
    val totalSeconds: Long,
    val sessionCount: Int,
    val shareFraction: Float
)

data class TopicBreakdown(
    val subjectName: String,
    val topicName: String,
    val totalSeconds: Long,
    val sessionCount: Int
)

data class WeekdayBucket(
    val dayIndex: Int, // 0 = Mon .. 6 = Sun
    val shortLabel: String,
    val totalSeconds: Long
)

data class HourBucket(
    val hourStart: Int, // 0, 4, 8, 12, 16, 20
    val label: String,
    val totalSeconds: Long
)

data class StudyAnalyticsSummary(
    val totalSeconds: Long,
    val previousPeriodSeconds: Long,
    val trendPercent: Int?, // null if previous period was 0
    val sessionCount: Int,
    val averageSessionSeconds: Long,
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val subjectBreakdowns: List<SubjectBreakdown>,
    val topicBreakdowns: List<TopicBreakdown>,
    val weekdayBuckets: List<WeekdayBucket>,
    val hourBuckets: List<HourBucket>
)

data class GoalProgress(
    val goal: StudyGoal,
    val completedMinutes: Int,
    val targetMinutes: Int,
    val progressFraction: Float,
    val completed: Boolean
)

data class StudoraAchievement(
    val id: String,
    val title: String,
    val description: String,
    val progressLabel: String,
    val progressFraction: Float,
    val unlocked: Boolean
)

data class RankedLeaderboardRow(
    val rank: Int,
    val profile: LeaderboardProfile,
    val durationSec: Long,
    val isCurrentUser: Boolean
)

object StudoraEngine {
    const val MAX_SESSION_SECONDS: Long = 12L * 3600L // 12 hours
    const val MIN_COUNTED_SECONDS: Long = 60L

    fun buildPomodoroSchedule(config: PomodoroConfig): List<PomodoroSegment> {
        val focusSec = (config.focusMinutes.coerceIn(1, 180)) * 60L
        val shortSec = (config.shortBreakMinutes.coerceIn(1, 60)) * 60L
        val longSec = (config.longBreakMinutes.coerceIn(1, 90)) * 60L
        val rounds = config.rounds.coerceIn(1, 12)
        return buildList {
            for (round in 1..rounds) {
                add(PomodoroSegment(PomodoroPhase.FOCUS, round, focusSec))
                if (!config.noBreaks && round < rounds) {
                    val isLong = round % 4 == 0
                    add(
                        PomodoroSegment(
                            phase = if (isLong) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK,
                            roundIndex = round,
                            durationSec = if (isLong) longSec else shortSec
                        )
                    )
                }
            }
        }
    }

    fun evaluatePomodoro(
        config: PomodoroConfig,
        activeRunningSec: Long,
        skippedBreakSec: Long
    ): PomodoroSnapshot {
        val schedule = buildPomodoroSchedule(config)
        val totalTimelineSec = (activeRunningSec.coerceAtLeast(0L) + skippedBreakSec.coerceAtLeast(0L))
        var cursor = 0L
        var focusEarned = 0L

        for (seg in schedule) {
            val segEnd = cursor + seg.durationSec
            if (totalTimelineSec < segEnd) {
                val intoSeg = (totalTimelineSec - cursor).coerceAtLeast(0L)
                if (seg.phase == PomodoroPhase.FOCUS) {
                    focusEarned += intoSeg
                }
                return PomodoroSnapshot(
                    phase = seg.phase,
                    roundIndex = seg.roundIndex,
                    totalRounds = config.rounds.coerceIn(1, 12),
                    remainingInPhaseSec = (seg.durationSec - intoSeg).coerceAtLeast(0L),
                    phaseTotalSec = seg.durationSec,
                    studiedFocusSec = focusEarned.coerceAtMost(MAX_SESSION_SECONDS),
                    isFinished = false
                )
            } else {
                if (seg.phase == PomodoroPhase.FOCUS) {
                    focusEarned += seg.durationSec
                }
                cursor = segEnd
            }
        }

        return PomodoroSnapshot(
            phase = PomodoroPhase.FOCUS,
            roundIndex = config.rounds.coerceIn(1, 12),
            totalRounds = config.rounds.coerceIn(1, 12),
            remainingInPhaseSec = 0L,
            phaseTotalSec = schedule.lastOrNull()?.durationSec ?: 1500L,
            studiedFocusSec = focusEarned.coerceAtMost(MAX_SESSION_SECONDS),
            isFinished = true
        )
    }

    fun studiedSecondsForSession(
        mode: StudyTimerMode,
        elapsedRunningSec: Long,
        targetSeconds: Long,
        pomodoroConfig: PomodoroConfig,
        skippedBreakSeconds: Long
    ): Long {
        val clampedElapsed = elapsedRunningSec.coerceIn(0L, MAX_SESSION_SECONDS)
        return when (mode) {
            StudyTimerMode.STOPWATCH -> clampedElapsed
            StudyTimerMode.COUNTDOWN -> {
                val safeTarget = targetSeconds.coerceIn(60L, MAX_SESSION_SECONDS)
                clampedElapsed.coerceAtMost(safeTarget)
            }
            StudyTimerMode.POMODORO -> {
                evaluatePomodoro(pomodoroConfig, clampedElapsed, skippedBreakSeconds).studiedFocusSec
            }
        }
    }

    fun dateKeyForMillis(epochMs: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
    }

    fun parseDateKeyToCalendar(dateKey: String): Calendar? {
        val parts = dateKey.split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        return Calendar.getInstance().apply {
            clear()
            set(y, m - 1, d, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun formatDateKeyReadable(dateKey: String, nowMs: Long = System.currentTimeMillis()): String {
        val today = dateKeyForMillis(nowMs)
        val yesterday = dateKeyForMillis(nowMs - 86_400_000L)
        return when (dateKey) {
            today -> "Today"
            yesterday -> "Yesterday"
            else -> {
                val cal = parseDateKeyToCalendar(dateKey) ?: return dateKey
                SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(cal.time)
            }
        }
    }

    fun filterHistoryLogs(
        logs: List<StudyLog>,
        range: HistoryRangeFilter,
        subjectFilter: String?,
        modeFilter: String?,
        query: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<StudyLog> {
        val todayCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val minDayKey = when (range) {
            HistoryRangeFilter.TODAY -> dateKeyForMillis(todayCal.timeInMillis)
            HistoryRangeFilter.WEEK -> {
                val c = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -6) }
                dateKeyForMillis(c.timeInMillis)
            }
            HistoryRangeFilter.MONTH -> {
                val c = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) }
                dateKeyForMillis(c.timeInMillis)
            }
            HistoryRangeFilter.ALL -> null
        }
        val q = query.trim().lowercase()
        val subj = subjectFilter?.trim()?.takeIf { it.isNotEmpty() }
        val mode = modeFilter?.trim()?.takeIf { it.isNotEmpty() }

        return logs.filter { log ->
            val key = log.dateKey.ifBlank {
                log.createdAt?.toDate()?.time?.let { dateKeyForMillis(it) } ?: ""
            }
            val matchesDate = minDayKey == null || key >= minDayKey
            val matchesSubject = subj == null || log.subjectName.equals(subj, ignoreCase = true)
            val matchesMode = mode == null || log.mode.equals(mode, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                log.subjectName.lowercase().contains(q) ||
                log.topicName.lowercase().contains(q) ||
                log.chapter.lowercase().contains(q) ||
                log.objective.lowercase().contains(q) ||
                log.note.lowercase().contains(q)
            matchesDate && matchesSubject && matchesMode && matchesQuery
        }.sortedByDescending { effectiveLogTimestampMs(it) }
    }

    fun groupLogsByDay(
        logs: List<StudyLog>,
        nowMs: Long = System.currentTimeMillis()
    ): List<DayLogGroup> {
        return logs.groupBy { log ->
            log.dateKey.ifBlank {
                log.createdAt?.toDate()?.time?.let { dateKeyForMillis(it) } ?: "Unknown"
            }
        }.entries
            .sortedByDescending { it.key }
            .map { (dateKey, dayLogs) ->
                DayLogGroup(
                    dateKey = dateKey,
                    displayDate = formatDateKeyReadable(dateKey, nowMs),
                    totalSeconds = dayLogs.sumOf { it.durationSeconds.coerceAtLeast(0L) },
                    logs = dayLogs.sortedByDescending { effectiveLogTimestampMs(it) }
                )
            }
    }

    fun effectiveLogTimestampMs(log: StudyLog): Long {
        return when {
            log.startAtMs > 0L -> log.startAtMs
            log.endAtMs > 0L -> log.endAtMs
            log.createdAt != null -> log.createdAt.toDate().time
            else -> parseDateKeyToCalendar(log.dateKey)?.timeInMillis ?: 0L
        }
    }

    fun computeStreaks(logs: List<StudyLog>, nowMs: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val countedDays = logs
            .filter { it.durationSeconds >= MIN_COUNTED_SECONDS }
            .mapNotNull { log ->
                log.dateKey.takeIf { it.length == 10 }
                    ?: log.createdAt?.toDate()?.time?.let { dateKeyForMillis(it) }
            }
            .toSet()
        if (countedDays.isEmpty()) return 0 to 0

        // Current streak (alive through today even if today has 0 sessions so far, per Decision 28)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val todayKey = dateKeyForMillis(cal.timeInMillis)
        if (!countedDays.contains(todayKey)) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        var currentStreak = 0
        while (countedDays.contains(dateKeyForMillis(cal.timeInMillis))) {
            currentStreak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }

        // Best streak across sorted days
        val sortedDates = countedDays.mapNotNull { parseDateKeyToCalendar(it) }
            .sortedBy { it.timeInMillis }
        var best = 0
        var run = 0
        var prevDayMs: Long? = null
        for (dayCal in sortedDates) {
            val ms = dayCal.timeInMillis
            if (prevDayMs != null) {
                val diffDays = kotlin.math.round((ms - prevDayMs) / 86_400_000.0).toInt()
                run = if (diffDays == 1) run + 1 else 1
            } else {
                run = 1
            }
            if (run > best) best = run
            prevDayMs = ms
        }
        return currentStreak to maxOf(best, currentStreak)
    }

    fun computeAnalytics(
        allLogs: List<StudyLog>,
        daysWindow: Int?, // 7, 30, or null for All
        nowMs: Long = System.currentTimeMillis()
    ): StudyAnalyticsSummary {
        val todayStartCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val windowLogs: List<StudyLog>
        val prevPeriodSeconds: Long
        if (daysWindow != null) {
            val minKey = dateKeyForMillis((todayStartCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -(daysWindow - 1))
            }.timeInMillis)
            val prevMinKey = dateKeyForMillis((todayStartCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -(daysWindow * 2 - 1))
            }.timeInMillis)
            windowLogs = allLogs.filter { it.dateKey >= minKey }
            prevPeriodSeconds = allLogs
                .filter { it.dateKey >= prevMinKey && it.dateKey < minKey }
                .sumOf { it.durationSeconds.coerceAtLeast(0L) }
        } else {
            windowLogs = allLogs
            prevPeriodSeconds = 0L
        }

        val totalSec = windowLogs.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        val count = windowLogs.size
        val avgSec = if (count > 0) totalSec / count else 0L
        val trendPercent = if (daysWindow != null && prevPeriodSeconds > 0L) {
            (((totalSec - prevPeriodSeconds) * 100.0) / prevPeriodSeconds).toInt()
        } else null

        val subjects = windowLogs
            .groupBy { it.subjectName.ifBlank { "General Study" } }
            .map { (name, items) ->
                val sec = items.sumOf { it.durationSeconds.coerceAtLeast(0L) }
                SubjectBreakdown(
                    subjectName = name,
                    category = items.firstOrNull()?.category ?: "study",
                    totalSeconds = sec,
                    sessionCount = items.size,
                    shareFraction = if (totalSec > 0L) (sec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f) else 0f
                )
            }
            .sortedByDescending { it.totalSeconds }

        val topics = windowLogs
            .filter { it.topicName.isNotBlank() }
            .groupBy { it.subjectName to it.topicName }
            .map { (key, items) ->
                TopicBreakdown(
                    subjectName = key.first,
                    topicName = key.second,
                    totalSeconds = items.sumOf { it.durationSeconds.coerceAtLeast(0L) },
                    sessionCount = items.size
                )
            }
            .sortedByDescending { it.totalSeconds }

        // Weekday Mon..Sun
        val weekdayLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val weekdaySums = LongArray(7)
        val hourSums = LongArray(6) // 0-4, 4-8, 8-12, 12-16, 16-20, 20-24

        windowLogs.forEach { log ->
            val ts = effectiveLogTimestampMs(log)
            val cal = Calendar.getInstance().apply { timeInMillis = ts }
            val dow = when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 0
                Calendar.TUESDAY -> 1
                Calendar.WEDNESDAY -> 2
                Calendar.THURSDAY -> 3
                Calendar.FRIDAY -> 4
                Calendar.SATURDAY -> 5
                else -> 6
            }
            weekdaySums[dow] += log.durationSeconds.coerceAtLeast(0L)
            if (log.startAtMs > 0L || log.createdAt != null) {
                val hour = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
                hourSums[hour / 4] += log.durationSeconds.coerceAtLeast(0L)
            }
        }

        val weekdayBuckets = weekdayLabels.mapIndexed { idx, label ->
            WeekdayBucket(idx, label, weekdaySums[idx])
        }
        val hourLabels = listOf("12a-4a", "4a-8a", "8a-12p", "12p-4p", "4p-8p", "8p-12a")
        val hourBuckets = hourLabels.mapIndexed { idx, label ->
            HourBucket(idx * 4, label, hourSums[idx])
        }

        val (curStreak, bestStreak) = computeStreaks(allLogs, nowMs)
        return StudyAnalyticsSummary(
            totalSeconds = totalSec,
            previousPeriodSeconds = prevPeriodSeconds,
            trendPercent = trendPercent,
            sessionCount = count,
            averageSessionSeconds = avgSec,
            currentStreakDays = curStreak,
            bestStreakDays = bestStreak,
            subjectBreakdowns = subjects,
            topicBreakdowns = topics,
            weekdayBuckets = weekdayBuckets,
            hourBuckets = hourBuckets
        )
    }

    fun evaluateGoals(
        goals: List<StudyGoal>,
        logs: List<StudyLog>,
        nowMs: Long = System.currentTimeMillis()
    ): List<GoalProgress> {
        val todayKey = dateKeyForMillis(nowMs)
        // Monday of current week in device timezone
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        val weekStartKey = dateKeyForMillis(cal.timeInMillis)

        return goals.map { goal ->
            val kind = StudyGoalKind.fromKey(goal.kind)
            val relevantLogs = logs.filter { log ->
                val dateMatch = when (kind) {
                    StudyGoalKind.DAILY -> log.dateKey == todayKey
                    StudyGoalKind.WEEKLY -> log.dateKey in weekStartKey..todayKey
                }
                val subjectMatch = goal.subjectName.isBlank() ||
                    log.subjectName.equals(goal.subjectName, ignoreCase = true)
                dateMatch && subjectMatch
            }
            val completedMins = (relevantLogs.sumOf { it.durationSeconds.coerceAtLeast(0L) } / 60L).toInt()
            val target = goal.targetMinutes.coerceAtLeast(1)
            val fraction = (completedMins.toFloat() / target.toFloat()).coerceIn(0f, 1f)
            GoalProgress(
                goal = goal,
                completedMinutes = completedMins,
                targetMinutes = target,
                progressFraction = fraction,
                completed = completedMins >= target
            )
        }
    }

    fun computeAchievements(logs: List<StudyLog>, nowMs: Long = System.currentTimeMillis()): List<StudoraAchievement> {
        val countedLogs = logs.filter { it.durationSeconds >= MIN_COUNTED_SECONDS }
        val totalSessions = countedLogs.size
        val totalMinutes = (countedLogs.sumOf { it.durationSeconds } / 60L).toInt()
        val maxSessionMin = ((countedLogs.maxOfOrNull { it.durationSeconds } ?: 0L) / 60L).toInt()
        val pomodoroCount = countedLogs.count { it.mode.equals("pomodoro", ignoreCase = true) }
        val distinctSubjects = countedLogs.map { it.subjectName.trim().lowercase() }.filter { it.isNotEmpty() }.toSet().size
        val (_, bestStreak) = computeStreaks(countedLogs, nowMs)

        var nightSessions = 0
        var earlySessions = 0
        countedLogs.forEach { log ->
            val ts = log.startAtMs.takeIf { it > 0L } ?: log.createdAt?.toDate()?.time
            if (ts != null) {
                val hour = Calendar.getInstance().apply { timeInMillis = ts }.get(Calendar.HOUR_OF_DAY)
                if (hour >= 22 || hour < 5) nightSessions++
                if (hour in 5..8) earlySessions++
            }
        }

        fun badge(id: String, title: String, desc: String, current: Int, target: Int): StudoraAchievement {
            val clamped = current.coerceAtMost(target)
            return StudoraAchievement(
                id = id,
                title = title,
                description = desc,
                progressLabel = "$clamped / $target",
                progressFraction = (current.toFloat() / target.toFloat()).coerceIn(0f, 1f),
                unlocked = current >= target
            )
        }

        return listOf(
            badge("first_step", "First Step", "Complete your first focus session", totalSessions, 1),
            badge("deep_hour", "Deep Hour", "Finish a 60+ minute session", maxSessionMin, 60),
            badge("pomodoro_pro", "Pomodoro Pro", "Complete a Pomodoro session", pomodoroCount, 1),
            badge("streak_3", "3-Day Spark", "Study 3 consecutive days", bestStreak, 3),
            badge("streak_7", "Week Warrior", "Study 7 consecutive days", bestStreak, 7),
            badge("streak_14", "Fortnight Flame", "Study 14 consecutive days", bestStreak, 14),
            badge("mins_300", "5-Hour Milestone", "Log 300 total focus minutes", totalMinutes, 300),
            badge("mins_1200", "20-Hour Scholar", "Log 1,200 total focus minutes", totalMinutes, 1200),
            badge("mins_3000", "50-Hour Master", "Log 3,000 total focus minutes", totalMinutes, 3000),
            badge("subjects_3", "Polymath", "Focus across 3 distinct subjects", distinctSubjects, 3),
            badge("night_owl", "Night Owl", "Complete a session after 10 PM", nightSessions, 1),
            badge("early_bird", "Early Bird", "Complete a morning session (5–9 AM)", earlySessions, 1)
        )
    }

    fun rankLeaderboard(
        profiles: List<LeaderboardProfile>,
        currentUserId: String,
        use30Days: Boolean
    ): List<RankedLeaderboardRow> {
        val visible = profiles
            .filter { it.optedIn || it.userId == currentUserId }
            .sortedWith(
                compareByDescending<LeaderboardProfile> {
                    if (use30Days) it.last30DaysSec else it.last7DaysSec
                }.thenBy { it.displayName.lowercase() }
            )
        var prevSec: Long? = null
        var prevRank = 0
        return visible.mapIndexed { index, profile ->
            val sec = if (use30Days) profile.last30DaysSec else profile.last7DaysSec
            val rank = if (prevSec != null && prevSec == sec) prevRank else index + 1
            prevSec = sec
            prevRank = rank
            RankedLeaderboardRow(
                rank = rank,
                profile = profile,
                durationSec = sec,
                isCurrentUser = profile.userId == currentUserId
            )
        }
    }

    fun isRoomPresenceStale(updatedAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        return updatedAtMs > 0L && (nowMs - updatedAtMs) > 30L * 60_000L
    }

    fun buildStudyDataExportJson(
        userId: String,
        displayName: String,
        subjects: List<StudySubject>,
        topics: List<StudyTopic>,
        logs: List<StudyLog>,
        notes: List<StudyNote>,
        goals: List<StudyGoal>,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val root = JSONObject().apply {
            put("exportedAtIso", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date(nowMs)))
            put("userId", userId)
            put("displayName", displayName)
            put("subjects", JSONArray().apply {
                subjects.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("category", s.category)
                        put("archived", s.archived)
                    })
                }
            })
            put("topics", JSONArray().apply {
                topics.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("subjectName", t.subjectName)
                        put("name", t.name)
                        put("archived", t.archived)
                    })
                }
            })
            put("sessions", JSONArray().apply {
                logs.forEach { l ->
                    put(JSONObject().apply {
                        put("id", l.id)
                        put("dateKey", l.dateKey)
                        put("subjectName", l.subjectName)
                        put("topicName", l.topicName)
                        put("mode", l.mode)
                        put("chapter", l.chapter)
                        put("objective", l.objective)
                        put("note", l.note)
                        put("durationSeconds", l.durationSeconds)
                        put("recovered", l.recovered)
                    })
                }
            })
            put("notes", JSONArray().apply {
                notes.forEach { n ->
                    put(JSONObject().apply {
                        put("id", n.id)
                        put("title", n.title)
                        put("subjectName", n.subjectName)
                        put("body", n.body)
                    })
                }
            })
            put("goals", JSONArray().apply {
                goals.forEach { g ->
                    put(JSONObject().apply {
                        put("id", g.id)
                        put("title", g.title)
                        put("kind", g.kind)
                        put("targetMinutes", g.targetMinutes)
                        put("subjectName", g.subjectName)
                        put("archived", g.archived)
                    })
                }
            })
        }
        return root.toString(2)
    }
}
