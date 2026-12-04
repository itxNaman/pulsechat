package com.example.data.repository

import com.example.data.model.LeaderboardProfile
import com.example.data.model.RoomMemberPresence
import com.example.data.model.RoomPresenceStatus
import com.example.data.model.SharedStudyNote
import com.example.data.model.StudyGoal
import com.example.data.model.StudyGoalKind
import com.example.data.model.StudyLog
import com.example.data.model.StudyNote
import com.example.data.model.StudyNoteShareRef
import com.example.data.model.StudyPrivacySettings
import com.example.data.model.StudyRoom
import com.example.data.model.StudyTopic
import com.example.data.model.UserProfile
import com.example.util.OperationType
import com.example.util.StudoraEngine
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Calendar

class StudoraRepository(private val db: FirebaseFirestore) {

    private val auth = Firebase.auth

    private fun currentUserId(): String? = auth.currentUser?.uid

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in to access Focus Studio.")
    }

    private fun logStreamErrorIfSignedIn(
        error: Throwable,
        expectedUid: String,
        operationType: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    // --- Subjects & Topics ---

    suspend fun toggleSubjectArchived(subjectId: String, archived: Boolean): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("subjects").document(subjectId)
        return try {
            docRef.update("archived", archived).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeMyTopics(): Flow<List<StudyTopic>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val col = db.collection("users").document(uid).collection("topics")
        val snapshots = col.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyTopic::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedBy { it.name.lowercase() }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, col.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun addTopic(subjectId: String, subjectName: String, name: String): Result<Unit> {
        val uid = requireUserId()
        val cleanSubject = subjectName.trim().take(60)
        val cleanName = name.trim().take(100)
        require(cleanSubject.isNotEmpty()) { "Select a subject first." }
        require(cleanName.isNotEmpty()) { "Topic name cannot be empty." }

        val col = db.collection("users").document(uid).collection("topics")
        return try {
            val docRef = col.document()
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "subjectId" to subjectId.trim().take(128),
                    "subjectName" to cleanSubject,
                    "name" to cleanName,
                    "archived" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, col.path)
            Result.failure(e)
        }
    }

    suspend fun toggleTopicArchived(topicId: String, archived: Boolean): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("topics").document(topicId)
        return try {
            docRef.update("archived", archived).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteTopic(topicId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("topics").document(topicId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    // --- All Study Logs (History, Analytics, Streaks, Achievements) ---

    fun observeAllMyStudyLogs(): Flow<List<StudyLog>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val col = db.collection("users").document(uid).collection("studyLogs")
        val snapshots = col.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyLog::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { StudoraEngine.effectiveLogTimestampMs(it) }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, col.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun deleteStudyLog(logId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("studyLogs").document(logId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    // --- Private Notes & Revocable Snapshot Sharing ---

    fun observeMyNotes(): Flow<List<StudyNote>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val col = db.collection("users").document(uid).collection("studyNotes")
        val snapshots = col.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyNote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.updatedAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, col.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun saveStudyNote(
        noteId: String?,
        title: String,
        body: String,
        subjectName: String
    ): Result<String> {
        val uid = requireUserId()
        val cleanTitle = title.trim().take(120)
        val cleanBody = body.take(20_000)
        val cleanSubject = subjectName.trim().take(60)
        require(cleanTitle.isNotEmpty()) { "Note title cannot be empty." }

        val col = db.collection("users").document(uid).collection("studyNotes")
        return try {
            if (noteId.isNullOrBlank()) {
                val docRef = col.document()
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "body" to cleanBody,
                        "subjectName" to cleanSubject,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(docRef.id)
            } else {
                col.document(noteId).update(
                    mapOf(
                        "title" to cleanTitle,
                        "body" to cleanBody,
                        "subjectName" to cleanSubject,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(noteId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, col.path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyNote(noteId: String): Result<Unit> {
        val uid = requireUserId()
        val noteRef = db.collection("users").document(uid).collection("studyNotes").document(noteId)
        return try {
            val sharesSnap = db.collection("users").document(uid)
                .collection("noteShares")
                .whereEqualTo("noteId", noteId)
                .get()
                .await()

            val batch = db.batch()
            sharesSnap.documents.forEach { shareDoc ->
                val recipientUid = shareDoc.getString("recipientUid").orEmpty()
                if (recipientUid.isNotBlank()) {
                    val shareId = "${uid}~$noteId"
                    batch.delete(
                        db.collection("users").document(recipientUid)
                            .collection("sharedStudyNotes").document(shareId)
                    )
                }
                batch.delete(shareDoc.reference)
            }
            batch.delete(noteRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, noteRef.path)
            Result.failure(e)
        }
    }

    fun observeSharedWithMeNotes(): Flow<List<SharedStudyNote>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val col = db.collection("users").document(uid).collection("sharedStudyNotes")
        val snapshots = col.snapshots().map { snapshot ->
            snapshot.toObjects(
                SharedStudyNote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.sharedAt?.toDate()?.time ?: 0L }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, col.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    fun observeNoteShareRefs(): Flow<List<StudyNoteShareRef>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val col = db.collection("users").document(uid).collection("noteShares")
        val snapshots = col.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyNoteShareRef::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, col.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun shareNoteWithFriend(
        note: StudyNote,
        ownerProfile: UserProfile?,
        friendProfile: UserProfile
    ): Result<Unit> {
        val uid = requireUserId()
        require(note.id.isNotBlank()) { "Save the note before sharing it." }
        require(friendProfile.userId.isNotBlank() && friendProfile.userId != uid) {
            "Pick a valid friend to share with."
        }
        val recipientUid = friendProfile.userId
        val sharedCopyId = "${uid}~${note.id}"
        val shareRefId = "${note.id}_$recipientUid"

        val recipientDocRef = db.collection("users").document(recipientUid)
            .collection("sharedStudyNotes").document(sharedCopyId)
        val ownerTrackingRef = db.collection("users").document(uid)
            .collection("noteShares").document(shareRefId)

        return try {
            val batch = db.batch()
            batch.set(
                recipientDocRef,
                mapOf(
                    "ownerUid" to uid,
                    "ownerUsername" to (ownerProfile?.username ?: "").take(30),
                    "ownerDisplayName" to (ownerProfile?.displayName ?: "Friend").take(50),
                    "ownerAvatarUrl" to (ownerProfile?.avatarUrl ?: "").take(200_000),
                    "recipientUid" to recipientUid,
                    "noteId" to note.id,
                    "title" to note.title.trim().take(120),
                    "body" to note.body.take(20_000),
                    "subjectName" to note.subjectName.trim().take(60),
                    "sharedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                ownerTrackingRef,
                mapOf(
                    "ownerUid" to uid,
                    "noteId" to note.id,
                    "recipientUid" to recipientUid,
                    "recipientUsername" to friendProfile.username.take(30),
                    "recipientDisplayName" to friendProfile.displayName.take(50),
                    "recipientAvatarUrl" to friendProfile.avatarUrl.take(200_000),
                    "sharedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, recipientDocRef.path)
            Result.failure(e)
        }
    }

    suspend fun revokeNoteShare(noteId: String, recipientUid: String): Result<Unit> {
        val uid = requireUserId()
        val recipientDocRef = db.collection("users").document(recipientUid)
            .collection("sharedStudyNotes").document("${uid}~$noteId")
        val ownerTrackingRef = db.collection("users").document(uid)
            .collection("noteShares").document("${noteId}_$recipientUid")

        return try {
            val batch = db.batch()
            batch.delete(recipientDocRef)
            batch.delete(ownerTrackingRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, recipientDocRef.path)
            Result.failure(e)
        }
    }

    suspend fun removeSharedNoteCopy(shareId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
            .collection("sharedStudyNotes").document(shareId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    // --- Goals (Daily & Weekly) ---

    fun observeMyGoals(): Flow<List<StudyGoal>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val col = db.collection("users").document(uid).collection("studyGoals")
        val snapshots = col.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyGoal::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedWith(compareBy<StudyGoal> { it.archived }.thenBy { it.kind }.thenBy { it.title.lowercase() })
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, col.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun saveStudyGoal(
        goalId: String?,
        title: String,
        kind: StudyGoalKind,
        targetMinutes: Int,
        subjectName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val cleanTitle = title.trim().take(80)
        require(cleanTitle.isNotEmpty()) { "Goal title cannot be empty." }
        val maxMinutes = if (kind == StudyGoalKind.DAILY) 1440 else 10080
        val safeTarget = targetMinutes.coerceIn(5, maxMinutes)
        val cleanSubject = subjectName.trim().take(60)

        val col = db.collection("users").document(uid).collection("studyGoals")
        return try {
            if (goalId.isNullOrBlank()) {
                col.document().set(
                    mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "kind" to kind.key,
                        "targetMinutes" to safeTarget,
                        "subjectName" to cleanSubject,
                        "archived" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                col.document(goalId).update(
                    mapOf(
                        "title" to cleanTitle,
                        "kind" to kind.key,
                        "targetMinutes" to safeTarget,
                        "subjectName" to cleanSubject,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, col.path)
            Result.failure(e)
        }
    }

    suspend fun toggleGoalArchived(goalId: String, archived: Boolean): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("studyGoals").document(goalId)
        return try {
            docRef.update(
                mapOf(
                    "archived" to archived,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyGoal(goalId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("studyGoals").document(goalId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    // --- Study Privacy & Opt-In Leaderboard ---

    fun observeStudyPrivacy(): Flow<StudyPrivacySettings> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(StudyPrivacySettings(id = "studyPrivacy", userId = ""))
            return@flow
        }
        val docRef = db.collection("users").document(uid)
            .collection("private").document("studyPrivacy")
        val snapshots = docRef.snapshots().map { snapshot ->
            if (snapshot.exists()) {
                snapshot.toObject(
                    StudyPrivacySettings::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: StudyPrivacySettings(id = "studyPrivacy", userId = uid)
            } else {
                StudyPrivacySettings(id = "studyPrivacy", userId = uid)
            }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.GET, docRef.path)
            emit(StudyPrivacySettings(id = "studyPrivacy", userId = uid))
        }
        snapshots.collect { emit(it) }
    }

    suspend fun updateStudyPrivacy(
        settings: StudyPrivacySettings,
        myProfile: UserProfile?,
        allLogs: List<StudyLog>,
        friendUids: List<String>
    ): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
            .collection("private").document("studyPrivacy")
        return try {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "showActivityToFriends" to settings.showActivityToFriends,
                    "showStudyTime" to settings.showStudyTime,
                    "showTopics" to settings.showTopics,
                    "leaderboardOptIn" to settings.leaderboardOptIn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            syncLeaderboardSummary(
                optedIn = settings.leaderboardOptIn,
                myProfile = myProfile,
                allLogs = allLogs,
                friendUids = friendUids
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun syncLeaderboardSummary(
        optedIn: Boolean,
        myProfile: UserProfile?,
        allLogs: List<StudyLog>,
        friendUids: List<String>
    ): Result<Unit> {
        val uid = requireUserId()
        val nowMs = System.currentTimeMillis()
        val todayStartCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val min7Key = StudoraEngine.dateKeyForMillis(
            (todayStartCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis
        )
        val min30Key = StudoraEngine.dateKeyForMillis(
            (todayStartCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) }.timeInMillis
        )
        val last7Sec = allLogs.filter { it.dateKey >= min7Key }.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        val last30Sec = allLogs.filter { it.dateKey >= min30Key }.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        val sharedList = (listOf(uid) + friendUids).distinct().take(200)

        val docRef = db.collection("studyLeaderboards").document(uid)
        return try {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to (myProfile?.displayName ?: "PulseChat User").take(50),
                    "username" to (myProfile?.username ?: "").take(30),
                    "avatarUrl" to (myProfile?.avatarUrl ?: "avatar_emerald").take(200_000),
                    "optedIn" to optedIn,
                    "last7DaysSec" to last7Sec,
                    "last30DaysSec" to last30Sec,
                    "totalSessionsCount" to allLogs.size,
                    "sharedWith" to sharedList,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeFriendsLeaderboard(): Flow<List<LeaderboardProfile>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val ownDocFlow = db.collection("studyLeaderboards").document(uid)
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(
                        LeaderboardProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else null
            }
            .catch { e ->
                logStreamErrorIfSignedIn(e, uid, OperationType.GET, "studyLeaderboards/$uid")
                emit(null)
            }

        val friendsFlow = db.collection("studyLeaderboards")
            .whereEqualTo("optedIn", true)
            .whereArrayContains("sharedWith", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    LeaderboardProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { e ->
                logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "studyLeaderboards")
                emit(emptyList())
            }

        combine(ownDocFlow, friendsFlow) { own, friends ->
            val byId = linkedMapOf<String, LeaderboardProfile>()
            friends.forEach { byId[it.userId] = it }
            if (own != null) byId[own.userId] = own
            byId.values.toList()
        }.collect { emit(it) }
    }

    // --- Invite-Only Study Rooms & Live Presence ---

    fun observeMyStudyRooms(): Flow<List<StudyRoom>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val query = db.collection("studyRooms").whereArrayContains("members", uid)
        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyRoom::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedBy { it.name.lowercase() }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "studyRooms")
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun createStudyRoom(
        name: String,
        myProfile: UserProfile?,
        initialFriends: List<UserProfile>
    ): Result<String> {
        val uid = requireUserId()
        val cleanName = name.trim().take(40)
        require(cleanName.isNotEmpty()) { "Room name cannot be blank." }

        return try {
            val existingOwned = db.collection("studyRooms")
                .whereArrayContains("members", uid)
                .get()
                .await()
                .documents
                .count { it.getString("ownerUid") == uid }
            if (existingOwned >= 10) {
                return Result.failure(IllegalStateException("You can own at most 10 study rooms."))
            }

            val allUids = (listOf(uid) + initialFriends.map { it.userId }).distinct().take(20)
            val names = mutableMapOf(uid to (myProfile?.displayName ?: "You").take(50))
            val avatars = mutableMapOf(uid to (myProfile?.avatarUrl ?: "avatar_emerald").take(200_000))
            initialFriends.forEach { friend ->
                if (friend.userId in allUids) {
                    names[friend.userId] = friend.displayName.take(50)
                    avatars[friend.userId] = friend.avatarUrl.take(200_000)
                }
            }

            val docRef = db.collection("studyRooms").document()
            docRef.set(
                mapOf(
                    "name" to cleanName,
                    "ownerUid" to uid,
                    "members" to allUids,
                    "memberNames" to names,
                    "memberAvatars" to avatars,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "studyRooms")
            Result.failure(e)
        }
    }

    suspend fun inviteFriendToRoom(room: StudyRoom, friend: UserProfile): Result<Unit> {
        val uid = requireUserId()
        require(room.ownerUid == uid) { "Only the room owner can invite friends." }
        if (friend.userId in room.members) return Result.success(Unit)
        if (room.members.size >= 20) {
            return Result.failure(IllegalStateException("Room is full (max 20 members)."))
        }

        val updatedMembers = (room.members + friend.userId).distinct()
        val updatedNames = room.memberNames.toMutableMap().apply {
            this[friend.userId] = friend.displayName.take(50)
        }
        val updatedAvatars = room.memberAvatars.toMutableMap().apply {
            this[friend.userId] = friend.avatarUrl.take(200_000)
        }
        val docRef = db.collection("studyRooms").document(room.id)
        return try {
            docRef.update(
                mapOf(
                    "members" to updatedMembers,
                    "memberNames" to updatedNames,
                    "memberAvatars" to updatedAvatars
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun removeMemberFromRoom(room: StudyRoom, targetUid: String): Result<Unit> {
        val uid = requireUserId()
        require(room.ownerUid == uid && targetUid != uid) { "Only the room owner can remove other members." }
        val updatedMembers = room.members.filterNot { it == targetUid }
        val updatedNames = room.memberNames.filterKeys { it != targetUid }
        val updatedAvatars = room.memberAvatars.filterKeys { it != targetUid }
        val docRef = db.collection("studyRooms").document(room.id)
        return try {
            docRef.update(
                mapOf(
                    "members" to updatedMembers,
                    "memberNames" to updatedNames,
                    "memberAvatars" to updatedAvatars
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun leaveStudyRoom(room: StudyRoom): Result<Unit> {
        val uid = requireUserId()
        if (room.ownerUid == uid) {
            return deleteStudyRoom(room.id)
        }
        val docRef = db.collection("studyRooms").document(room.id)
        val presenceRef = docRef.collection("presence").document(uid)
        return try {
            runCatching { presenceRef.delete().await() }
            val updatedMembers = room.members.filterNot { it == uid }
            val updatedNames = room.memberNames.filterKeys { it != uid }
            val updatedAvatars = room.memberAvatars.filterKeys { it != uid }
            docRef.update(
                mapOf(
                    "members" to updatedMembers,
                    "memberNames" to updatedNames,
                    "memberAvatars" to updatedAvatars
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyRoom(roomId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("studyRooms").document(roomId)
        return try {
            runCatching { docRef.collection("presence").document(uid).delete().await() }
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeRoomPresence(roomId: String): Flow<List<RoomMemberPresence>> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val col = db.collection("studyRooms").document(roomId).collection("presence")
        val snapshots = col.whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    RoomMemberPresence::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { e ->
                logStreamErrorIfSignedIn(e, uid, OperationType.LIST, col.path)
                emit(emptyList())
            }
        snapshots.collect { emit(it) }
    }

    suspend fun updateRoomPresence(
        room: StudyRoom,
        myProfile: UserProfile?,
        status: RoomPresenceStatus,
        subjectName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("studyRooms").document(room.id)
            .collection("presence").document(uid)
        val memberUids = (listOf(uid) + room.members).distinct().take(20)
        return try {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to (myProfile?.displayName ?: "Friend").take(50),
                    "avatarUrl" to (myProfile?.avatarUrl ?: "avatar_emerald").take(200_000),
                    "status" to status.key,
                    "subjectName" to subjectName.trim().take(40),
                    "memberUids" to memberUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }
}
