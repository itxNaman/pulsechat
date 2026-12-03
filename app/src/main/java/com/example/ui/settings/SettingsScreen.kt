package com.example.ui.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.data.model.BlockedUser
import com.example.data.model.UserProfile
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserSettingsState
import com.example.data.repository.ChatRepository
import com.example.service.PulseSyncService
import com.example.ui.chat.ChatWallpaperPickerSheet
import com.example.ui.chat.UserAvatar
import com.example.ui.components.rememberAmbientHaptic
import com.example.ui.theme.LocalAmbientUiSettings
import com.example.util.AppCheckDiagnostics
import com.example.util.NotificationHelper
import com.example.util.readLocalAppCheckDebugSecret
import kotlinx.coroutines.launch

const val PULSECHAT_SHARE_URL = "https://ais-pre-t6zp2idwwjey2a7lqnjom7-259889976799.asia-east1.run.app"

fun sharePulseChatApp(context: Context, username: String?) {
    val handleText = if (!username.isNullOrBlank()) "Add me on PulseChat (@$username)!" else "Join me on PulseChat!"
    val shareText = "$handleText\n$PULSECHAT_SHARE_URL"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Join me on PulseChat")
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    try {
        val chooser = Intent.createChooser(intent, "Share PulseChat").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    } catch (_: Exception) {
        Toast.makeText(context, "No sharing app available on this device.", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentProfile: UserProfile?,
    settingsState: UserSettingsState,
    preferences: AppPreferences,
    blockedUsers: List<BlockedUser>,
    repository: ChatRepository,
    onEditProfile: () -> Unit,
    isReleaseAdmin: Boolean = false,
    hasUpdateAvailable: Boolean = false,
    onCheckForUpdates: () -> Unit = {},
    onOpenAdminReleaseControl: () -> Unit = {},
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val performHaptic = rememberAmbientHaptic()
    val ambientUi = LocalAmbientUiSettings.current

    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    var showWallpaperPicker by remember { mutableStateOf(false) }
    val wallpaperPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = preferences.setCustomWallpaperImage(uri)
                if (res.isFailure) {
                    Toast.makeText(context, "Could not apply photo wallpaper.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    var blockedProfilesMap by remember { mutableStateOf<Map<String, UserProfile>>(emptyMap()) }
    LaunchedEffect(blockedUsers) {
        val loaded = mutableMapOf<String, UserProfile>()
        blockedUsers.forEach { entry ->
            repository.getUserProfile(entry.blockedUserId).getOrNull()?.let { profile ->
                loaded[entry.blockedUserId] = profile
            }
        }
        blockedProfilesMap = loaded
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text("Settings", fontWeight = FontWeight.Bold)
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Profile Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEditProfile() },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UserAvatar(
                        name = currentProfile?.displayName ?: "User",
                        avatarKey = currentProfile?.avatarUrl ?: "",
                        size = 56
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentProfile?.displayName ?: "Set up profile",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "@${currentProfile?.username ?: "username"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (!currentProfile?.bio.isNullOrBlank()) {
                            Text(
                                text = currentProfile?.bio ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(onClick = onEditProfile, modifier = Modifier.testTag("settings_edit_profile_button")) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Profile", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // Appearance / Theme
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Appearance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settingsState.themeMode == mode,
                                onClick = { preferences.setThemeMode(mode) },
                                label = { Text(mode.label.substringBefore(" ")) },
                                modifier = Modifier.testTag("theme_chip_${mode.key}")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showWallpaperPicker = true }
                            .padding(vertical = 6.dp)
                            .testTag("settings_chat_wallpaper_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Wallpaper, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("Chat Wallpaper", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    text = settingsState.chatWallpaper.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "Change",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    SettingToggleRow(
                        icon = Icons.Default.WbTwilight,
                        label = "Circadian Ambient Glow",
                        subtitle = ambientUi.circadianMood?.phase?.label?.let { "Active: $it" } ?: "Subtle time-of-day glow",
                        checked = settingsState.circadianLightingEnabled,
                        onCheckedChange = { enabled ->
                            performHaptic(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            preferences.setCircadianLightingEnabled(enabled)
                        },
                        testTag = "toggle_circadian_lighting"
                    )
                    if (settingsState.circadianLightingEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            com.example.ui.theme.CircadianMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settingsState.circadianMode == mode,
                                    onClick = {
                                        performHaptic(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        preferences.setCircadianMode(mode)
                                    },
                                    label = {
                                        Text(
                                            text = mode.label.substringBefore(" "),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("circadian_mode_chip_${mode.key}")
                                )
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    SettingToggleRow(
                        icon = Icons.Default.TouchApp,
                        label = "Subtle Tactile Haptics",
                        subtitle = "Soft feedback on focus timer & presence actions",
                        checked = settingsState.ambientHapticsEnabled,
                        onCheckedChange = { enabled ->
                            preferences.setAmbientHapticsEnabled(enabled)
                            if (enabled) performHaptic(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        },
                        testTag = "toggle_ambient_haptics"
                    )
                }
            }

            // Notifications
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Notifications", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            TextButton(
                                onClick = { notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            ) {
                                Text("Allow")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    SettingToggleRow(
                        icon = Icons.Default.Notifications,
                        label = "Message Alerts",
                        checked = settingsState.notifyMessages,
                        onCheckedChange = { preferences.setNotifyMessages(it) },
                        testTag = "toggle_notify_messages"
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    SettingToggleRow(
                        icon = Icons.Default.PersonAdd,
                        label = "Friend Requests",
                        checked = settingsState.notifyFriendRequests,
                        onCheckedChange = { preferences.setNotifyFriendRequests(it) },
                        testTag = "toggle_notify_requests"
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    SettingToggleRow(
                        icon = Icons.Default.VisibilityOff,
                        label = "Hide Sender Name in Notifications",
                        checked = settingsState.hideNotificationSender,
                        onCheckedChange = { preferences.setHideNotificationSender(it) },
                        testTag = "toggle_hide_notif_sender"
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    SettingToggleRow(
                        icon = Icons.Default.Call,
                        label = "Incoming Voice & Video Calls",
                        checked = settingsState.notifyCalls,
                        onCheckedChange = { preferences.setNotifyCalls(it) },
                        testTag = "toggle_notify_calls"
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    SettingToggleRow(
                        icon = Icons.Default.Notifications,
                        label = "Background Connection & Alerts",
                        checked = settingsState.backgroundSyncEnabled,
                        onCheckedChange = { enabled ->
                            preferences.setBackgroundSyncEnabled(enabled)
                            if (enabled) {
                                PulseSyncService.startIfEnabled(context)
                            } else {
                                PulseSyncService.stop(context)
                            }
                        },
                        testTag = "toggle_background_sync"
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                        !NotificationHelper.canUseFullScreenIntent(context)
                    ) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Full-Screen Call Popups", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "Allow incoming calls to open full-screen when locked",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { NotificationHelper.openFullScreenIntentSettings(context) }) {
                                Text("Allow")
                            }
                        }
                    }
                }
            }

            // Share PulseChat
            Button(
                onClick = { sharePulseChatApp(context, currentProfile?.username) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("settings_share_app_button")
            ) {
                Icon(Icons.Default.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Share PulseChat with Friends", fontWeight = FontWeight.SemiBold)
            }

            // Blocked Users
            if (blockedUsers.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Blocked Users (${blockedUsers.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        blockedUsers.forEach { entry ->
                            val profile = blockedProfilesMap[entry.blockedUserId]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = profile?.displayName ?: "User",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "@${profile?.username ?: entry.blockedUserId.take(8)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val res = repository.unblockUser(entry.blockedUserId)
                                            if (res.isSuccess) {
                                                Toast.makeText(context, "User unblocked", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                ) {
                                    Text("Unblock")
                                }
                            }
                        }
                    }
                }
            }

            // App Updates & Info
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("PulseChat", fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) • ${if (BuildConfig.DEBUG) "Debug" else "Release"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (BuildConfig.DEBUG) {
                                        if (AppCheckDiagnostics.hasInjectedDebugToken) "Verification: Emulator Debug Token"
                                        else "Verification: Device Debug Token"
                                    } else {
                                        "Verification: reCAPTCHA Enterprise"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("settings_sign_out_button")
                        ) {
                            Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                    }

                    if (BuildConfig.DEBUG && !AppCheckDiagnostics.hasInjectedDebugToken) {
                        val localSecret = remember(context) { readLocalAppCheckDebugSecret(context) }
                        if (!localSecret.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", localSecret))
                                    Toast.makeText(context, "Copied device App Check debug token", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_copy_debug_token")
                            ) {
                                Text(
                                    text = "Copy Debug App Check Token (${localSecret.take(8)}…)",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_check_updates_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (hasUpdateAvailable) {
                                    Badge()
                                }
                            }
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (hasUpdateAvailable) "Update Available — Install Now" else "Check for Updates",
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (isReleaseAdmin) {
                        OutlinedButton(
                            onClick = onOpenAdminReleaseControl,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_admin_release_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Admin Release Control", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showWallpaperPicker) {
        ChatWallpaperPickerSheet(
            selectedWallpaper = settingsState.chatWallpaper,
            customWallpaperPath = settingsState.customWallpaperPath,
            isDarkTheme = settingsState.themeMode == ThemeMode.DARK ||
                (settingsState.themeMode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme()),
            onSelectPreset = { preset -> preferences.setChatWallpaper(preset) },
            onPickCustomPhoto = {
                wallpaperPhotoLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onResetDefault = {
                preferences.resetChatWallpaper()
                showWallpaperPicker = false
            },
            onDismiss = { showWallpaperPicker = false }
        )
    }
}

@Composable
private fun SettingToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
