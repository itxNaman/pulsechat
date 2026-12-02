package com.example.ui.profile

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.example.ui.chat.UserAvatar
import com.example.util.MediaUtils
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserProfile
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

val AVATAR_PRESETS = listOf(
    "avatar_emerald" to Color(0xFF00A884),
    "avatar_blue" to Color(0xFF3B82F6),
    "avatar_purple" to Color(0xFF8B5CF6),
    "avatar_amber" to Color(0xFFF59E0B),
    "avatar_rose" to Color(0xFFF43F5E),
    "avatar_teal" to Color(0xFF0D9488)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompleteProfileScreen(
    repository: ChatRepository,
    initialDisplayName: String,
    onProfileSaved: () -> Unit,
    onSignOut: () -> Unit
) {
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(initialDisplayName.ifBlank { "" }) }
    var phoneNumber by remember { mutableStateOf(Firebase.auth.currentUser?.phoneNumber.orEmpty()) }
    var bio by remember { mutableStateOf("Hey there! I am using PulseChat.") }
    var selectedAvatar by remember { mutableStateOf("avatar_emerald") }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isCheckingUsername by remember { mutableStateOf(false) }
    var isUsernameAvailable by remember { mutableStateOf<Boolean?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val dpPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = MediaUtils.compressAvatarToDataUri(context, uri)
                if (res.isSuccess) {
                    selectedAvatar = res.getOrThrow()
                } else {
                    Toast.makeText(
                        context,
                        res.exceptionOrNull()?.message ?: "Could not process photo.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    LaunchedEffect(username) {
        val clean = username.trim().lowercase()
        if (clean.length < 3) {
            isUsernameAvailable = null
            isCheckingUsername = false
            return@LaunchedEffect
        }
        isCheckingUsername = true
        try {
            delay(300L)
            isUsernameAvailable = withTimeoutOrNull(4000L) {
                repository.isUsernameAvailable(clean)
            }
        } finally {
            isCheckingUsername = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Create Your Profile", fontWeight = FontWeight.Bold)
                },
                actions = {
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("onboarding_sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign Out")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                contentAlignment = Alignment.BottomEnd,
                modifier = Modifier.clickable {
                    dpPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            ) {
                UserAvatar(
                    name = displayName.ifBlank { username.ifBlank { "P" } },
                    avatarKey = selectedAvatar,
                    size = 92
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = "Upload DP",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        dpPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.testTag("complete_profile_pick_dp_button")
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (selectedAvatar.startsWith("data:image")) "Change DP" else "Add Profile Photo")
                }
                if (selectedAvatar.startsWith("data:image")) {
                    OutlinedButton(onClick = { selectedAvatar = "avatar_emerald" }) {
                        Text("Reset")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Welcome to PulseChat!",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Pick a unique @username, DP, and profile details so friends can find and message you.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Or Choose Avatar Color",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AVATAR_PRESETS.forEach { (key, color) ->
                            val isSelected = selectedAvatar == key
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (isSelected) 3.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedAvatar = key },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = username,
                onValueChange = { input ->
                    username = input.filter { it.isLetterOrDigit() || it == '_' }.lowercase()
                    errorMessage = null
                },
                label = { Text("Unique Username (@handle)") },
                leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null) },
                trailingIcon = {
                    when {
                        isCheckingUsername -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        isUsernameAvailable == true -> Icon(Icons.Default.CheckCircle, contentDescription = "Available", tint = MaterialTheme.colorScheme.primary)
                        isUsernameAvailable == false -> Icon(Icons.Default.Error, contentDescription = "Taken", tint = MaterialTheme.colorScheme.error)
                    }
                },
                singleLine = true,
                supportingText = {
                    val helper = when {
                        username.length < 3 -> "3-30 letters, numbers, or underscore"
                        isCheckingUsername -> "Checking availability..."
                        isUsernameAvailable == true -> "@$username is available!"
                        isUsernameAvailable == false -> "@$username is already taken"
                        else -> "3-30 letters, numbers, or underscore"
                    }
                    Text(
                        text = helper,
                        color = if (isUsernameAvailable == false) MaterialTheme.colorScheme.error
                        else if (isUsernameAvailable == true) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_profile_username_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = displayName,
                onValueChange = {
                    displayName = it
                    errorMessage = null
                },
                label = { Text("Display Name") },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_profile_display_name_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = phoneNumber,
                onValueChange = { input ->
                    phoneNumber = input.filter { it.isDigit() || it == '+' }
                    errorMessage = null
                },
                label = { Text("Phone Number (Optional, for Contacts)") },
                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                supportingText = { Text("Used privately so friends with your number can spot you") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_profile_phone_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = bio,
                onValueChange = { if (it.length <= 150) bio = it },
                label = { Text("About / Bio") },
                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMessage ?: "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    val cleanUser = username.trim().lowercase()
                    val cleanName = displayName.trim()
                    if (cleanUser.length < 3) {
                        errorMessage = "Username must be at least 3 characters."
                        return@Button
                    }
                    if (isUsernameAvailable == false) {
                        errorMessage = "Username '@$cleanUser' is already taken."
                        return@Button
                    }
                    if (cleanName.isBlank()) {
                        errorMessage = "Display name cannot be empty."
                        return@Button
                    }
                    if (phoneNumber.isNotBlank() && com.example.util.ContactsMatcher.phoneHashesForInput(phoneNumber).isEmpty()) {
                        errorMessage = "Enter a valid phone number with country code (or leave it blank)."
                        return@Button
                    }

                    isSaving = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val result = repository.saveUserProfile(
                                username = cleanUser,
                                displayName = cleanName,
                                bio = bio,
                                avatarUrl = selectedAvatar
                            )
                            if (result.isSuccess) {
                                if (phoneNumber.isNotBlank()) {
                                    repository.saveUserPhoneNumber(phoneNumber)
                                }
                                onProfileSaved()
                            } else {
                                errorMessage = result.exceptionOrNull()?.message ?: "Failed to save profile."
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = e.localizedMessage ?: "Failed to save profile."
                        } finally {
                            isSaving = false
                        }
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("complete_profile_submit_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Continue to PulseChat", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
fun ProfileSetupDialog(
    repository: ChatRepository,
    currentProfile: UserProfile?,
    initialDisplayName: String = "",
    canDismiss: Boolean = true,
    onDismiss: () -> Unit,
    onProfileSaved: () -> Unit
) {
    var username by remember { mutableStateOf(currentProfile?.username ?: "") }
    var displayName by remember { mutableStateOf(currentProfile?.displayName ?: initialDisplayName) }
    var phoneNumber by remember { mutableStateOf(Firebase.auth.currentUser?.phoneNumber.orEmpty()) }
    var bio by remember { mutableStateOf(currentProfile?.bio ?: "Hey there! I am using PulseChat.") }
    var selectedAvatar by remember { mutableStateOf(currentProfile?.avatarUrl?.ifBlank { "avatar_emerald" } ?: "avatar_emerald") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val dpPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = MediaUtils.compressAvatarToDataUri(context, uri)
                if (res.isSuccess) {
                    selectedAvatar = res.getOrThrow()
                } else {
                    Toast.makeText(
                        context,
                        res.exceptionOrNull()?.message ?: "Could not process photo.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val saved = repository.getMyPrivatePhoneNumber()
        if (saved.isNotBlank()) phoneNumber = saved
    }

    AlertDialog(
        onDismissRequest = {
            if (canDismiss) onDismiss()
        },
        title = {
            Text(
                text = if (currentProfile == null) "Set Up PulseChat Profile" else "Edit Profile",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    UserAvatar(
                        name = displayName.ifBlank { username.ifBlank { "P" } },
                        avatarKey = selectedAvatar,
                        size = 64
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = {
                                dpPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.testTag("edit_profile_pick_dp_button")
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (selectedAvatar.startsWith("data:image")) "Change DP" else "Upload DP")
                        }
                        if (selectedAvatar.startsWith("data:image")) {
                            androidx.compose.material3.TextButton(
                                onClick = { selectedAvatar = "avatar_emerald" }
                            ) {
                                Text("Remove DP")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Or Color Avatar",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AVATAR_PRESETS.forEach { (key, color) ->
                        val isSelected = selectedAvatar == key
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isSelected) 3.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedAvatar = key },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(
                                    text = (displayName.takeIf { it.isNotBlank() } ?: "P").take(1).uppercase(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = username,
                    onValueChange = { input ->
                        username = input.filter { it.isLetterOrDigit() || it == '_' }.lowercase()
                        errorMessage = null
                    },
                    label = { Text("Unique Username (@handle)") },
                    leadingIcon = {
                        Icon(Icons.Default.AlternateEmail, contentDescription = null)
                    },
                    singleLine = true,
                    supportingText = {
                        Text("3-30 letters, numbers, or underscore")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_username_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = displayName,
                    onValueChange = {
                        displayName = it
                        errorMessage = null
                    },
                    label = { Text("Display Name") },
                    leadingIcon = {
                        Icon(Icons.Default.Person, contentDescription = null)
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_display_name_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { input ->
                        phoneNumber = input.filter { it.isDigit() || it == '+' }
                        errorMessage = null
                    },
                    label = { Text("Phone Number (for Contacts Discovery)") },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    supportingText = { Text("Optional: lets people with your number see you") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_phone_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = bio,
                    onValueChange = {
                        if (it.length <= 150) bio = it
                    },
                    label = { Text("About / Status Bio") },
                    leadingIcon = {
                        Icon(Icons.Default.Info, contentDescription = null)
                    },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMessage ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanUser = username.trim().lowercase()
                    val cleanName = displayName.trim()
                    if (cleanUser.length < 3) {
                        errorMessage = "Username must be at least 3 characters."
                        return@Button
                    }
                    if (cleanName.isBlank()) {
                        errorMessage = "Display name cannot be empty."
                        return@Button
                    }

                    isLoading = true
                    errorMessage = null

                    scope.launch {
                        try {
                            val result = repository.saveUserProfile(
                                username = cleanUser,
                                displayName = cleanName,
                                bio = bio,
                                avatarUrl = selectedAvatar
                            )
                            if (result.isSuccess) {
                                val phoneRes = repository.saveUserPhoneNumber(phoneNumber)
                                if (phoneRes.isSuccess) {
                                    onProfileSaved()
                                } else {
                                    errorMessage = phoneRes.exceptionOrNull()?.message ?: "Profile saved, but invalid phone number."
                                }
                            } else {
                                errorMessage = result.exceptionOrNull()?.message ?: "Failed to save profile."
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = e.localizedMessage ?: "Failed to save profile."
                        } finally {
                            isLoading = false
                        }
                    }
                },
                enabled = !isLoading,
                modifier = Modifier.testTag("save_profile_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Save Profile")
                }
            }
        },
        dismissButton = {
            if (canDismiss) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
