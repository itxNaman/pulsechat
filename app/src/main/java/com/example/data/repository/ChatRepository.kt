package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.AudioChunk
import com.example.data.model.BlockedUser
import com.example.data.model.CallSession
import com.example.data.model.ChatMessage
import com.example.data.model.ChatPrefs
import com.example.data.model.Conversation
import com.example.data.model.FriendRequest
import com.example.data.model.MatchedContact
import com.example.data.model.PhoneDirectoryEntry
import com.example.data.model.ProfileState
import com.example.data.model.StatusNote
import com.example.data.model.StudyLog
import com.example.data.model.StudyStatus
import com.example.data.model.StudySubject
import com.example.data.model.UserProfile
import com.example.data.model.UsernameEntry
import com.example.data.model.VideoFrame
import com.example.data.model.isActiveAt
import com.example.data.music.SongTrack
import com.example.util.ContactsMatcher
import com.example.util.DevicePhoneContact
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ChatRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth
    private val profileCache = ConcurrentHashMap<String, UserProfile>()

    internal fun firestoreDb(): FirebaseFirestore = db

    fun currentUserId(): String? = auth.currentUser?.uid

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google to access PulseChat.")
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

    fun todayDateKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    // --- Profile & Username Registry ---

    fun observeCurrentUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
        val snapshots = docRef.snapshots().map { snapshot ->
            if (snapshot.exists()) {
                snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.also { profileCache[uid] = it }
            } else {
                null
            }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.GET, docRef.path)
            emit(null)
        }
        snapshots.collect { emit(it) }
    }

    fun observeCurrentUserProfileState(): Flow<ProfileState> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(ProfileState.Missing)
            return@flow
        }
        val docRef = db.collection("users").document(uid)
        val snapshots = docRef.snapshots().map { snapshot ->
            if (!snapshot.exists()) {
                ProfileState.Missing
            } else {
                val profile = snapshot.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (profile == null || profile.username.isBlank()) {
                    ProfileState.Missing
                } else {
                    profileCache[uid] = profile
                    ProfileState.Ready(profile)
                }
            }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.GET, docRef.path)
            emit(
                ProfileState.Error(
                    e.localizedMessage ?: "Unable to connect to cloud database. Check your connection and try again."
                )
            )
        }
        snapshots.collect { emit(it) }
    }

    suspend fun getUserProfile(userId: String, forceRefresh: Boolean = false): Result<UserProfile?> {
        if (!forceRefresh) {
            profileCache[userId]?.let { return Result.success(it) }
        }
        val docRef = db.collection("users").document(userId)
        return try {
            val snapshot = docRef.get().await()
            val profile = if (snapshot.exists()) {
                snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.also { profileCache[userId] = it }
            } else {
                null
            }
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docRef.path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = currentUserId()
        if (uid == null) {
            emit(null)
            return@flow
        }
        val docRef = db.collection("users").document(userId)
        val snapshots = docRef.snapshots().map { snapshot ->
            if (snapshot.exists()) {
                snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.also { profileCache[userId] = it }
            } else {
                null
            }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.GET, docRef.path)
            emit(null)
        }
        snapshots.collect { emit(it) }
    }

    fun observeUsersProfiles(userIds: List<String>): Flow<Map<String, UserProfile>> = callbackFlow {
        val distinctIds = userIds.filter { it.isNotBlank() }.distinct().take(40)
        if (distinctIds.isEmpty()) {
            trySend(emptyMap())
            awaitClose { }
            return@callbackFlow
        }
        val map = ConcurrentHashMap<String, UserProfile>()
        distinctIds.forEach { id -> profileCache[id]?.let { map[id] = it } }
        if (map.isNotEmpty()) trySend(map.toMap())

        val registrations = mutableListOf<ListenerRegistration>()
        distinctIds.forEach { targetId ->
            val reg = db.collection("users").document(targetId)
                .addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        snap.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { profile ->
                            profileCache[targetId] = profile
                            map[targetId] = profile
                            trySend(map.toMap())
                        }
                    }
                }
            registrations.add(reg)
        }
        awaitClose {
            registrations.forEach { it.remove() }
        }
    }

    suspend fun isUsernameAvailable(username: String): Boolean {
        val clean = username.trim().lowercase()
        if (clean.length < 3) return false
        val uid = auth.currentUser?.uid
        return try {
            val snap = db.collection("usernames").document(clean).get().await()
            !snap.exists() || snap.getString("userId") == uid
        } catch (_: Exception) {
            true
        }
    }

    suspend fun findUserByUsername(username: String): Result<UserProfile?> {
        val cleanUsername = username.trim().lowercase().removePrefix("@")
        if (cleanUsername.length < 3) {
            return Result.success(null)
        }
        val usernameDocRef = db.collection("usernames").document(cleanUsername)
        return try {
            val usernameSnap = usernameDocRef.get().await()
            if (!usernameSnap.exists()) {
                return Result.success(null)
            }
            val entry = usernameSnap.toObject(
                UsernameEntry::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            if (entry == null || entry.userId.isBlank()) {
                return Result.success(null)
            }
            getUserProfile(entry.userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, usernameDocRef.path)
            Result.failure(e)
        }
    }

    suspend fun getMyPrivatePhoneNumber(): String {
        val uid = auth.currentUser?.uid ?: return ""
        return try {
            val snap = db.collection("users").document(uid)
                .collection("private").document("phoneConfig")
                .get()
                .await()
            snap.getString("phoneNumber").orEmpty()
        } catch (_: Exception) {
            auth.currentUser?.phoneNumber.orEmpty()
        }
    }

    suspend fun saveUserPhoneNumber(rawPhoneNumber: String): Result<Unit> {
        val uid = requireUserId()
        val trimmed = rawPhoneNumber.trim()
        val privateDocRef = db.collection("users").document(uid)
            .collection("private").document("phoneConfig")

        return try {
            val oldHashes = try {
                @Suppress("UNCHECKED_CAST")
                privateDocRef.get().await().get("hashes") as? List<String> ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }

            val newHashes = if (trimmed.isBlank()) {
                emptyList()
            } else {
                ContactsMatcher.phoneHashesForInput(trimmed)
            }

            if (trimmed.isNotBlank() && newHashes.isEmpty()) {
                return Result.failure(IllegalArgumentException("Enter a valid phone number (with country code, e.g. +919876543210)."))
            }

            val batch = db.batch()
            val toDelete = oldHashes.filter { !newHashes.contains(it) }
            toDelete.forEach { oldHash ->
                batch.delete(db.collection("phoneDirectory").document(oldHash))
            }
            newHashes.forEach { hash ->
                batch.set(
                    db.collection("phoneDirectory").document(hash),
                    mapOf(
                        "phoneHash" to hash,
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                privateDocRef,
                mapOf(
                    "userId" to uid,
                    "phoneNumber" to trimmed,
                    "hashes" to newHashes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, privateDocRef.path)
            Result.failure(e)
        }
    }

    suspend fun matchContactsOnPulseChat(contacts: List<DevicePhoneContact>): Result<List<MatchedContact>> {
        val uid = requireUserId()
        if (contacts.isEmpty()) return Result.success(emptyList())
        return try {
            val matchedByUserId = linkedMapOf<String, String>() // userId -> contactName
            // Check contacts in parallel batches of 25
            contacts.chunked(25).forEach { chunk ->
                coroutineScope {
                    chunk.map { contact ->
                        async {
                            for (hash in contact.candidateHashes) {
                                val snap = try {
                                    db.collection("phoneDirectory").document(hash).get().await()
                                } catch (_: Exception) {
                                    null
                                }
                                val entry = snap?.toObject(
                                    PhoneDirectoryEntry::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )
                                if (entry != null && entry.userId.isNotBlank() && entry.userId != uid) {
                                    synchronized(matchedByUserId) {
                                        matchedByUserId.putIfAbsent(entry.userId, contact.displayName)
                                    }
                                    break
                                }
                            }
                        }
                    }.awaitAll()
                }
            }

            val results = coroutineScope {
                matchedByUserId.entries.map { (matchedUid, contactName) ->
                    async {
                        val profile = getUserProfile(matchedUid).getOrNull()
                        if (profile != null) MatchedContact(contactName = contactName, profile = profile) else null
                    }
                }.awaitAll().filterNotNull()
            }.sortedBy { it.contactName.lowercase() }

            Result.success(results)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "phoneDirectory")
            Result.failure(e)
        }
    }

    suspend fun saveUserProfile(
        username: String,
        displayName: String,
        bio: String,
        avatarUrl: String
    ): Result<Unit> {
        val uid = requireUserId()
        val cleanUsername = username.trim().lowercase()
        require(cleanUsername.length in 3..30) { "Username must be 3-30 characters" }
        require(displayName.isNotBlank()) { "Display name cannot be empty" }

        val userDocRef = db.collection("users").document(uid)
        val usernameDocRef = db.collection("usernames").document(cleanUsername)

        return try {
            val existingUserSnap = userDocRef.get().await()
            val isNewUser = !existingUserSnap.exists()
            val oldUsername = if (existingUserSnap.exists()) existingUserSnap.getString("username") else null

            if (isNewUser || oldUsername != cleanUsername) {
                val claimCheck = usernameDocRef.get().await()
                if (claimCheck.exists() && claimCheck.getString("userId") != uid) {
                    return Result.failure(IllegalStateException("Username '@$cleanUsername' is already taken."))
                }
                usernameDocRef.set(
                    mapOf(
                        "username" to cleanUsername,
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                if (!oldUsername.isNullOrBlank() && oldUsername != cleanUsername) {
                    try {
                        db.collection("usernames").document(oldUsername).delete().await()
                    } catch (_: Exception) {
                    }
                }
            }

            if (isNewUser) {
                userDocRef.set(
                    mapOf(
                        "userId" to uid,
                        "username" to cleanUsername,
                        "displayName" to displayName.trim(),
                        "bio" to bio.trim(),
                        "avatarUrl" to avatarUrl.trim(),
                        "status" to "online",
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                userDocRef.update(
                    mapOf(
                        "username" to cleanUsername,
                        "displayName" to displayName.trim(),
                        "bio" to bio.trim(),
                        "avatarUrl" to avatarUrl.trim(),
                        "status" to "online",
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val cleanDisplay = displayName.trim()
            val cleanAvatar = avatarUrl.trim()

            profileCache[uid] = UserProfile(
                id = uid,
                userId = uid,
                username = cleanUsername,
                displayName = cleanDisplay,
                bio = bio.trim(),
                avatarUrl = cleanAvatar,
                status = "online"
            )

            if (!isNewUser) {
                propagateProfileIdentity(uid, cleanUsername, cleanDisplay, cleanAvatar)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userDocRef.path)
            Result.failure(e)
        }
    }

    private suspend fun propagateProfileIdentity(
        uid: String,
        username: String,
        displayName: String,
        avatarUrl: String
    ) {
        try {
            val statusRef = db.collection("studyStatuses").document(uid)
            val statusSnap = statusRef.get().await()
            if (statusSnap.exists()) {
                statusRef.update(
                    mapOf(
                        "displayName" to displayName,
                        "username" to username,
                        "avatarUrl" to avatarUrl,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (_: Exception) {
        }

        try {
            val convSnap = db.collection("conversations")
                .whereArrayContains("participants", uid)
                .get()
                .await()
            convSnap.documents.chunked(200).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.update(
                        doc.reference,
                        mapOf(
                            "participantNames.$uid" to displayName,
                            "participantAvatars.$uid" to avatarUrl,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun updatePresence(status: String) {
        val uid = auth.currentUser?.uid ?: return
        val docRef = db.collection("users").document(uid)
        try {
            docRef.update(
                mapOf(
                    "status" to status,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
        }
    }

    // --- Friend Requests & Friends ---

    suspend fun sendFriendRequest(targetUser: UserProfile): Result<Unit> {
        val uid = requireUserId()
        require(uid != targetUser.userId) { "You cannot send a friend request to yourself." }

        val myProfile = getUserProfile(uid).getOrNull()
            ?: return Result.failure(IllegalStateException("Please set up your profile first."))

        val requestId = "${uid}_to_${targetUser.userId}"
        val reverseRequestId = "${targetUser.userId}_to_${uid}"
        val reqDocRef = db.collection("friendRequests").document(requestId)
        val reverseDocRef = db.collection("friendRequests").document(reverseRequestId)

        return try {
            val existing = reqDocRef.get().await()
            val existingStatus = if (existing.exists()) existing.getString("status") else null
            if (existingStatus == "pending") {
                return Result.failure(IllegalStateException("A pending friend request already exists."))
            }
            if (existingStatus == "accepted") {
                return Result.failure(IllegalStateException("You are already connected with @${targetUser.username}."))
            }

            val reverseSnap = try { reverseDocRef.get().await() } catch (_: Exception) { null }
            val reverseStatus = if (reverseSnap != null && reverseSnap.exists()) reverseSnap.getString("status") else null
            if (reverseStatus == "pending") {
                return respondToFriendRequest(reverseRequestId, accept = true)
            }
            if (reverseStatus == "accepted") {
                return Result.failure(IllegalStateException("You are already connected with @${targetUser.username}."))
            }

            if (existing.exists() && existingStatus == "rejected") {
                reqDocRef.update(
                    mapOf(
                        "status" to "pending",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                reqDocRef.set(
                    mapOf(
                        "fromUserId" to uid,
                        "fromUsername" to myProfile.username,
                        "fromDisplayName" to myProfile.displayName,
                        "fromAvatarUrl" to myProfile.avatarUrl,
                        "toUserId" to targetUser.userId,
                        "toUsername" to targetUser.username,
                        "status" to "pending",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reqDocRef.path)
            Result.failure(e)
        }
    }

    fun observeIncomingFriendRequests(): Flow<List<FriendRequest>> = flow {
        val uid = requireUserId()
        val query = db.collection("friendRequests")
            .whereEqualTo("toUserId", uid)
        val path = "friendRequests"
        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                FriendRequest::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).filter { it.status == "pending" }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    fun observeOutgoingFriendRequests(): Flow<List<FriendRequest>> = flow {
        val uid = requireUserId()
        val query = db.collection("friendRequests")
            .whereEqualTo("fromUserId", uid)
        val path = "friendRequests"
        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                FriendRequest::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun respondToFriendRequest(requestId: String, accept: Boolean): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("friendRequests").document(requestId)

        return try {
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.failure(IllegalStateException("Friend request not found."))
            }
            val request = snapshot.toObject(
                FriendRequest::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                ?: return Result.failure(IllegalStateException("Could not parse request."))

            require(request.toUserId == uid) { "Only the recipient can respond to this request." }
            if (request.status == "accepted" && accept) {
                return Result.success(Unit)
            }
            if (request.status != "pending") {
                return Result.failure(IllegalStateException("This request was already ${request.status}."))
            }

            val newStatus = if (accept) "accepted" else "rejected"
            docRef.update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (accept) {
                val senderProfile = getUserProfile(request.fromUserId).getOrNull()
                    ?: UserProfile(
                        userId = request.fromUserId,
                        username = request.fromUsername,
                        displayName = request.fromDisplayName.ifBlank { request.fromUsername },
                        avatarUrl = request.fromAvatarUrl
                    )
                startDirectConversation(senderProfile)
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    // --- Conversations ---

    fun observeConversations(): Flow<List<Conversation>> = flow {
        val uid = requireUserId()
        val query = db.collection("conversations")
            .whereArrayContains("participants", uid)
        val path = "conversations"

        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                Conversation::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .sortedByDescending { it.lastMessageTimestamp ?: it.updatedAt ?: it.createdAt }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun startDirectConversation(friendUser: UserProfile): Result<String> {
        val uid = requireUserId()
        val myProfile = getUserProfile(uid).getOrNull()
            ?: return Result.failure(IllegalStateException("User profile missing"))

        val sortedUids = listOf(uid, friendUser.userId).sorted()
        val convId = "dm_${sortedUids[0]}_${sortedUids[1]}"
        val docRef = db.collection("conversations").document(convId)

        return try {
            val existing = docRef.get().await()
            if (!existing.exists()) {
                docRef.set(
                    mapOf(
                        "type" to "direct",
                        "participants" to sortedUids,
                        "participantNames" to mapOf(
                            uid to myProfile.displayName,
                            friendUser.userId to friendUser.displayName
                        ),
                        "participantAvatars" to mapOf(
                            uid to myProfile.avatarUrl,
                            friendUser.userId to friendUser.avatarUrl
                        ),
                        "title" to friendUser.displayName,
                        "lastMessage" to "Conversation started",
                        "lastMessageSenderId" to uid,
                        "lastMessageReadBy" to listOf(uid),
                        "lastMessageTimestamp" to FieldValue.serverTimestamp(),
                        "typingUsers" to emptyList<String>(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun createGroupConversation(
        title: String,
        participantProfiles: List<UserProfile>
    ): Result<String> {
        val uid = requireUserId()
        val myProfile = getUserProfile(uid).getOrNull()
            ?: return Result.failure(IllegalStateException("User profile missing"))

        require(title.trim().isNotBlank()) { "Group name cannot be blank." }

        val allProfiles = (participantProfiles + myProfile).distinctBy { it.userId }
        val participantIds = allProfiles.map { it.userId }
        val namesMap = allProfiles.associate { it.userId to it.displayName }
        val avatarsMap = allProfiles.associate { it.userId to it.avatarUrl }

        val convRef = db.collection("conversations").document()
        val convId = convRef.id

        return try {
            convRef.set(
                mapOf(
                    "type" to "group",
                    "participants" to participantIds,
                    "participantNames" to namesMap,
                    "participantAvatars" to avatarsMap,
                    "title" to title.trim(),
                    "groupAvatarUrl" to "",
                    "adminIds" to listOf(uid),
                    "lastMessage" to "Group created",
                    "lastMessageSenderId" to uid,
                    "lastMessageReadBy" to listOf(uid),
                    "lastMessageTimestamp" to FieldValue.serverTimestamp(),
                    "typingUsers" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            sendMessage(
                conversationId = convId,
                text = "${myProfile.displayName} created group '$title'",
                mediaType = "none",
                knownParticipants = participantIds
            )

            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, convRef.path)
            Result.failure(e)
        }
    }

    // --- Messages (Optimized Single-Round-Trip WriteBatch) ---

    fun observeMessages(conversationId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        val messagesRef = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)

        val snapshots = messagesRef.snapshots().map { snapshot ->
            snapshot.toObjects(
                ChatMessage::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).filter { msg ->
                !msg.deletedForUserIds.contains(uid)
            }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "conversations/$conversationId/messages")
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun sendMessage(
        conversationId: String,
        text: String,
        mediaType: String = "none",
        mediaUrl: String = "",
        mediaName: String = "",
        mediaSize: Long = 0L,
        replyToMessageId: String = "",
        replyToText: String = "",
        replyToSenderName: String = "",
        knownParticipants: List<String>? = null
    ): Result<String> {
        val uid = requireUserId()
        val myProfile = profileCache[uid] ?: getUserProfile(uid).getOrNull()
            ?: return Result.failure(IllegalStateException("User profile missing"))

        val convRef = db.collection("conversations").document(conversationId)
        val participants = if (!knownParticipants.isNullOrEmpty()) {
            knownParticipants
        } else {
            val convSnap = convRef.get().await()
            if (!convSnap.exists()) {
                return Result.failure(IllegalStateException("Conversation does not exist."))
            }
            (convSnap.get("participants") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        }
        require(participants.contains(uid)) { "You are not a participant in this conversation." }

        val msgRef = convRef.collection("messages").document()
        val msgId = msgRef.id

        val payload = mutableMapOf<String, Any>(
            "conversationId" to conversationId,
            "senderId" to uid,
            "senderName" to myProfile.displayName,
            "senderAvatarUrl" to myProfile.avatarUrl,
            "text" to text.trim(),
            "mediaType" to mediaType,
            "status" to "sent",
            "readBy" to listOf(uid),
            "reactions" to emptyMap<String, String>(),
            "isDeletedForEveryone" to false,
            "deletedForUserIds" to emptyList<String>(),
            "memberUids" to participants,
            "createdAt" to FieldValue.serverTimestamp()
        )

        if (mediaUrl.isNotBlank()) payload["mediaUrl"] = mediaUrl
        if (mediaName.isNotBlank()) payload["mediaName"] = mediaName
        if (mediaSize > 0) payload["mediaSize"] = mediaSize
        if (replyToMessageId.isNotBlank()) {
            payload["replyToMessageId"] = replyToMessageId
            payload["replyToText"] = replyToText.take(100)
            payload["replyToSenderName"] = replyToSenderName
        }

        val snippet = when (mediaType) {
            "image" -> if (text.isNotBlank()) "📷 $text" else "📷 Photo"
            "audio" -> "🎤 Voice message"
            "file" -> "📄 ${mediaName.ifBlank { "Document" }}"
            else -> text.take(80)
        }

        return try {
            val batch = db.batch()
            batch.set(msgRef, payload)
            batch.update(
                convRef,
                mapOf(
                    "lastMessage" to snippet,
                    "lastMessageSenderId" to uid,
                    "lastMessageReadBy" to listOf(uid),
                    "lastMessageTimestamp" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun markConversationMessagesDelivered(conversationId: String) {
        val uid = auth.currentUser?.uid ?: return
        try {
            val messagesCol = db.collection("conversations")
                .document(conversationId)
                .collection("messages")
            val snap = messagesCol.whereEqualTo("status", "sent").get().await()
            val toDeliver = snap.documents.filter { doc ->
                val sender = doc.getString("senderId")
                !sender.isNullOrBlank() && sender != uid
            }
            toDeliver.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.update(doc.reference, "status", "delivered")
                }
                batch.commit().await()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun markMessagesRead(conversationId: String, messageIds: List<String>) {
        val uid = auth.currentUser?.uid ?: return
        try {
            val convRef = db.collection("conversations").document(conversationId)
            val messagesCol = convRef.collection("messages")
            if (messageIds.isEmpty()) {
                convRef.update("lastMessageReadBy", FieldValue.arrayUnion(uid)).await()
                return
            }
            messageIds.chunked(399).forEachIndexed { idx, chunk ->
                val batch = db.batch()
                if (idx == 0) {
                    batch.update(convRef, "lastMessageReadBy", FieldValue.arrayUnion(uid))
                }
                chunk.forEach { msgId ->
                    batch.update(
                        messagesCol.document(msgId),
                        mapOf(
                            "status" to "read",
                            "readBy" to FieldValue.arrayUnion(uid)
                        )
                    )
                }
                batch.commit().await()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun markConversationLastMessageRead(conversationId: String) {
        val uid = auth.currentUser?.uid ?: return
        try {
            db.collection("conversations").document(conversationId)
                .update("lastMessageReadBy", FieldValue.arrayUnion(uid))
                .await()
        } catch (_: Exception) {
        }
    }

    suspend fun toggleReaction(conversationId: String, messageId: String, emoji: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .document(messageId)

        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) return Result.failure(IllegalStateException("Message not found"))
            val reactions = (snap.get("reactions") as? Map<*, *>)?.mapNotNull { (k, v) ->
                if (k is String && v is String) k to v else null
            }?.toMap()?.toMutableMap() ?: mutableMapOf()

            if (reactions[uid] == emoji) {
                reactions.remove(uid)
            } else {
                reactions[uid] = emoji
            }

            docRef.update("reactions", reactions).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(conversationId: String, messageId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .document(messageId)

        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) return Result.failure(IllegalStateException("Message not found"))
            val senderId = snap.getString("senderId")
            require(senderId == uid) { "Only the author can delete this message for everyone." }

            docRef.update(
                mapOf(
                    "isDeletedForEveryone" to true,
                    "text" to "This message was deleted."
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

    suspend fun deleteMessageForMe(conversationId: String, messageId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .document(messageId)

        return try {
            docRef.update("deletedForUserIds", FieldValue.arrayUnion(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setTypingStatus(conversationId: String, isTyping: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        val docRef = db.collection("conversations").document(conversationId)

        try {
            if (isTyping) {
                docRef.update("typingUsers", FieldValue.arrayUnion(uid)).await()
            } else {
                docRef.update("typingUsers", FieldValue.arrayRemove(uid)).await()
            }
        } catch (_: Exception) {
        }
    }

    // --- Blocked Users ---

    suspend fun blockUser(targetUserId: String): Result<Unit> {
        val uid = requireUserId()
        val docId = "${uid}_$targetUserId"
        val docRef = db.collection("blockedUsers").document(docId)

        return try {
            docRef.set(
                mapOf(
                    "blockerId" to uid,
                    "blockedUserId" to targetUserId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun unblockUser(targetUserId: String): Result<Unit> {
        val uid = requireUserId()
        val docId = "${uid}_$targetUserId"
        val docRef = db.collection("blockedUsers").document(docId)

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

    fun observeBlockedUsers(): Flow<List<BlockedUser>> = flow {
        val uid = requireUserId()
        val query = db.collection("blockedUsers").whereEqualTo("blockerId", uid)
        val path = "blockedUsers"

        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                BlockedUser::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    // --- Real-Time Voice Calling ---

    suspend fun startCall(
        calleeId: String,
        calleeName: String,
        calleeAvatar: String,
        conversationId: String = "",
        callType: String = "audio"
    ): Result<String> {
        val uid = requireUserId()
        require(uid != calleeId) { "You cannot call yourself." }
        val myProfile = profileCache[uid] ?: getUserProfile(uid).getOrNull()
            ?: return Result.failure(IllegalStateException("User profile missing"))

        val callRef = db.collection("calls").document()
        val callId = callRef.id

        return try {
            callRef.set(
                mapOf(
                    "callerId" to uid,
                    "callerName" to myProfile.displayName,
                    "callerAvatar" to myProfile.avatarUrl,
                    "calleeId" to calleeId,
                    "calleeName" to calleeName,
                    "calleeAvatar" to calleeAvatar,
                    "conversationId" to conversationId,
                    "callType" to callType,
                    "status" to "ringing",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(callId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, callRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateCallStatus(callId: String, status: String): Result<Unit> {
        requireUserId()
        val docRef = db.collection("calls").document(callId)
        return try {
            docRef.update(
                mapOf(
                    "status" to status,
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

    fun observeIncomingCalls(): Flow<List<CallSession>> = flow {
        val uid = requireUserId()
        val query = db.collection("calls").whereEqualTo("calleeId", uid)
        val snapshots = query.snapshots().map { snapshot ->
            val nowMs = System.currentTimeMillis()
            snapshot.toObjects(
                CallSession::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .filter { call ->
                    val createdMs = call.createdAt?.toDate()?.time
                    (call.status == "ringing" || call.status == "waiting") &&
                        (createdMs == null || (nowMs - createdMs) <= 120_000L)
                }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "calls")
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    fun observeCallHistory(): Flow<List<CallSession>> = flow {
        val uid = requireUserId()
        val outgoingFlow = db.collection("calls")
            .whereEqualTo("callerId", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { e ->
                logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "calls")
                emit(emptyList())
            }
        val incomingFlow = db.collection("calls")
            .whereEqualTo("calleeId", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { e ->
                logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "calls")
                emit(emptyList())
            }
        combine(outgoingFlow, incomingFlow) { outList, inList ->
            (outList + inList)
                .distinctBy { it.id }
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        }.collect { emit(it) }
    }

    fun observeCallSession(callId: String): Flow<CallSession?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("calls").document(callId)
        val snapshots = docRef.snapshots().map { snapshot ->
            if (snapshot.exists()) {
                snapshot.toObject(
                    CallSession::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } else null
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.GET, docRef.path)
            emit(null)
        }
        snapshots.collect { emit(it) }
    }

    suspend fun sendCallAudioChunk(
        callId: String,
        seq: Int,
        payload: String,
        memberUids: List<String>
    ) {
        val uid = auth.currentUser?.uid ?: return
        val chunkRef = db.collection("calls")
            .document(callId)
            .collection("audioChunks")
            .document()
        try {
            chunkRef.set(
                mapOf(
                    "senderId" to uid,
                    "seq" to seq,
                    "payload" to payload,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
        }
    }

    fun observeCallAudioChunks(callId: String): Flow<List<AudioChunk>> = flow {
        val uid = requireUserId()
        val query = db.collection("calls")
            .document(callId)
            .collection("audioChunks")
            .whereArrayContains("memberUids", uid)

        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                AudioChunk::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .filter { it.senderId != uid }
                .sortedBy { it.seq }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "calls/$callId/audioChunks")
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun sendCallVideoFrame(
        callId: String,
        seq: Int,
        payload: String,
        facingFront: Boolean,
        memberUids: List<String>
    ) {
        val uid = auth.currentUser?.uid ?: return
        val frameRef = db.collection("calls")
            .document(callId)
            .collection("videoFrames")
            .document("${uid}_${seq % 8}")
        try {
            frameRef.set(
                mapOf(
                    "senderId" to uid,
                    "seq" to seq,
                    "payload" to payload,
                    "facingFront" to facingFront,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
        }
    }

    fun observeRemoteVideoFrame(callId: String): Flow<VideoFrame?> = flow {
        val uid = requireUserId()
        val query = db.collection("calls")
            .document(callId)
            .collection("videoFrames")
            .whereArrayContains("memberUids", uid)

        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                VideoFrame::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .filter { it.senderId != uid }
                .maxByOrNull { it.seq }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "calls/$callId/videoFrames")
            emit(null)
        }
        snapshots.collect { emit(it) }
    }

    // --- Private Chat Preferences (Archive & Quick Chat Lock) ---

    fun observeChatPrefs(): Flow<ChatPrefs> = flow {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
            .collection("private").document("chatPrefs")
        val snapshots = docRef.snapshots().map { snap ->
            if (snap.exists()) {
                snap.toObject(ChatPrefs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: ChatPrefs(userId = uid)
            } else {
                ChatPrefs(userId = uid)
            }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.GET, docRef.path)
            emit(ChatPrefs(userId = uid))
        }
        snapshots.collect { emit(it) }
    }

    suspend fun setConversationArchived(conversationId: String, archived: Boolean): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
            .collection("private").document("chatPrefs")
        return try {
            val snap = docRef.get().await()
            val current = if (snap.exists()) {
                (snap.get("archivedConversationIds") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            } else emptyList()
            val updated = if (archived) (current + conversationId).distinct() else current.filter { it != conversationId }
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "archivedConversationIds" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setConversationLocked(conversationId: String, locked: Boolean): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
            .collection("private").document("chatPrefs")
        return try {
            val snap = docRef.get().await()
            val current = if (snap.exists()) {
                (snap.get("lockedConversationIds") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            } else emptyList()
            val updated = if (locked) (current + conversationId).distinct() else current.filter { it != conversationId }
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "lockedConversationIds" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveLockPinHash(rawPin: String): Result<String> {
        val uid = requireUserId()
        val hash = hashChatLockPin(rawPin)
        val docRef = db.collection("users").document(uid)
            .collection("private").document("chatPrefs")
        return try {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "lockPinHash" to hash,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
            Result.success(hash)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    fun hashChatLockPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest("pulsechat_lock_${pin.trim()}".toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    // --- Library: Custom Subjects, Fitness, Projects, Live Timer & Daily Logs ---

    fun observeFriendsStudyStatuses(): Flow<List<StudyStatus>> = flow {
        val uid = requireUserId()
        val query = db.collection("studyStatuses")
            .whereArrayContains("sharedWith", uid)

        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyStatus::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .sortedWith(
                    compareByDescending<StudyStatus> { it.studying }
                        .thenByDescending { it.todayStudySeconds + it.todayActivitySeconds }
                )
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "studyStatuses")
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    fun observeMySubjects(): Flow<List<StudySubject>> = flow {
        val uid = requireUserId()
        val ref = db.collection("users").document(uid).collection("subjects")
        val snapshots = ref.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudySubject::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .sortedBy { it.name.lowercase() }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, ref.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun addStudySubject(
        name: String,
        category: String,
        colorKey: String = "emerald",
        dailyGoalMinutes: Int = 60
    ): Result<Unit> {
        val uid = requireUserId()
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 60) { "Name must be 1-60 characters." }

        val docRef = db.collection("users").document(uid).collection("subjects").document()
        return try {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "category" to category,
                    "colorKey" to colorKey,
                    "dailyGoalMinutes" to dailyGoalMinutes.coerceIn(0, 1440),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudySubject(subjectId: String): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid).collection("subjects").document(subjectId)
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

    fun observeStudyLogsForUser(
        targetUserId: String,
        dateKey: String = todayDateKey()
    ): Flow<List<StudyLog>> = flow {
        val uid = requireUserId()
        val baseRef = db.collection("users").document(targetUserId).collection("studyLogs")
        val query = if (targetUserId == uid) {
            baseRef
        } else {
            baseRef.whereArrayContains("sharedWith", uid)
        }

        val snapshots = query.snapshots().map { snapshot ->
            snapshot.toObjects(
                StudyLog::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .filter { it.dateKey == dateKey }
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, baseRef.path)
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun updateLiveStudyPresence(
        studying: Boolean,
        subjectName: String,
        category: String,
        note: String,
        sessionStartedAtMs: Long,
        friendUids: List<String>
    ): Result<Unit> {
        val uid = requireUserId()
        val myProfile = profileCache[uid] ?: getUserProfile(uid).getOrNull()
        val dateKey = todayDateKey()
        val statusRef = db.collection("studyStatuses").document(uid)
        val sharedList = (friendUids + uid).distinct().take(200)

        return try {
            val existing = statusRef.get().await()
            val prevDate = if (existing.exists()) existing.getString("todayDateKey") else null
            val existingStudySec = if (existing.exists() && prevDate == dateKey) {
                (existing.get("todayStudySeconds") as? Number)?.toLong() ?: 0L
            } else 0L
            val existingActSec = if (existing.exists() && prevDate == dateKey) {
                (existing.get("todayActivitySeconds") as? Number)?.toLong() ?: 0L
            } else 0L

            statusRef.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to (myProfile?.displayName ?: "PulseChat User"),
                    "username" to (myProfile?.username ?: ""),
                    "avatarUrl" to (myProfile?.avatarUrl ?: "avatar_emerald"),
                    "studying" to studying,
                    "currentSubject" to subjectName.take(60),
                    "currentCategory" to category,
                    "currentNote" to note.take(200),
                    "sessionStartedAtMs" to sessionStartedAtMs,
                    "todayStudySeconds" to existingStudySec,
                    "todayActivitySeconds" to existingActSec,
                    "todayDateKey" to dateKey,
                    "sharedWith" to sharedList,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, statusRef.path)
            Result.failure(e)
        }
    }

    suspend fun logCompletedStudySession(
        subjectName: String,
        category: String,
        note: String,
        durationSeconds: Long,
        friendUids: List<String>,
        mode: String = "stopwatch",
        topicName: String = "",
        chapter: String = "",
        objective: String = "",
        startAtMs: Long = 0L,
        endAtMs: Long = System.currentTimeMillis(),
        recovered: Boolean = false
    ): Result<Unit> {
        val uid = requireUserId()
        val cleanSubject = subjectName.trim().take(60)
        require(cleanSubject.isNotEmpty()) { "Subject or activity name cannot be blank." }
        val safeDuration = durationSeconds.coerceIn(1L, 86400L)
        val cleanMode = if (mode in listOf("stopwatch", "countdown", "pomodoro")) mode else "stopwatch"
        val dateKey = todayDateKey()
        val myProfile = profileCache[uid] ?: getUserProfile(uid).getOrNull()
        val sharedList = (friendUids + uid).distinct().take(200)

        val statusRef = db.collection("studyStatuses").document(uid)
        val logRef = db.collection("users").document(uid).collection("studyLogs").document()

        return try {
            val existing = statusRef.get().await()
            val prevDate = if (existing.exists()) existing.getString("todayDateKey") else null
            val prevStudySec = if (existing.exists() && prevDate == dateKey) {
                (existing.get("todayStudySeconds") as? Number)?.toLong() ?: 0L
            } else 0L
            val prevActSec = if (existing.exists() && prevDate == dateKey) {
                (existing.get("todayActivitySeconds") as? Number)?.toLong() ?: 0L
            } else 0L

            val newStudySec = if (category == "study") prevStudySec + safeDuration else prevStudySec
            val newActSec = if (category != "study") prevActSec + safeDuration else prevActSec

            val batch = db.batch()
            batch.set(
                logRef,
                mapOf(
                    "userId" to uid,
                    "subjectName" to cleanSubject,
                    "category" to category,
                    "mode" to cleanMode,
                    "topicName" to topicName.trim().take(100),
                    "chapter" to chapter.trim().take(100),
                    "objective" to objective.trim().take(120),
                    "note" to note.trim().take(300),
                    "durationSeconds" to safeDuration,
                    "startAtMs" to startAtMs,
                    "endAtMs" to endAtMs,
                    "recovered" to recovered,
                    "dateKey" to dateKey,
                    "sharedWith" to sharedList,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                statusRef,
                mapOf(
                    "userId" to uid,
                    "displayName" to (myProfile?.displayName ?: "PulseChat User"),
                    "username" to (myProfile?.username ?: ""),
                    "avatarUrl" to (myProfile?.avatarUrl ?: "avatar_emerald"),
                    "studying" to false,
                    "currentSubject" to "",
                    "currentCategory" to category,
                    "currentNote" to "",
                    "sessionStartedAtMs" to 0L,
                    "todayStudySeconds" to newStudySec,
                    "todayActivitySeconds" to newActSec,
                    "todayDateKey" to dateKey,
                    "sharedWith" to sharedList,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, logRef.path)
            Result.failure(e)
        }
    }

    suspend fun syncStudySharedWith(friendUids: List<String>) {
        val uid = auth.currentUser?.uid ?: return
        val myProfile = profileCache[uid] ?: getUserProfile(uid).getOrNull() ?: return
        val dateKey = todayDateKey()
        val sharedList = (friendUids + uid).distinct().take(200)
        val statusRef = db.collection("studyStatuses").document(uid)
        try {
            val snap = statusRef.get().await()
            if (snap.exists()) {
                val currentShared = (snap.get("sharedWith") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                if (currentShared.toSet() != sharedList.toSet()) {
                    statusRef.update(
                        mapOf(
                            "sharedWith" to sharedList,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    val logsSnap = db.collection("users").document(uid).collection("studyLogs").get().await()
                    val toUpdate = logsSnap.documents.filter { it.getString("dateKey") == dateKey }
                    if (toUpdate.isNotEmpty()) {
                        val batch = db.batch()
                        toUpdate.forEach { doc ->
                            batch.update(doc.reference, "sharedWith", sharedList)
                        }
                        batch.commit().await()
                    }
                }
            } else {
                statusRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to myProfile.displayName,
                        "username" to myProfile.username,
                        "avatarUrl" to myProfile.avatarUrl,
                        "studying" to false,
                        "currentSubject" to "",
                        "currentCategory" to "study",
                        "currentNote" to "",
                        "sessionStartedAtMs" to 0L,
                        "todayStudySeconds" to 0L,
                        "todayActivitySeconds" to 0L,
                        "todayDateKey" to dateKey,
                        "sharedWith" to sharedList,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (_: Exception) {
        }
    }

    // --- Instagram-Style 24h Status Notes + Song Clips ---

    fun observeStatusNotes(): Flow<List<StatusNote>> = flow {
        val uid = requireUserId()
        val query = db.collection("statusNotes")
            .whereArrayContains("sharedWith", uid)

        val snapshots = query.snapshots().map { snapshot ->
            val nowMs = System.currentTimeMillis()
            snapshot.toObjects(
                StatusNote::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
                .filter { it.isActiveAt(nowMs) }
                .sortedWith(
                    compareByDescending<StatusNote> { it.userId == uid }
                        .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                )
        }.catch { e ->
            logStreamErrorIfSignedIn(e, uid, OperationType.LIST, "statusNotes")
            emit(emptyList())
        }
        snapshots.collect { emit(it) }
    }

    suspend fun saveStatusNote(
        noteText: String,
        track: SongTrack?,
        friendUids: List<String>
    ): Result<Unit> {
        val uid = requireUserId()
        val cleanText = noteText.trim().take(60)
        val previewUrl = track?.previewUrl?.trim().orEmpty()
        require(cleanText.isNotEmpty() || previewUrl.isNotEmpty()) {
            "Add a short note or pick a song clip."
        }
        if (previewUrl.isNotEmpty()) {
            require(previewUrl.startsWith("https://")) { "Invalid audio preview URL." }
        }

        val myProfile = profileCache[uid] ?: getUserProfile(uid).getOrNull()
        val sharedList = (friendUids + uid).distinct().take(200)
        val expiresAtMs = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
        val noteRef = db.collection("statusNotes").document(uid)

        val safeAvatarUrl = myProfile?.avatarUrl?.takeIf { it.length <= 200_000 } ?: "avatar_emerald"

        return try {
            noteRef.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to (myProfile?.displayName ?: "PulseChat User").take(50),
                    "username" to (myProfile?.username ?: "").take(30),
                    "avatarUrl" to safeAvatarUrl,
                    "noteText" to cleanText,
                    "trackId" to (track?.trackId ?: 0L),
                    "trackTitle" to (track?.title ?: "").take(120),
                    "artistName" to (track?.artist ?: "").take(120),
                    "artworkUrl" to (track?.artworkUrl ?: "").take(500),
                    "previewUrl" to previewUrl.take(500),
                    "expiresAtMs" to expiresAtMs,
                    "sharedWith" to sharedList,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, noteRef.path)
            Result.failure(e)
        }
    }

    suspend fun clearStatusNote(): Result<Unit> {
        val uid = requireUserId()
        val noteRef = db.collection("statusNotes").document(uid)
        return try {
            noteRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, noteRef.path)
            Result.failure(e)
        }
    }

    suspend fun syncNotesSharedWith(friendUids: List<String>) {
        val uid = auth.currentUser?.uid ?: return
        val sharedList = (friendUids + uid).distinct().take(200)
        val noteRef = db.collection("statusNotes").document(uid)
        try {
            val snap = noteRef.get().await()
            if (!snap.exists()) return
            val expiresAtMs = (snap.get("expiresAtMs") as? Number)?.toLong() ?: 0L
            if (expiresAtMs <= System.currentTimeMillis()) {
                noteRef.delete().await()
                return
            }
            val currentShared = (snap.get("sharedWith") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            if (currentShared.toSet() != sharedList.toSet()) {
                noteRef.update(
                    mapOf(
                        "sharedWith" to sharedList,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (_: Exception) {
        }
    }
}
