package com.example.ui.chat

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MatchedContact
import com.example.data.model.UserProfile
import com.example.data.repository.ChatRepository
import com.example.ui.profile.AVATAR_PRESETS
import com.example.util.ContactsMatcher
import com.example.util.MediaUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun UserAvatar(
    name: String,
    avatarKey: String,
    modifier: Modifier = Modifier,
    size: Int = 40
) {
    val photoBitmap = remember(avatarKey) {
        if (avatarKey.startsWith("data:image")) MediaUtils.decodeBase64Bitmap(avatarKey) else null
    }
    val presetColor = AVATAR_PRESETS.find { it.first == avatarKey }?.second
        ?: MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(presetColor),
        contentAlignment = Alignment.Center
    ) {
        if (photoBitmap != null) {
            Image(
                bitmap = photoBitmap.asImageBitmap(),
                contentDescription = "$name display picture",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size.dp)
                    .clip(CircleShape)
            )
        } else {
            Text(
                text = name.takeIf { it.isNotBlank() }?.take(1)?.uppercase() ?: "P",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size * 0.45).sp
            )
        }
    }
}

@Composable
fun SearchUserDialog(
    repository: ChatRepository,
    currentUserId: String,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onStartChat: (UserProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(initialTab) }

    // Tab 0: Exact Full Username Lookup (NO live popup/autocomplete)
    var searchQuery by remember { mutableStateOf("") }
    var lastSearchedQuery by remember { mutableStateOf("") }
    var foundUser by remember { mutableStateOf<UserProfile?>(null) }
    var hasSearched by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }

    // Tab 1: Device Contacts using PulseChat
    var hasContactsPermission by remember { mutableStateOf(ContactsMatcher.hasContactsPermission(context)) }
    var matchedContacts by remember { mutableStateOf<List<MatchedContact>>(emptyList()) }
    var isLoadingContacts by remember { mutableStateOf(false) }
    var contactsLoadedOnce by remember { mutableStateOf(false) }

    var sentUserIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }

    fun executeExactSearch() {
        val clean = searchQuery.trim().lowercase().removePrefix("@")
        if (clean.length < 3) {
            statusMessage = "Enter the full username (at least 3 characters)."
            isErrorStatus = true
            return
        }
        isSearching = true
        hasSearched = false
        foundUser = null
        statusMessage = null
        isErrorStatus = false
        lastSearchedQuery = clean

        scope.launch {
            try {
                val result = repository.findUserByUsername(clean)
                hasSearched = true
                if (result.isSuccess) {
                    foundUser = result.getOrNull()
                } else {
                    statusMessage = result.exceptionOrNull()?.message ?: "Could not look up username."
                    isErrorStatus = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusMessage = e.localizedMessage ?: "Could not look up username."
                isErrorStatus = true
            } finally {
                isSearching = false
            }
        }
    }

    fun loadContactsMatches() {
        if (!ContactsMatcher.hasContactsPermission(context)) return
        isLoadingContacts = true
        statusMessage = null
        isErrorStatus = false
        scope.launch {
            try {
                val deviceContacts = ContactsMatcher.readDevicePhoneContacts(context)
                val result = repository.matchContactsOnPulseChat(deviceContacts)
                contactsLoadedOnce = true
                if (result.isSuccess) {
                    matchedContacts = result.getOrDefault(emptyList())
                } else {
                    statusMessage = result.exceptionOrNull()?.message ?: "Could not check contacts."
                    isErrorStatus = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusMessage = e.localizedMessage ?: "Could not check contacts."
                isErrorStatus = true
            } finally {
                isLoadingContacts = false
            }
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        if (granted) {
            loadContactsMatches()
        } else {
            statusMessage = "Contacts permission was denied. You can still add friends by exact @username."
            isErrorStatus = true
        }
    }

    LaunchedEffect(selectedTab, hasContactsPermission) {
        if (selectedTab == 1 && hasContactsPermission && !contactsLoadedOnce && !isLoadingContacts) {
            loadContactsMatches()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Find Friends",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            statusMessage = null
                        },
                        leadingIcon = {
                            Icon(Icons.Default.AlternateEmail, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Exact Username") },
                        modifier = Modifier.testTag("discover_tab_username")
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            statusMessage = null
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Contacts") },
                        modifier = Modifier.testTag("discover_tab_contacts")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (selectedTab == 0) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                    Text(
                        text = "Enter the full @username and tap Search. Partial usernames are never shown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it.filter { char -> char.isLetterOrDigit() || char == '_' }.lowercase()
                                foundUser = null
                                hasSearched = false
                                statusMessage = null
                                isErrorStatus = false
                            },
                            label = { Text("Full @username") },
                            leadingIcon = {
                                Icon(Icons.Default.AlternateEmail, contentDescription = null)
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { executeExactSearch() }),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("friend_search_input")
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        IconButton(
                            onClick = { executeExactSearch() },
                            enabled = !isSearching,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("execute_search_button")
                        ) {
                            if (isSearching) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (hasSearched && !isSearching && foundUser == null) {
                        Text(
                            text = "No user found with exact username '@$lastSearchedQuery'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    foundUser?.let { user ->
                        DiscoveredUserCard(
                            user = user,
                            subtitleExtra = null,
                            isSelf = user.userId == currentUserId,
                            requestSent = sentUserIds.contains(user.userId),
                            onAddClick = {
                                scope.launch {
                                    val req = repository.sendFriendRequest(user)
                                    if (req.isSuccess) {
                                        sentUserIds = sentUserIds + user.userId
                                        statusMessage = "Friend request sent to @${user.username}!"
                                        isErrorStatus = false
                                    } else {
                                        statusMessage = req.exceptionOrNull()?.message ?: "Failed to send request"
                                        isErrorStatus = true
                                    }
                                }
                            },
                            onChatClick = {
                                onStartChat(user)
                                onDismiss()
                            }
                        )
                    }
                    }
                } else {
                    if (!hasContactsPermission) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "See contacts on PulseChat",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Allow contact access to see which people in your phonebook are using PulseChat. Numbers are matched privately via cryptographic hashes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("grant_contacts_permission_button")
                                ) {
                                    Icon(Icons.Default.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Find Contacts on PulseChat")
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Contacts using PulseChat (${matchedContacts.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(
                                onClick = { loadContactsMatches() },
                                enabled = !isLoadingContacts
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Refresh")
                            }
                        }

                        if (isLoadingContacts) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else if (matchedContacts.isEmpty()) {
                            Text(
                                text = "None of your saved phone contacts have linked their phone number on PulseChat yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(matchedContacts, key = { it.profile.userId }) { match ->
                                    DiscoveredUserCard(
                                        user = match.profile,
                                        subtitleExtra = "In contacts: ${match.contactName}",
                                        isSelf = match.profile.userId == currentUserId,
                                        requestSent = sentUserIds.contains(match.profile.userId),
                                        onAddClick = {
                                            scope.launch {
                                                val req = repository.sendFriendRequest(match.profile)
                                                if (req.isSuccess) {
                                                    sentUserIds = sentUserIds + match.profile.userId
                                                    statusMessage = "Friend request sent to @${match.profile.username}!"
                                                    isErrorStatus = false
                                                } else {
                                                    statusMessage = req.exceptionOrNull()?.message ?: "Failed to send request"
                                                    isErrorStatus = true
                                                }
                                            }
                                        },
                                        onChatClick = {
                                            onStartChat(match.profile)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (statusMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = statusMessage ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isErrorStatus) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun DiscoveredUserCard(
    user: UserProfile,
    subtitleExtra: String?,
    isSelf: Boolean,
    requestSent: Boolean,
    onAddClick: () -> Unit,
    onChatClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(name = user.displayName, avatarKey = user.avatarUrl, size = 44)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "@${user.username}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!subtitleExtra.isNullOrBlank()) {
                        Text(
                            text = subtitleExtra,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (user.bio.isNotBlank()) {
                        Text(
                            text = user.bio,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isSelf) {
                Text(
                    text = "Your profile",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAddClick,
                        enabled = !requestSent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("send_friend_request_button_${user.userId}")
                    ) {
                        Icon(
                            imageVector = if (requestSent) Icons.Default.CheckCircle else Icons.Default.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (requestSent) "Sent" else "Add")
                    }

                    OutlinedButton(
                        onClick = onChatClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("direct_message_button_${user.userId}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Chat")
                    }
                }
            }
        }
    }
}

@Composable
fun CreateGroupDialog(
    repository: ChatRepository,
    availableFriends: List<UserProfile>,
    onDismiss: () -> Unit,
    onGroupCreated: (String) -> Unit
) {
    var groupTitle by remember { mutableStateOf("") }
    val selectedMembers = remember { mutableStateListOf<UserProfile>() }
    var isCreating by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("New Group Chat", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = groupTitle,
                    onValueChange = {
                        groupTitle = it
                        errorMessage = null
                    },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_title_input")
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Select Participants (${selectedMembers.size} selected)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (availableFriends.isEmpty()) {
                    Text(
                        text = "Add friends first to include them in group chats.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                    ) {
                        items(availableFriends) { friend ->
                            val isChecked = selectedMembers.any { it.userId == friend.userId }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isChecked) {
                                            selectedMembers.removeAll { it.userId == friend.userId }
                                        } else {
                                            selectedMembers.add(friend)
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        if (checked) selectedMembers.add(friend)
                                        else selectedMembers.removeAll { it.userId == friend.userId }
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                UserAvatar(name = friend.displayName, avatarKey = friend.avatarUrl, size = 32)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(friend.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text("@${friend.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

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
                    val cleanTitle = groupTitle.trim()
                    if (cleanTitle.isBlank()) {
                        errorMessage = "Please enter a group name."
                        return@Button
                    }
                    if (selectedMembers.isEmpty()) {
                        errorMessage = "Select at least one participant."
                        return@Button
                    }

                    isCreating = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val result = repository.createGroupConversation(cleanTitle, selectedMembers.toList())
                            if (result.isSuccess) {
                                onGroupCreated(result.getOrThrow())
                                onDismiss()
                            } else {
                                errorMessage = result.exceptionOrNull()?.message ?: "Failed to create group."
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = e.localizedMessage ?: "Failed to create group."
                        } finally {
                            isCreating = false
                        }
                    }
                },
                enabled = !isCreating,
                modifier = Modifier.testTag("confirm_create_group_button")
            ) {
                if (isCreating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Create Group")
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
