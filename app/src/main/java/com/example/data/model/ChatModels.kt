package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val bio: String = "Hey there! I am using PulseChat.",
    val avatarUrl: String = "",
    val status: String = "online", // online, offline, away
    @ServerTimestamp val lastSeen: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UsernameEntry(
    @DocumentId val id: String = "",
    val username: String = "",
    val userId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PhoneDirectoryEntry(
    @DocumentId val id: String = "",
    val phoneHash: String = "",
    val userId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class MatchedContact(
    val contactName: String,
    val profile: UserProfile
)

@Keep
@IgnoreExtraProperties
data class FriendRequest(
    @DocumentId val id: String = "",
    val fromUserId: String = "",
    val fromUsername: String = "",
    val fromDisplayName: String = "",
    val fromAvatarUrl: String = "",
    val toUserId: String = "",
    val toUsername: String = "",
    val status: String = "pending", // pending, accepted, rejected
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val type: String = "direct", // direct, group
    val participants: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val participantAvatars: Map<String, String> = emptyMap(),
    val title: String = "",
    val groupAvatarUrl: String = "",
    val adminIds: List<String> = emptyList(),
    val lastMessage: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageReadBy: List<String> = emptyList(),
    @ServerTimestamp val lastMessageTimestamp: Timestamp? = null,
    val typingUsers: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderAvatarUrl: String = "",
    val text: String = "",
    val mediaType: String = "none", // none, image, file, audio
    val mediaUrl: String = "",
    val mediaName: String = "",
    val mediaSize: Long = 0L,
    val replyToMessageId: String = "",
    val replyToText: String = "",
    val replyToSenderName: String = "",
    val status: String = "sent", // sent, delivered, read
    val readBy: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(), // userId -> emoji
    @get:PropertyName("isDeletedForEveryone")
    @PropertyName("isDeletedForEveryone")
    val isDeletedForEveryone: Boolean = false,
    val deletedForUserIds: List<String> = emptyList(),
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockedUser(
    @DocumentId val id: String = "",
    val blockerId: String = "",
    val blockedUserId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

sealed interface ProfileState {
    data object Loading : ProfileState
    data object Missing : ProfileState
    data class Ready(val profile: UserProfile) : ProfileState
    data class Error(val message: String) : ProfileState
}

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val callerAvatar: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val calleeAvatar: String = "",
    val conversationId: String = "",
    val callType: String = "audio", // audio, video
    val status: String = "ringing", // ringing, waiting, busy, accepted, rejected, ended, missed
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AudioChunk(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val seq: Int = 0,
    val payload: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoFrame(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val seq: Int = 0,
    val payload: String = "",
    val facingFront: Boolean = true,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatPrefs(
    @DocumentId val id: String = "",
    val userId: String = "",
    val archivedConversationIds: List<String> = emptyList(),
    val lockedConversationIds: List<String> = emptyList(),
    val lockPinHash: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class StudyCategory(val key: String, val label: String) {
    STUDY("study", "Subject"),
    FITNESS("fitness", "Fitness"),
    PROJECT("project", "Project");

    companion object {
        fun fromKey(key: String?): StudyCategory = entries.find { it.key == key } ?: STUDY
    }
}

@Keep
@IgnoreExtraProperties
data class StudyStatus(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val avatarUrl: String = "",
    val studying: Boolean = false,
    val currentSubject: String = "",
    val currentCategory: String = "study",
    val currentNote: String = "",
    val sessionStartedAtMs: Long = 0L,
    val todayStudySeconds: Long = 0L,
    val todayActivitySeconds: Long = 0L,
    val todayDateKey: String = "",
    val sharedWith: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudySubject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "study", // study, fitness, project
    val colorKey: String = "emerald",
    val dailyGoalMinutes: Int = 60,
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectName: String = "",
    val category: String = "study", // study, fitness, project
    val mode: String = "stopwatch", // stopwatch, countdown, pomodoro
    val topicName: String = "",
    val chapter: String = "",
    val objective: String = "",
    val note: String = "",
    val durationSeconds: Long = 0L,
    val startAtMs: Long = 0L,
    val endAtMs: Long = 0L,
    val recovered: Boolean = false,
    val dateKey: String = "",
    val sharedWith: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val avatarUrl: String = "",
    val noteText: String = "",
    val trackId: Long = 0L,
    val trackTitle: String = "",
    val artistName: String = "",
    val artworkUrl: String = "",
    val previewUrl: String = "",
    val expiresAtMs: Long = 0L,
    val sharedWith: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun StatusNote.isActiveAt(nowMs: Long = System.currentTimeMillis()): Boolean {
    return expiresAtMs > nowMs && (noteText.isNotBlank() || previewUrl.isNotBlank())
}
