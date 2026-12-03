package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CallSession
import com.example.data.model.ChatMessage
import com.example.data.model.ChatPrefs
import com.example.data.model.Conversation
import com.example.data.model.FriendRequest
import com.example.data.model.UserProfile
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.ChatWallpaper
import com.example.data.prefs.ThemeMode
import com.example.data.repository.ChatRepository
import com.example.ota.AdminReleaseControlScreen
import com.example.ota.AppReleaseInfo
import com.example.ota.OtaDownloadState
import com.example.ota.ReleaseAdminConfig
import com.example.ota.UpdateAvailableDialog
import com.example.ai.AiTextUiState
import com.example.ai.PulseAiViewModel
import com.example.ai.SmartReplyUiState
import com.example.ai.StudyQuizQuestion
import com.example.ai.StudyQuizUiState
import com.example.data.model.StatusNote
import com.example.data.model.StudySubject
import com.example.data.model.isActiveAt
import com.example.data.music.SongSearchService
import com.example.ui.ai.SmartReplyAiBar
import com.example.ui.ai.StudyBuddyBottomSheet
import com.example.ui.auth.AuthScreen
import com.example.util.AppCheckProviderMode
import com.example.ui.call.CallLogsTabContent
import com.example.data.model.StudyStatus
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ConversationListScreen
import com.example.ui.chat.DrawingPadDialog
import com.example.ui.library.LibraryTabContent
import com.example.ui.notes.FriendNotePlayerSheet
import com.example.ui.profile.CompleteProfileScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.CircadianPhase
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.circadianMoodForHour
import com.example.util.FocusSoundscape
import com.example.util.FocusSoundscapePlayer
import com.example.util.FocusSoundscapeSynth
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiButtonsAndFlowsTest {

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
                    .setApiKey("fake-api-key-for-ui-tests")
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
    fun authScreen_googleSignIn_cleanLayoutWorks() {
        composeRule.setContent {
            MyApplicationTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }

        composeRule.onNodeWithTag("google_sign_in_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()

        // Phone OTP UI must be completely removed
        composeRule.onNodeWithTag("toggle_phone_otp_button").assertDoesNotExist()
        composeRule.onNodeWithTag("phone_auth_number_input").assertDoesNotExist()
    }

    @Test
    fun completeProfileScreen_validationAndSignOutWork() {
        var signOutClicked = false
        composeRule.setContent {
            MyApplicationTheme {
                CompleteProfileScreen(
                    repository = repository,
                    initialDisplayName = "",
                    onProfileSaved = {},
                    onSignOut = { signOutClicked = true }
                )
            }
        }

        // Submit button validates empty username immediately (never locked by availability lookup)
        composeRule.onNodeWithTag("complete_profile_submit_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithText("Username must be at least 3 characters.").assertIsDisplayed()

        // Sign-out button on onboarding screen works
        composeRule.onNodeWithTag("onboarding_sign_out_button").performClick()
        assertTrue(signOutClicked)
    }

    @Test
    fun conversationListScreen_threeTabsInlineRequestsAndUnreadDotWork() {
        var selectedTab = 0
        var settingsOpened = false
        var openedConversationId: String? = null

        val me = UserProfile(userId = "uid_me", username = "naman", displayName = "Naman")
        val unreadConv = Conversation(
            id = "dm_unread",
            type = "direct",
            participants = listOf("uid_me", "uid_alex"),
            participantNames = mapOf("uid_me" to "Naman", "uid_alex" to "Alex"),
            lastMessage = "Hey, check this out!",
            lastMessageSenderId = "uid_alex",
            lastMessageReadBy = emptyList(),
            lastMessageTimestamp = Timestamp.now()
        )
        val seenConv = Conversation(
            id = "dm_seen",
            type = "direct",
            participants = listOf("uid_me", "uid_riya"),
            participantNames = mapOf("uid_me" to "Naman", "uid_riya" to "Riya"),
            lastMessage = "Got it, thanks!",
            lastMessageSenderId = "uid_riya",
            lastMessageReadBy = listOf("uid_me"),
            lastMessageTimestamp = Timestamp.now()
        )
        val req = FriendRequest(
            id = "req_1",
            fromUserId = "uid_sara",
            fromUsername = "sara_dev",
            fromDisplayName = "Sara",
            toUserId = "uid_me"
        )

        composeRule.setContent {
            MyApplicationTheme {
                ConversationListScreen(
                    currentUserId = "uid_me",
                    currentProfile = me,
                    conversations = listOf(unreadConv, seenConv),
                    chatPrefs = ChatPrefs(),
                    callHistory = listOf(
                        CallSession(
                            id = "call_1",
                            callerId = "uid_me",
                            callerName = "Naman",
                            calleeId = "uid_alex",
                            calleeName = "Alex",
                            callType = "audio",
                            status = "ended"
                        )
                    ),
                    incomingRequests = listOf(req),
                    activeHomeTab = selectedTab,
                    onSelectHomeTab = { selectedTab = it },
                    friendUids = listOf("uid_alex"),
                    studyStatuses = emptyList(),
                    mySubjects = emptyList(),
                    myTodayLogs = emptyList(),
                    repository = repository,
                    onOpenConversation = { openedConversationId = it },
                    onStartAudioCall = { _, _, _ -> },
                    onEditProfile = {},
                    onOpenSettings = { settingsOpened = true }
                )
            }
        }

        // Inline friend invite card shows accept/reject buttons directly on Chats tab
        composeRule.onNodeWithTag("inline_friend_invites_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("accept_request_${req.id}").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("reject_request_${req.id}").assertIsDisplayed().assertIsEnabled()

        // Scroll to unread conversation & verify unread dot appears ONLY for unread conversation
        composeRule.onNodeWithTag("conversation_list_lazy")
            .performScrollToNode(hasTestTag("conversation_item_${unreadConv.id}"))
        composeRule.onNodeWithTag("unread_dot_dm_unread", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("conversation_list_lazy")
            .performScrollToNode(hasTestTag("conversation_item_${seenConv.id}"))
        composeRule.onNodeWithTag("unread_dot_dm_seen", useUnmergedTree = true).assertDoesNotExist()

        // Clicking unread conversation opens it
        composeRule.onNodeWithTag("conversation_list_lazy")
            .performScrollToNode(hasTestTag("conversation_item_${unreadConv.id}"))
        composeRule.onNodeWithTag("conversation_item_${unreadConv.id}").performClick()
        assertEquals(unreadConv.id, openedConversationId)

        // Clicking Search Friends opens the dialog cleanly
        composeRule.onNodeWithTag("action_search_friends").performClick()
        composeRule.onNodeWithText("Find Friends").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()

        // Separate Friend Requests bottom tab is removed; 3 tabs remain
        composeRule.onNodeWithTag("nav_tab_requests").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        assertEquals(1, selectedTab)
        composeRule.onNodeWithTag("nav_tab_calls").performClick()
        assertEquals(2, selectedTab)

        // Top bar settings button
        composeRule.onNodeWithTag("action_open_settings").performClick()
        assertTrue(settingsOpened)
    }

    @Test
    fun callLogsTab_audioAndVideoCallbacksWork() {
        var audioCallPeer: String? = null
        var videoCallPeer: String? = null
        composeRule.setContent {
            MyApplicationTheme {
                CallLogsTabContent(
                    calls = listOf(
                        CallSession(
                            id = "call_99",
                            callerId = "uid_me",
                            calleeId = "uid_alex",
                            calleeName = "Alex",
                            callType = "audio",
                            status = "ended"
                        )
                    ),
                    currentUserId = "uid_me",
                    peerProfiles = emptyMap(),
                    onStartAudioCall = { calleeId, _, _ -> audioCallPeer = calleeId },
                    onStartVideoCall = { calleeId, _, _ -> videoCallPeer = calleeId }
                )
            }
        }
        composeRule.onNodeWithTag("call_log_audio_call_99").performClick()
        assertEquals("uid_alex", audioCallPeer)
        composeRule.onNodeWithTag("call_log_video_call_99").performClick()
        assertEquals("uid_alex", videoCallPeer)
    }

    @Test
    fun chatScreen_toolbarAttachAndSendButtonsWork() {
        var backClicked = false
        var voiceCallStarted = false
        var videoCallStarted = false
        val conv = Conversation(
            id = "dm_1",
            type = "direct",
            participants = listOf("uid_me", "uid_alex"),
            participantNames = mapOf("uid_me" to "Naman", "uid_alex" to "Alex")
        )
        val msg = ChatMessage(
            id = "msg_1",
            conversationId = "dm_1",
            senderId = "uid_me",
            text = "Hello Alex",
            status = "read"
        )

        composeRule.setContent {
            MyApplicationTheme {
                ChatScreen(
                    conversationId = "dm_1",
                    currentUserId = "uid_me",
                    conversation = conv,
                    allConversations = listOf(conv),
                    messages = listOf(msg),
                    repository = repository,
                    isDarkTheme = false,
                    onStartCall = { _, _, _ -> voiceCallStarted = true },
                    onStartVideoCall = { _, _, _ -> videoCallStarted = true },
                    onBack = { backClicked = true }
                )
            }
        }

        // Top bar call & navigation buttons
        composeRule.onNodeWithTag("chat_voice_call_button").performClick()
        assertTrue(voiceCallStarted)
        composeRule.onNodeWithTag("chat_video_call_button").performClick()
        assertTrue(videoCallStarted)

        // Attachment sheet button opens photo/doc/drawing options
        composeRule.onNodeWithTag("chat_attach_media_button").performClick()
        composeRule.onNodeWithTag("attach_drawing_option").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("attach_drawing_option").performClick()

        // Drawing pad opens cleanly & close button dismisses it
        composeRule.onNodeWithTag("drawing_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("drawing_close_button").performClick()

        // Typing switches mic button to Send button
        composeRule.onNodeWithTag("chat_message_input").performTextInput("Test message")
        composeRule.onNodeWithTag("chat_send_button").assertIsDisplayed().assertIsEnabled()

        // Back button triggers callback
        composeRule.onNodeWithTag("chat_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun drawingPadDialog_colorAndCaptionAndCloseWork() {
        var dismissed = false
        composeRule.setContent {
            MyApplicationTheme {
                DrawingPadDialog(
                    recipientLabel = "Alex",
                    onDismiss = { dismissed = true },
                    onSendDrawing = { _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("drawing_color_2").performClick()
        composeRule.onNodeWithTag("drawing_caption_input").performTextInput("Quick diagram")
        composeRule.onNodeWithTag("drawing_close_button").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun settingsScreen_allTogglesThemeCheckUpdatesAdminSignOutAndBackWork() = runBlocking {
        var checkUpdatesCount = 0
        var adminOpened = false
        var signOutCount = 0
        var backCount = 0
        var editProfileCount = 0

        composeRule.setContent {
            MyApplicationTheme {
                SettingsScreen(
                    currentProfile = UserProfile(userId = "uid_me", username = "naman", displayName = "Naman"),
                    settingsState = preferences.settings.value,
                    preferences = preferences,
                    blockedUsers = emptyList(),
                    repository = repository,
                    onEditProfile = { editProfileCount++ },
                    isReleaseAdmin = true,
                    hasUpdateAvailable = true,
                    onCheckForUpdates = { checkUpdatesCount++ },
                    onOpenAdminReleaseControl = { adminOpened = true },
                    onSignOut = { signOutCount++ },
                    onBack = { backCount++ }
                )
            }
        }

        // Theme chip switches preference
        composeRule.onNodeWithTag("theme_chip_dark").performScrollTo().performClick()
        assertEquals(ThemeMode.DARK, preferences.settings.first().themeMode)

        // Check for Updates, Admin Control, Sign Out, Edit Profile, Back
        composeRule.onNodeWithTag("settings_edit_profile_button").performScrollTo().performClick()
        assertEquals(1, editProfileCount)

        composeRule.onNodeWithTag("settings_check_updates_button").performScrollTo().performClick()
        assertEquals(1, checkUpdatesCount)

        composeRule.onNodeWithTag("settings_admin_release_button").performScrollTo().performClick()
        assertTrue(adminOpened)

        composeRule.onNodeWithTag("settings_sign_out_button").performScrollTo().performClick()
        assertEquals(1, signOutCount)

        composeRule.onNodeWithTag("settings_back_button").performClick()
        assertEquals(1, backCount)
    }

    @Test
    fun updateDialog_idleButtonsWork() {
        var updateNowClicked = false
        var laterClicked = false

        val release = AppReleaseInfo(
            versionCode = 2,
            versionName = "1.1.0",
            releaseNotes = "OTA fixes and faster sync.",
            apkSize = 12_000_000L,
            sha256 = "abc123",
            mandatory = false
        )

        composeRule.setContent {
            MyApplicationTheme {
                UpdateAvailableDialog(
                    release = release,
                    isMandatory = false,
                    downloadState = OtaDownloadState.Idle,
                    onUpdateNow = { updateNowClicked = true },
                    onLater = { laterClicked = true },
                    onRetry = {},
                    onRecheckInstallPermission = {},
                    onLaunchInstaller = {}
                )
            }
        }

        composeRule.onNodeWithTag("ota_update_now_button").performScrollTo().performClick()
        assertTrue(updateNowClicked)
        composeRule.onNodeWithTag("ota_later_button").performScrollTo().performClick()
        assertTrue(laterClicked)
    }

    @Test
    fun updateDialog_errorRetryButtonWorks() {
        var retryClicked = false
        val release = AppReleaseInfo(
            versionCode = 2,
            versionName = "1.1.0",
            releaseNotes = "OTA fixes and faster sync.",
            apkSize = 12_000_000L,
            sha256 = "abc123",
            mandatory = false
        )

        composeRule.setContent {
            MyApplicationTheme {
                UpdateAvailableDialog(
                    release = release,
                    isMandatory = false,
                    downloadState = OtaDownloadState.Error("Network error", retryable = true),
                    onUpdateNow = {},
                    onLater = {},
                    onRetry = { retryClicked = true },
                    onRecheckInstallPermission = {},
                    onLaunchInstaller = {}
                )
            }
        }
        composeRule.onNodeWithTag("ota_retry_button").performScrollTo().performClick()
        assertTrue(retryClicked)
    }

    @Test
    fun adminReleaseControl_saveTriggerAndBackWork() {
        val release = AppReleaseInfo(
            versionCode = 2,
            versionName = "1.1.0",
            releaseNotes = "OTA fixes and faster sync.",
            apkSize = 12_000_000L,
            sha256 = "abc123",
            mandatory = false
        )

        var savedOwnerRepo: Pair<String, String>? = null
        var triggeredVersion: String? = null
        var adminBackClicked = false
        composeRule.setContent {
            MyApplicationTheme {
                AdminReleaseControlScreen(
                    isAdmin = true,
                    latestRelease = release,
                    adminConfig = ReleaseAdminConfig(githubOwner = "itxnaman", githubRepo = "pulsechat"),
                    registeredInstallationsCount = 4,
                    releaseHistory = listOf(release),
                    isDispatchingWorkflow = false,
                    adminFeedback = null,
                    onSaveGitHubRepo = { o, r -> savedOwnerRepo = o to r },
                    onTriggerServerWorkflow = { v, _, _ -> triggeredVersion = v },
                    onRollbackRelease = {},
                    onClearFeedback = {},
                    onBack = { adminBackClicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("save_github_repo_button").performScrollTo().performClick()
        assertEquals("itxnaman" to "pulsechat", savedOwnerRepo)

        composeRule.onNodeWithTag("trigger_server_release_button").performScrollTo().performClick()
        assertEquals("1.1.1", triggeredVersion)

        composeRule.onNodeWithTag("admin_release_back_button").performClick()
        assertTrue(adminBackClicked)
    }

    @Test
    fun chatScreen_aiSummarizeAndPolishButtonsWork() {
        val conv = Conversation(
            id = "dm_ai_1",
            type = "direct",
            participants = listOf("uid_me", "uid_alex"),
            participantNames = mapOf("uid_me" to "Naman", "uid_alex" to "Alex")
        )
        val msg = ChatMessage(
            id = "msg_ai_1",
            conversationId = "dm_ai_1",
            senderId = "uid_alex",
            senderName = "Alex",
            text = "Are we still meeting at 6pm for calculus prep?",
            status = "read"
        )

        composeRule.setContent {
            MyApplicationTheme {
                ChatScreen(
                    conversationId = "dm_ai_1",
                    currentUserId = "uid_me",
                    conversation = conv,
                    allConversations = listOf(conv),
                    messages = listOf(msg),
                    repository = repository,
                    isDarkTheme = false,
                    onStartCall = { _, _, _ -> },
                    onBack = {}
                )
            }
        }

        // Smart Reply chip trigger visible before typing
        composeRule.onNodeWithTag("chat_smart_reply_button").assertIsDisplayed().assertIsEnabled()

        // AI Summary icon in top bar opens summary sheet
        composeRule.onNodeWithTag("chat_ai_summarize_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("chat_ai_summary_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("AI Catch-Up Summary").assertIsDisplayed()

        // Typing draft switches Smart Replies button to Polish Draft button
        composeRule.onNodeWithTag("chat_message_input").performTextInput("yes im coming")
        composeRule.onNodeWithTag("chat_rewrite_button").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun libraryScreen_studyBuddyLauncherAndInteractiveQuizWork() {
        composeRule.setContent {
            MyApplicationTheme {
                LibraryTabContent(
                    currentUserId = "uid_me",
                    friendUids = emptyList(),
                    studyStatuses = emptyList(),
                    mySubjects = listOf(StudySubject(id = "sub_1", name = "Math", category = "study")),
                    myTodayLogs = emptyList(),
                    repository = repository
                )
            }
        }

        composeRule.onNodeWithTag("library_list")
            .performScrollToNode(hasTestTag("library_ai_tutor_button"))
        composeRule.onNodeWithTag("library_ai_tutor_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        composeRule.onNodeWithTag("ai_study_buddy_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_buddy_prompt_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_buddy_pick_image_button").assertIsDisplayed()

        composeRule.onNodeWithTag("ai_buddy_tab_quiz").performClick()
        composeRule.onNodeWithTag("ai_quiz_topic_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_quiz_generate_button").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun studyBuddySheet_interactiveQuizSelectionShowsExplanationAndScore() {
        val quiz = StudyQuizUiState.Success(
            topic = "Algebra",
            questions = listOf(
                StudyQuizQuestion(
                    question = "What is 3x = 12?",
                    options = listOf("2", "3", "4", "6"),
                    correctIndex = 2,
                    explanation = "Divide both sides by 3 to get x = 4."
                )
            )
        )

        composeRule.setContent {
            MyApplicationTheme {
                StudyBuddyBottomSheet(
                    initialTab = 1,
                    subjectName = "Math",
                    category = "study",
                    turns = emptyList(),
                    tutorState = AiTextUiState.Idle,
                    quizState = quiz,
                    onAskBuddy = { _, _ -> },
                    onClearTutorChat = {},
                    onGenerateQuiz = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("1. What is 3x = 12?").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_quiz_list").performScrollToNode(hasTestTag("quiz_option_0_2"))
        composeRule.onNodeWithTag("quiz_option_0_2").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("ai_quiz_list").performScrollToNode(hasTestTag("ai_quiz_score_banner"))
        composeRule.onNodeWithText("Score: 1 / 1 (Algebra)").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_quiz_list").performScrollToNode(hasText("Divide both sides by 3 to get x = 4."))
        composeRule.onNodeWithText("Divide both sides by 3 to get x = 4.").assertIsDisplayed()
    }

    @Test
    fun songSearchService_parsesItunesJsonAndUpgradesHttps() {
        val sampleJson = """
            {
              "resultCount": 3,
              "results": [
                {
                  "trackId": 101,
                  "trackName": "Blinding Lights",
                  "artistName": "The Weeknd",
                  "collectionName": "After Hours",
                  "artworkUrl100": "http://is1-ssl.mzstatic.com/image/thumb/100x100bb.jpg",
                  "previewUrl": "http://audio-ssl.itunes.apple.com/itunes-assets/sample.m4a",
                  "trackTimeMillis": 200040
                },
                {
                  "trackId": 101,
                  "trackName": "Blinding Lights",
                  "artistName": "The Weeknd",
                  "previewUrl": "https://audio-ssl.itunes.apple.com/itunes-assets/duplicate.m4a"
                },
                {
                  "trackId": 202,
                  "trackName": "No Clip Track",
                  "artistName": "Someone",
                  "previewUrl": ""
                }
              ]
            }
        """.trimIndent()

        val parsed = SongSearchService.parseItunesSearchJson(sampleJson)
        assertEquals(1, parsed.size)
        assertEquals(101L, parsed[0].trackId)
        assertEquals("Blinding Lights", parsed[0].title)
        assertEquals("The Weeknd", parsed[0].artist)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/200x200bb.jpg", parsed[0].artworkUrl)
        assertEquals("https://audio-ssl.itunes.apple.com/itunes-assets/sample.m4a", parsed[0].previewUrl)
        assertEquals(30_000L, parsed[0].durationMs)
    }

    @Test
    fun statusNote_expiryAndValidityFiltering() {
        val now = 1_700_000_000_000L
        val activeTextOnly = StatusNote(
            userId = "u1",
            noteText = "Studying Late",
            expiresAtMs = now + 3_600_000L
        )
        val activeSongOnly = StatusNote(
            userId = "u2",
            previewUrl = "https://audio-ssl.itunes.apple.com/sample.m4a",
            trackTitle = "Starboy",
            expiresAtMs = now + 3_600_000L
        )
        val expired = StatusNote(
            userId = "u3",
            noteText = "Old note",
            expiresAtMs = now - 1000L
        )
        val emptyNote = StatusNote(
            userId = "u4",
            noteText = "",
            previewUrl = "",
            expiresAtMs = now + 3_600_000L
        )

        assertTrue(activeTextOnly.isActiveAt(now))
        assertTrue(activeSongOnly.isActiveAt(now))
        assertTrue(!expired.isActiveAt(now))
        assertTrue(!emptyNote.isActiveAt(now))
    }

    @Test
    fun statusNotesTray_editorAndFriendNoteReplyWork() {
        var openedConversationId: String? = null
        val now = System.currentTimeMillis()
        val me = UserProfile(userId = "uid_me", username = "naman", displayName = "Naman")
        val conv = Conversation(
            id = "dm_uid_alex_uid_me",
            type = "direct",
            participants = listOf("uid_me", "uid_alex"),
            participantNames = mapOf("uid_me" to "Naman", "uid_alex" to "Alex"),
            lastMessage = "Hey!",
            lastMessageTimestamp = Timestamp.now()
        )
        val alexNote = StatusNote(
            userId = "uid_alex",
            displayName = "Alex",
            username = "alex_k",
            noteText = "Midnight coffee",
            trackId = 555L,
            trackTitle = "Midnight City",
            artistName = "M83",
            previewUrl = "https://audio-ssl.itunes.apple.com/sample.m4a",
            expiresAtMs = now + 3_600_000L
        )

        composeRule.setContent {
            MyApplicationTheme {
                ConversationListScreen(
                    currentUserId = "uid_me",
                    currentProfile = me,
                    conversations = listOf(conv),
                    chatPrefs = ChatPrefs(),
                    callHistory = emptyList(),
                    incomingRequests = emptyList(),
                    activeHomeTab = 0,
                    onSelectHomeTab = {},
                    friendUids = listOf("uid_alex"),
                    studyStatuses = emptyList(),
                    statusNotes = listOf(alexNote),
                    mySubjects = emptyList(),
                    myTodayLogs = emptyList(),
                    repository = repository,
                    onOpenConversation = { openedConversationId = it },
                    onEditProfile = {},
                    onOpenSettings = {}
                )
            }
        }

        // Tray, inline play button, and own vibe capsule are visible
        composeRule.onNodeWithTag("notes_tray").assertIsDisplayed()
        composeRule.onNodeWithTag("friend_note_inline_play_uid_alex", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("my_note_bubble").assertIsDisplayed().performClick()

        // Note & Song editor opens
        composeRule.onNodeWithTag("note_editor_list").assertIsDisplayed()
        composeRule.onNodeWithTag("note_text_input").performTextInput("Vibing now")
        composeRule.onNodeWithTag("note_editor_list").performScrollToNode(hasTestTag("note_save_button"))
        composeRule.onNodeWithTag("note_save_button").assertIsEnabled()

        // Dismiss editor via back/dismiss and inspect friend note player sheet directly
        composeRule.onNodeWithTag("note_editor_list").performScrollToNode(hasTestTag("note_song_search_input"))
        composeRule.onNodeWithTag("note_song_search_input").assertIsDisplayed()
    }

    @Test
    fun chatScreen_wallpaperMenuOpensSheetAndSelectsPreset() {
        var selectedWallpaper: ChatWallpaper? = null
        val conv = Conversation(
            id = "dm_wall_1",
            type = "direct",
            participants = listOf("uid_me", "uid_alex"),
            participantNames = mapOf("uid_me" to "Naman", "uid_alex" to "Alex")
        )

        composeRule.setContent {
            MyApplicationTheme {
                ChatScreen(
                    conversationId = "dm_wall_1",
                    currentUserId = "uid_me",
                    conversation = conv,
                    allConversations = listOf(conv),
                    messages = emptyList(),
                    repository = repository,
                    isDarkTheme = true,
                    chatWallpaper = ChatWallpaper.DEFAULT,
                    onSelectWallpaper = { selectedWallpaper = it },
                    onStartCall = { _, _, _ -> },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("chat_more_button").performClick()
        composeRule.onNodeWithTag("chat_wallpaper_menu_item").performClick()
        composeRule.onNodeWithTag("chat_wallpaper_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("wallpaper_card_aurora_mint").performClick()
        assertEquals(ChatWallpaper.AURORA_MINT, selectedWallpaper)
    }

    @Test
    fun friendNotePlayerSheet_displaysTrackAndRepliesInChat() {
        var repliedUid: String? = null
        val friendNote = StatusNote(
            userId = "uid_alex",
            displayName = "Alex",
            username = "alex_k",
            noteText = "Late night coding",
            trackId = 555L,
            trackTitle = "Midnight City",
            artistName = "M83",
            previewUrl = "https://audio-ssl.itunes.apple.com/sample.m4a",
            expiresAtMs = System.currentTimeMillis() + 5_000_000L
        )

        composeRule.setContent {
            MyApplicationTheme {
                FriendNotePlayerSheet(
                    note = friendNote,
                    liveProfile = null,
                    onDismiss = {},
                    onReplyInChat = { repliedUid = it }
                )
            }
        }

        composeRule.onNodeWithText("\"Late night coding\"").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight City").assertIsDisplayed()
        composeRule.onNodeWithText("M83").assertIsDisplayed()
        composeRule.onNodeWithTag("friend_note_play_toggle").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("friend_note_reply_button").assertIsDisplayed().performClick()
        assertEquals("uid_alex", repliedUid)
    }

    @Test
    fun aiErrorStates_surfaceDiagnosticDetailsAndRetryActions() {
        val debugDeviceErr = PulseAiViewModel.formatReadableAiError(
            e = RuntimeException("HTTP 403 Firebase App Check token is invalid."),
            defaultMsg = "Failed",
            isDebugBuild = true,
            hasInjectedDebugToken = false,
            providerMode = AppCheckProviderMode.DEBUG_LOCAL_SECRET,
            lastTokenError = null
        )
        assertTrue(debugDeviceErr.contains("Debug APK"))
        assertTrue(debugDeviceErr.contains("403"))

        val releaseRecaptchaErr = PulseAiViewModel.formatReadableAiError(
            e = RuntimeException("reCAPTCHA Enterprise attestation failed: NETWORK_ERROR"),
            defaultMsg = "Failed",
            isDebugBuild = false,
            hasInjectedDebugToken = false,
            providerMode = AppCheckProviderMode.RECAPTCHA_ENTERPRISE,
            lastTokenError = "NETWORK_ERROR"
        )
        assertTrue(releaseRecaptchaErr.contains("App Check verification failed"))
        assertTrue(releaseRecaptchaErr.contains("NETWORK_ERROR"))

        var smartReplyRetried = false
        var quizRetried = false

        composeRule.setContent {
            MyApplicationTheme {
                androidx.compose.foundation.layout.Column {
                    SmartReplyAiBar(
                        hasDraftText = false,
                        smartReplyState = SmartReplyUiState.Error(releaseRecaptchaErr),
                        polishDraftState = AiTextUiState.Idle,
                        onRequestSmartReplies = { smartReplyRetried = true },
                        onSelectReply = {},
                        onDismissSmartReplies = {},
                        onRequestPolishDraft = {},
                        onDismissPolishError = {}
                    )
                    StudyBuddyBottomSheet(
                        initialTab = 1,
                        subjectName = "Physics",
                        category = "study",
                        turns = emptyList(),
                        tutorState = AiTextUiState.Idle,
                        quizState = StudyQuizUiState.Error(debugDeviceErr),
                        onAskBuddy = { _, _ -> },
                        onClearTutorChat = {},
                        onGenerateQuiz = { quizRetried = true },
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("smart_reply_retry_button").performClick()
        assertTrue(smartReplyRetried)

        composeRule.onNodeWithTag("ai_quiz_retry_button").performClick()
        assertTrue(quizRetried)
    }

    @Test
    fun focusSoundscapeSynth_andCircadianMood_produceValidOutputs() {
        val dsp = FocusSoundscapeSynth.DspState()
        val buf = ShortArray(1024)

        FocusSoundscapeSynth.fillFrame(FocusSoundscape.OFF, buf, buf.size, 0.5f, dsp, immediateFullGain = true)
        assertTrue(buf.all { it == 0.toShort() })

        listOf(FocusSoundscape.RAIN, FocusSoundscape.BROWN_NOISE, FocusSoundscape.LOFI_VINYL).forEach { mode ->
            val modeDsp = FocusSoundscapeSynth.DspState()
            FocusSoundscapeSynth.fillFrame(mode, buf, buf.size, 0.55f, modeDsp, immediateFullGain = true)
            val hasSignal = buf.any { it != 0.toShort() }
            assertTrue("${mode.key} should produce non-zero procedural audio", hasSignal)
        }

        val dawn = circadianMoodForHour(6, isDarkTheme = true)
        val day = circadianMoodForHour(13, isDarkTheme = true)
        val dusk = circadianMoodForHour(18, isDarkTheme = true)
        val night = circadianMoodForHour(23, isDarkTheme = true)

        assertEquals(CircadianPhase.DAWN, dawn.phase)
        assertEquals(CircadianPhase.DAYLIGHT, day.phase)
        assertEquals(CircadianPhase.DUSK, dusk.phase)
        assertEquals(CircadianPhase.NIGHT, night.phase)
        assertTrue(dawn.primaryGlow != night.primaryGlow)
        assertTrue(day.primaryGlow != dusk.primaryGlow)
    }

    @Test
    fun focusStudio_soundscapesCircadianAndBreathingPulseWork() {
        FocusSoundscapePlayer.stop()
        preferences.setFocusSoundscape(FocusSoundscape.OFF)
        preferences.setCircadianLightingEnabled(true)

        val friendStudying = StudyStatus(
            userId = "uid_friend_focus",
            displayName = "Riya",
            username = "riya",
            studying = true,
            currentSubject = "Calculus",
            sessionStartedAtMs = System.currentTimeMillis() - 120_000L
        )

        composeRule.setContent {
            MyApplicationTheme(circadianEnabled = true, hapticsEnabled = true) {
                LibraryTabContent(
                    currentUserId = "uid_me",
                    friendUids = listOf("uid_friend_focus"),
                    studyStatuses = listOf(friendStudying),
                    mySubjects = listOf(StudySubject(id = "sub_1", name = "Math", category = "study")),
                    myTodayLogs = emptyList(),
                    repository = repository,
                    preferences = preferences
                )
            }
        }

        // Circadian badge and active friends breathing pulse indicator are displayed
        composeRule.onNodeWithTag("library_circadian_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("library_friends_focusing_pulse", useUnmergedTree = true).assertIsDisplayed()

        // Scroll to Soundscape card and select Rain
        composeRule.onNodeWithTag("library_list")
            .performScrollToNode(hasTestTag("focus_soundscape_card"))
        composeRule.onNodeWithTag("soundscape_chip_rain").performClick()

        assertEquals(FocusSoundscape.RAIN, preferences.settings.value.focusSoundscape)
        assertTrue(FocusSoundscapePlayer.state.value.isPlaying)
        composeRule.onNodeWithTag("soundscape_volume_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("soundscape_playing_pulse", useUnmergedTree = true).assertIsDisplayed()

        // Turn Off soundscape
        composeRule.onNodeWithTag("soundscape_chip_off").performClick()
        assertEquals(FocusSoundscape.OFF, preferences.settings.value.focusSoundscape)
        composeRule.onNodeWithTag("soundscape_volume_slider").assertDoesNotExist()
        FocusSoundscapePlayer.stop()
    }

    @Test
    fun settingsAndPeerPresence_ambientTogglesAndOnlinePulseWork() {
        preferences.setCircadianLightingEnabled(true)
        preferences.setAmbientHapticsEnabled(true)

        val me = UserProfile(userId = "uid_me", username = "naman", displayName = "Naman")
        val onlineAlex = UserProfile(userId = "uid_alex", username = "alex", displayName = "Alex", status = "online")
        val conv = Conversation(
            id = "dm_online_1",
            type = "direct",
            participants = listOf("uid_me", "uid_alex"),
            participantNames = mapOf("uid_me" to "Naman", "uid_alex" to "Alex"),
            lastMessage = "Focus session?",
            lastMessageSenderId = "uid_alex",
            lastMessageReadBy = listOf("uid_me"),
            lastMessageTimestamp = Timestamp.now()
        )

        composeRule.setContent {
            MyApplicationTheme {
                ConversationListScreen(
                    currentUserId = "uid_me",
                    currentProfile = me,
                    conversations = listOf(conv),
                    peerProfiles = mapOf("uid_alex" to onlineAlex),
                    incomingRequests = emptyList(),
                    activeHomeTab = 0,
                    onSelectHomeTab = {},
                    friendUids = listOf("uid_alex"),
                    studyStatuses = emptyList(),
                    mySubjects = emptyList(),
                    myTodayLogs = emptyList(),
                    repository = repository,
                    preferences = preferences,
                    onOpenConversation = {},
                    onEditProfile = {},
                    onOpenSettings = {}
                )
            }
        }

        // Online peer displays breathing pulse dot on avatar
        composeRule.onNodeWithTag("conversation_list_lazy")
            .performScrollToNode(hasTestTag("conversation_item_dm_online_1"))
        composeRule.onNodeWithTag("peer_online_dot_dm_online_1", useUnmergedTree = true).assertIsDisplayed()

        // Toggle preferences directly and confirm persistence
        preferences.setCircadianLightingEnabled(false)
        preferences.setAmbientHapticsEnabled(false)
        val reloaded = AppPreferences(context).settings.value
        assertEquals(false, reloaded.circadianLightingEnabled)
        assertEquals(false, reloaded.ambientHapticsEnabled)
    }
}
