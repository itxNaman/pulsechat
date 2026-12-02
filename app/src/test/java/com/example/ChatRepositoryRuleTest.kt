package com.example

import com.example.base.FirestoreEmulatorTestBase
import com.example.data.model.ProfileState
import com.example.data.model.UserProfile
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ChatRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun newUser_profileState_startsMissing_andBecomesReady() = runBlocking {
        val email = "newuser_${UUID.randomUUID().toString().take(6)}@example.com"
        signInTestUser(email)
        val repo = ChatRepository(firestore)

        val initialState = withTimeout(5000L) {
            repo.observeCurrentUserProfileState().first { it !is ProfileState.Loading }
        }
        assertTrue("New user should start with ProfileState.Missing", initialState is ProfileState.Missing)

        val uniqueUsername = "fresh_${UUID.randomUUID().toString().take(6)}"
        repo.saveUserProfile(uniqueUsername, "Fresh User", "Hello", "avatar_emerald").getOrThrow()

        val readyState = withTimeout(5000L) {
            repo.observeCurrentUserProfileState().first { it is ProfileState.Ready }
        } as ProfileState.Ready
        assertEquals(uniqueUsername, readyState.profile.username)
    }

    @Test
    fun saveUserProfile_andExactLookup_succeeds_withoutPartialMatch() = runBlocking {
        val email = "user_${UUID.randomUUID().toString().take(6)}@example.com"
        val uid = signInTestUser(email)
        val repo = ChatRepository(firestore)

        val prefix = "ztest_${UUID.randomUUID().toString().take(4)}"
        val uniqueUsername = "${prefix}_alpha"
        val saveResult = withTimeout(5000L) {
            repo.saveUserProfile(
                username = uniqueUsername,
                displayName = "Alice Wonderland",
                bio = "Testing PulseChat",
                avatarUrl = ""
            )
        }
        assertTrue("Save profile should succeed", saveResult.isSuccess)

        val retrieved = withTimeout(5000L) {
            repo.getUserProfile(uid)
        }.getOrThrow()

        assertNotNull(retrieved)
        assertEquals(uniqueUsername, retrieved?.username)

        // Partial prefix must NOT match
        val partialLookup = withTimeout(5000L) {
            repo.findUserByUsername(prefix).getOrThrow()
        }
        assertEquals(null, partialLookup)

        // Exact full username lookup must succeed
        val exactLookup = withTimeout(5000L) {
            repo.findUserByUsername(uniqueUsername).getOrThrow()
        }
        assertEquals(uid, exactLookup?.userId)
    }

    @Test
    fun friendRequest_accept_removesPendingRequest_andPhoneContactsMatch_succeeds() = runBlocking {
        val aliceEmail = "alice_fr_${UUID.randomUUID().toString().take(6)}@example.com"
        val aliceUid = signInTestUser(aliceEmail)
        val repo = ChatRepository(firestore)
        val aliceUsername = "alice_fr_${UUID.randomUUID().toString().take(6)}"
        repo.saveUserProfile(aliceUsername, "Alice FR", "Bio", "").getOrThrow()
        repo.saveUserPhoneNumber("+919876501234").getOrThrow()

        val bobEmail = "bob_fr_${UUID.randomUUID().toString().take(6)}@example.com"
        val bobUid = signInTestUser(bobEmail)
        val bobUsername = "bob_fr_${UUID.randomUUID().toString().take(6)}"
        repo.saveUserProfile(bobUsername, "Bob FR", "Bio", "").getOrThrow()

        // Alice sends friend request to Bob
        signInTestUser(aliceEmail)
        val bobProfile = repo.findUserByUsername(bobUsername).getOrThrow()!!
        repo.sendFriendRequest(bobProfile).getOrThrow()

        // Bob sees pending request, accepts it, and pending list clears permanently
        signInTestUser(bobEmail)
        val pendingBefore = withTimeout(5000L) {
            repo.observeIncomingFriendRequests().first { list -> list.any { it.fromUserId == aliceUid } }
        }
        val req = pendingBefore.first { it.fromUserId == aliceUid }
        repo.respondToFriendRequest(req.id, accept = true).getOrThrow()

        val pendingAfter = withTimeout(5000L) {
            repo.observeIncomingFriendRequests().first { list -> list.none { it.id == req.id } }
        }
        assertTrue(pendingAfter.none { it.id == req.id })

        // Bob matches Alice from phone contact saved without country code (10 digits)
        val matched = repo.matchContactsOnPulseChat(
            listOf(
                com.example.util.DevicePhoneContact(
                    displayName = "Alice Phonebook",
                    candidateHashes = com.example.util.ContactsMatcher.phoneHashesForInput("98765 01234")
                )
            )
        ).getOrThrow()
        assertTrue(matched.any { it.profile.userId == aliceUid && it.contactName == "Alice Phonebook" })
    }

    @Test
    fun directConversation_andMediaMessages_succeed() = runBlocking {
        val aliceEmail = "alice_${UUID.randomUUID().toString().take(6)}@example.com"
        signInTestUser(aliceEmail)
        val aliceRepo = ChatRepository(firestore)
        val aliceUsername = "alice_${UUID.randomUUID().toString().take(6)}"
        aliceRepo.saveUserProfile(aliceUsername, "Alice", "Bio", "").getOrThrow()

        val bobUid = "bob_${UUID.randomUUID().toString().take(6)}"
        val bobProfile = UserProfile(userId = bobUid, username = "bob_test", displayName = "Bob")
        val convId = withTimeout(5000L) {
            aliceRepo.startDirectConversation(bobProfile).getOrThrow()
        }
        assertNotNull(convId)

        val msgId = withTimeout(5000L) {
            aliceRepo.sendMessage(
                conversationId = convId,
                text = "Hello from automated test!",
                mediaType = "image",
                mediaUrl = "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
                mediaName = "test.jpg",
                mediaSize = 24L
            ).getOrThrow()
        }
        assertNotNull(msgId)

        val messages = withTimeout(5000L) {
            aliceRepo.observeMessages(convId).first { it.isNotEmpty() }
        }
        assertTrue(messages.any { it.id == msgId && it.mediaType == "image" })
    }

    @Test
    fun callSession_startAndEnd_succeeds() = runBlocking {
        val callerEmail = "caller_${UUID.randomUUID().toString().take(6)}@example.com"
        val callerUid = signInTestUser(callerEmail)
        val repo = ChatRepository(firestore)
        repo.saveUserProfile("caller_${UUID.randomUUID().toString().take(6)}", "Caller", "Bio", "").getOrThrow()

        val calleeUid = "callee_${UUID.randomUUID().toString().take(6)}"
        val callId = withTimeout(5000L) {
            repo.startCall(
                calleeId = calleeUid,
                calleeName = "Callee",
                calleeAvatar = "avatar_blue",
                conversationId = "dm_${callerUid}_$calleeUid"
            ).getOrThrow()
        }
        assertNotNull(callId)

        val session = withTimeout(5000L) {
            repo.observeCallSession(callId).first { it != null }
        }
        assertEquals("ringing", session?.status)

        repo.updateCallStatus(callId, "ended").getOrThrow()
        val endedSession = withTimeout(5000L) {
            repo.observeCallSession(callId).first { it?.status == "ended" }
        }
        assertEquals("ended", endedSession?.status)
    }

    @Test
    fun batchedSendMessage_andBatchedMarkRead_succeeds() = runBlocking {
        val aliceEmail = "fast_${UUID.randomUUID().toString().take(6)}@example.com"
        val aliceUid = signInTestUser(aliceEmail)
        val repo = ChatRepository(firestore)
        repo.saveUserProfile("fast_${UUID.randomUUID().toString().take(6)}", "Fast Alice", "Bio", "").getOrThrow()

        val bobUid = "bob_${UUID.randomUUID().toString().take(6)}"
        val convId = withTimeout(5000L) {
            repo.startDirectConversation(UserProfile(userId = bobUid, username = "bob_fast", displayName = "Bob")).getOrThrow()
        }

        val participants = listOf(aliceUid, bobUid).sorted()
        val msgId = withTimeout(5000L) {
            repo.sendMessage(
                conversationId = convId,
                text = "Low-latency batched text",
                knownParticipants = participants
            ).getOrThrow()
        }

        repo.markMessagesRead(convId, listOf(msgId))

        val msgs = withTimeout(5000L) {
            repo.observeMessages(convId).first { list -> list.any { it.id == msgId && it.status == "read" } }
        }
        assertTrue(msgs.any { it.id == msgId && it.readBy.contains(aliceUid) })
    }

    @Test
    fun recipient_marksDelivered_andRead_andRejectsCall_succeeds() = runBlocking {
        val aliceEmail = "alice_rec_${UUID.randomUUID().toString().take(6)}@example.com"
        val aliceUid = signInTestUser(aliceEmail)
        val repo = ChatRepository(firestore)
        repo.saveUserProfile("alice_rec_${UUID.randomUUID().toString().take(6)}", "Alice", "Bio", "").getOrThrow()

        val bobEmail = "bob_rec_${UUID.randomUUID().toString().take(6)}@example.com"
        val bobUid = signInTestUser(bobEmail)
        repo.saveUserProfile("bob_rec_${UUID.randomUUID().toString().take(6)}", "Bob", "Bio", "").getOrThrow()

        // Switch back to Alice to start DM, send message, and initiate call
        signInTestUser(aliceEmail)
        val convId = withTimeout(5000L) {
            repo.startDirectConversation(UserProfile(userId = bobUid, username = "bob_rec", displayName = "Bob")).getOrThrow()
        }
        val msgId = withTimeout(5000L) {
            repo.sendMessage(
                conversationId = convId,
                text = "Ping from Alice",
                knownParticipants = listOf(aliceUid, bobUid).sorted()
            ).getOrThrow()
        }
        val callId = withTimeout(5000L) {
            repo.startCall(
                calleeId = bobUid,
                calleeName = "Bob",
                calleeAvatar = "",
                conversationId = convId
            ).getOrThrow()
        }

        // Switch to Bob: mark delivered -> mark read -> decline call
        signInTestUser(bobEmail)
        repo.markConversationMessagesDelivered(convId)
        val deliveredMsgs = withTimeout(5000L) {
            repo.observeMessages(convId).first { list -> list.any { it.id == msgId && it.status == "delivered" } }
        }
        assertTrue(deliveredMsgs.any { it.id == msgId && it.status == "delivered" })

        repo.markMessagesRead(convId, listOf(msgId))
        val readMsgs = withTimeout(5000L) {
            repo.observeMessages(convId).first { list -> list.any { it.id == msgId && it.status == "read" } }
        }
        assertTrue(readMsgs.any { it.id == msgId && it.readBy.contains(bobUid) })

        repo.updateCallStatus(callId, "rejected").getOrThrow()
        val rejectedCall = withTimeout(5000L) {
            repo.observeCallSession(callId).first { it?.status == "rejected" }
        }
        assertEquals("rejected", rejectedCall?.status)
    }

    @Test
    fun library_subjects_liveStatus_andCompletedStudyLog_succeed() = runBlocking {
        val email = "scholar_${UUID.randomUUID().toString().take(6)}@example.com"
        val uid = signInTestUser(email)
        val repo = ChatRepository(firestore)
        repo.saveUserProfile("scholar_${UUID.randomUUID().toString().take(6)}", "Scholar", "Studying hard", "avatar_blue").getOrThrow()

        val friendUid = "friend_${UUID.randomUUID().toString().take(6)}"

        repo.addStudySubject(name = "Mathematics", category = "study", colorKey = "blue").getOrThrow()
        repo.addStudySubject(name = "Morning Run", category = "fitness", colorKey = "emerald").getOrThrow()

        val subjects = withTimeout(5000L) {
            repo.observeMySubjects().first { it.size >= 2 }
        }
        assertTrue(subjects.any { it.name == "Mathematics" && it.category == "study" })
        assertTrue(subjects.any { it.name == "Morning Run" && it.category == "fitness" })

        repo.updateLiveStudyPresence(
            studying = true,
            subjectName = "Mathematics",
            category = "study",
            note = "Calculus integrals",
            sessionStartedAtMs = System.currentTimeMillis(),
            friendUids = listOf(friendUid)
        ).getOrThrow()

        val liveStatuses = withTimeout(5000L) {
            repo.observeFriendsStudyStatuses().first { list -> list.any { it.userId == uid && it.studying } }
        }
        val activeStatus = liveStatuses.first { it.userId == uid }
        assertEquals("Mathematics", activeStatus.currentSubject)
        assertTrue(activeStatus.sharedWith.contains(friendUid))

        repo.logCompletedStudySession(
            subjectName = "Mathematics",
            category = "study",
            note = "Completed 20 problems",
            durationSeconds = 1800L,
            friendUids = listOf(friendUid)
        ).getOrThrow()

        val logs = withTimeout(5000L) {
            repo.observeStudyLogsForUser(uid).first { it.isNotEmpty() }
        }
        assertEquals(1800L, logs.first().durationSeconds)
        assertEquals("Mathematics", logs.first().subjectName)

        val updatedStatuses = withTimeout(5000L) {
            repo.observeFriendsStudyStatuses().first { list ->
                list.any { it.userId == uid && !it.studying && it.todayStudySeconds >= 1800L }
            }
        }
        assertEquals(1800L, updatedStatuses.first { it.userId == uid }.todayStudySeconds)
    }

    @Test
    fun profileNameChange_propagatesToConversationAndStudyStatus_andArchiveLockPrefs_work() = runBlocking {
        val aliceEmail = "alice_up_${UUID.randomUUID().toString().take(6)}@example.com"
        val aliceUid = signInTestUser(aliceEmail)
        val repo = ChatRepository(firestore)
        val uname = "alice_up_${UUID.randomUUID().toString().take(6)}"
        repo.saveUserProfile(uname, "Alice Old", "Bio", "avatar_emerald").getOrThrow()

        val bobUid = "bob_up_${UUID.randomUUID().toString().take(6)}"
        val convId = repo.startDirectConversation(
            UserProfile(userId = bobUid, username = "bob_up", displayName = "Bob")
        ).getOrThrow()

        repo.updateLiveStudyPresence(
            studying = false,
            subjectName = "Physics",
            category = "study",
            note = "",
            sessionStartedAtMs = 0L,
            friendUids = listOf(bobUid)
        ).getOrThrow()

        // Rename Alice + change DP data URI -> should propagate to conversations & studyStatuses
        repo.saveUserProfile(uname, "Alice Renamed", "Updated bio", "data:image/jpeg;base64,abc123").getOrThrow()

        val updatedConvs = withTimeout(5000L) {
            repo.observeConversations().first { list ->
                list.any { it.id == convId && it.participantNames[aliceUid] == "Alice Renamed" }
            }
        }
        assertEquals(
            "data:image/jpeg;base64,abc123",
            updatedConvs.first { it.id == convId }.participantAvatars[aliceUid]
        )

        val updatedStatuses = withTimeout(5000L) {
            repo.observeFriendsStudyStatuses().first { list ->
                list.any { it.userId == aliceUid && it.displayName == "Alice Renamed" }
            }
        }
        assertEquals("Alice Renamed", updatedStatuses.first { it.userId == aliceUid }.displayName)

        // Archive & Lock chat prefs
        repo.saveLockPinHash("2468").getOrThrow()
        repo.setConversationArchived(convId, archived = true).getOrThrow()
        repo.setConversationLocked(convId, locked = true).getOrThrow()

        val prefs = withTimeout(5000L) {
            repo.observeChatPrefs().first {
                it.archivedConversationIds.contains(convId) &&
                    it.lockedConversationIds.contains(convId) &&
                    it.lockPinHash == repo.hashChatLockPin("2468")
            }
        }
        assertTrue(prefs.archivedConversationIds.contains(convId))
        assertTrue(prefs.lockedConversationIds.contains(convId))
    }

    @Test
    fun videoCall_waitingBusyHistory_andVideoFrameStream_succeed() = runBlocking {
        val aliceEmail = "vid_a_${UUID.randomUUID().toString().take(6)}@example.com"
        val aliceUid = signInTestUser(aliceEmail)
        val repo = ChatRepository(firestore)
        repo.saveUserProfile("vid_a_${UUID.randomUUID().toString().take(6)}", "Video Alice", "Bio", "").getOrThrow()

        val bobEmail = "vid_b_${UUID.randomUUID().toString().take(6)}@example.com"
        val bobUid = signInTestUser(bobEmail)
        repo.saveUserProfile("vid_b_${UUID.randomUUID().toString().take(6)}", "Video Bob", "Bio", "").getOrThrow()

        // Alice starts a video call to Bob
        signInTestUser(aliceEmail)
        val callId = repo.startCall(
            calleeId = bobUid,
            calleeName = "Video Bob",
            calleeAvatar = "",
            conversationId = "dm_${aliceUid}_$bobUid",
            callType = "video"
        ).getOrThrow()

        // Bob marks waiting then accepts, sends video frame
        signInTestUser(bobEmail)
        repo.updateCallStatus(callId, "waiting").getOrThrow()
        repo.updateCallStatus(callId, "accepted").getOrThrow()
        repo.sendCallVideoFrame(
            callId = callId,
            seq = 1,
            payload = "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
            facingFront = true,
            memberUids = listOf(aliceUid, bobUid)
        )

        // Alice receives Bob's remote video frame and sees call in call history
        signInTestUser(aliceEmail)
        val remoteFrame = withTimeout(5000L) {
            repo.observeRemoteVideoFrame(callId).first { it != null && it.senderId == bobUid }
        }
        assertEquals(1, remoteFrame?.seq)

        val history = withTimeout(5000L) {
            repo.observeCallHistory().first { list -> list.any { it.id == callId && it.callType == "video" } }
        }
        assertTrue(history.any { it.id == callId && it.status == "accepted" })
    }

    @Test
    fun unauthenticatedAccess_fails() = runBlocking {
        auth.signOut()
        val repo = ChatRepository(firestore)
        try {
            withTimeout(3000L) {
                repo.observeMessages("dummy_conv").first()
            }
            assertTrue("Expected failure for unauthenticated query", false)
        } catch (_: Exception) {
            // Expected failure
        }
    }
}
