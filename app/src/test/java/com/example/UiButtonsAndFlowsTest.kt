package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CallSession
import com.example.data.model.ChatMessage
import com.example.data.model.ChatPrefs
import com.example.data.model.Conversation
import com.example.data.model.FriendRequest
import com.example.data.model.UserProfile
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.ThemeMode
import com.example.data.repository.ChatRepository
import com.example.ota.AdminReleaseControlScreen
import com.example.ota.AppReleaseInfo
import com.example.ota.OtaDownloadState
import com.example.ota.ReleaseAdminConfig
import com.example.ota.UpdateAvailableDialog
import com.example.ui.auth.AuthScreen
import com.example.ui.call.CallLogsTabContent
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ConversationListScreen
import com.example.ui.chat.DrawingPadDialog
import com.example.ui.profile.CompleteProfileScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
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
    fun authScreen_phoneOtpToggle_validation_andButtonsWork() {
        composeRule.setContent {
            MyApplicationTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }

        // Main Google button and Phone OTP toggle button must be visible & clickable
        composeRule.onNodeWithTag("google_sign_in_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
        composeRule.onNodeWithTag("toggle_phone_otp_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        // Phone input card expands cleanly
        composeRule.onNodeWithTag("phone_auth_number_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("phone_auth_send_otp_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        // Validation error surfaces when phone number is blank
        composeRule.onNodeWithTag("auth_error_text").performScrollTo().assertIsDisplayed()

        // Entering a phone number & selecting country chip clears error and updates field
        composeRule.onNodeWithText("US +1").performScrollTo().performClick()
        composeRule.onNodeWithTag("phone_auth_number_input").performTextInput("4155552671")

        // Hiding Phone OTP works even without completing OTP
        composeRule.onNodeWithTag("toggle_phone_otp_button").performScrollTo().performClick()
        composeRule.onNodeWithText("Sign in with Phone Number (OTP)").assertIsDisplayed()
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
    fun conversationListScreen_tabsTopBarAndFriendRequestsWork() {
        var selectedTab = 0
        var settingsOpened = false
        var openedConversationId: String? = null
        var audioCallPeer: String? = null

        val me = UserProfile(userId = "uid_me", username = "naman", displayName = "Naman")
        val conv = Conversation(
            id = "dm_uid_alex_uid_me",
            type = "direct",
            participants = listOf("uid_me", "uid_alex"),
            participantNames = mapOf("uid_me" to "Naman", "uid_alex" to "Alex"),
            lastMessage = "Hey, check this out!",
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
                    conversations = listOf(conv),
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
                    onStartAudioCall = { calleeId, _, _ -> audioCallPeer = calleeId },
                    onEditProfile = {},
                    onOpenSettings = { settingsOpened = true }
                )
            }
        }

        // Clicking a conversation opens it
        composeRule.onNodeWithTag("conversation_item_${conv.id}").performClick()
        assertEquals(conv.id, openedConversationId)

        // Clicking Search Friends opens the dialog cleanly
        composeRule.onNodeWithTag("action_search_friends").performClick()
        composeRule.onNodeWithText("Find Friends").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()

        // Bottom navigation tabs update callback
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        assertEquals(1, selectedTab)
        composeRule.onNodeWithTag("nav_tab_calls").performClick()
        assertEquals(2, selectedTab)
        composeRule.onNodeWithTag("nav_tab_requests").performClick()
        assertEquals(3, selectedTab)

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
}
