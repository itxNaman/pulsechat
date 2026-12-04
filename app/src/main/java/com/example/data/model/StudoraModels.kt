package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StudyTimerMode(val key: String, val label: String) {
    STOPWATCH("stopwatch", "Stopwatch"),
    COUNTDOWN("countdown", "Timer"),
    POMODORO("pomodoro", "Pomodoro");

    companion object {
        fun fromKey(key: String?): StudyTimerMode = entries.find { it.key == key } ?: STOPWATCH
    }
}

enum class PomodoroPhase(val key: String, val label: String) {
    FOCUS("focus", "Focus"),
    SHORT_BREAK("short_break", "Short Break"),
    LONG_BREAK("long_break", "Long Break");
}

data class PomodoroConfig(
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val rounds: Int = 4,
    val noBreaks: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class StudyTopic(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val subjectName: String = "",
    val name: String = "",
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val body: String = "",
    val subjectName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedStudyNote(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerUsername: String = "",
    val ownerDisplayName: String = "",
    val ownerAvatarUrl: String = "",
    val recipientUid: String = "",
    val noteId: String = "",
    val title: String = "",
    val body: String = "",
    val subjectName: String = "",
    @ServerTimestamp val sharedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyNoteShareRef(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val noteId: String = "",
    val recipientUid: String = "",
    val recipientUsername: String = "",
    val recipientDisplayName: String = "",
    val recipientAvatarUrl: String = "",
    @ServerTimestamp val sharedAt: Timestamp? = null
)

enum class StudyGoalKind(val key: String, val label: String) {
    DAILY("DAILY", "Daily"),
    WEEKLY("WEEKLY", "Weekly");

    companion object {
        fun fromKey(key: String?): StudyGoalKind = entries.find { it.key == key } ?: DAILY
    }
}

@Keep
@IgnoreExtraProperties
data class StudyGoal(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val kind: String = StudyGoalKind.DAILY.key,
    val targetMinutes: Int = 60,
    val subjectName: String = "",
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyRoom(
    @DocumentId val id: String = "",
    val name: String = "",
    val ownerUid: String = "",
    val members: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberAvatars: Map<String, String> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class RoomPresenceStatus(val key: String, val label: String) {
    STUDYING("studying", "Studying"),
    BREAK("break", "Break"),
    IDLE("idle", "Idle");

    companion object {
        fun fromKey(key: String?): RoomPresenceStatus = entries.find { it.key == key } ?: IDLE
    }
}

@Keep
@IgnoreExtraProperties
data class RoomMemberPresence(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val avatarUrl: String = "",
    val status: String = RoomPresenceStatus.IDLE.key,
    val subjectName: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyPrivacySettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val showActivityToFriends: Boolean = true,
    val showStudyTime: Boolean = true,
    val showTopics: Boolean = true,
    val leaderboardOptIn: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LeaderboardProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val avatarUrl: String = "",
    val optedIn: Boolean = false,
    val last7DaysSec: Long = 0L,
    val last30DaysSec: Long = 0L,
    val totalSessionsCount: Int = 0,
    val sharedWith: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)
