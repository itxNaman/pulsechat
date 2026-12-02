package com.example.ui.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.StatusNote
import com.example.data.model.UserProfile
import com.example.data.model.isActiveAt
import com.example.data.music.SongSearchService
import com.example.data.music.SongTrack
import com.example.ui.chat.UserAvatar
import com.example.util.MusicClipPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val QUICK_SONG_CHIPS = listOf(
    "Arijit Singh",
    "The Weeknd",
    "Lo-Fi Chill",
    "AP Dhillon",
    "Taylor Swift",
    "Bollywood Hits"
)

@Composable
fun StatusNotesTray(
    currentUserId: String,
    currentProfile: UserProfile?,
    statusNotes: List<StatusNote>,
    peerProfiles: Map<String, UserProfile>,
    onClickMyNote: (StatusNote?) -> Unit,
    onClickFriendNote: (StatusNote) -> Unit,
    modifier: Modifier = Modifier
) {
    val nowMs = remember(statusNotes) { System.currentTimeMillis() }
    val activeNotes = remember(statusNotes, nowMs) {
        statusNotes.filter { it.isActiveAt(nowMs) }
    }
    val myNote = remember(activeNotes, currentUserId) {
        activeNotes.firstOrNull { it.userId == currentUserId }
    }
    val friendNotes = remember(activeNotes, currentUserId) {
        activeNotes.filter { it.userId != currentUserId }
    }
    val playbackState by MusicClipPlayer.state.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("notes_tray"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "my_note_bubble") {
                val isPlayingMine = myNote?.previewUrl?.isNotBlank() == true &&
                    playbackState.activeUrl == myNote.previewUrl &&
                    playbackState.isPlaying
                NoteAvatarBubble(
                    label = stringResource(R.string.notes_your_note_label),
                    displayName = currentProfile?.displayName?.ifBlank { "You" } ?: "You",
                    avatarKey = currentProfile?.avatarUrl.orEmpty(),
                    noteText = myNote?.noteText.orEmpty(),
                    trackTitle = myNote?.trackTitle.orEmpty(),
                    artistName = myNote?.artistName.orEmpty(),
                    artworkUrl = myNote?.artworkUrl.orEmpty(),
                    hasActiveNote = myNote != null,
                    isOwnBubble = true,
                    isPlaying = isPlayingMine,
                    onClick = { onClickMyNote(myNote) },
                    modifier = Modifier.testTag("my_note_bubble")
                )
            }

            items(friendNotes, key = { it.userId }) { note ->
                val livePeer = peerProfiles[note.userId]
                val name = livePeer?.displayName?.ifBlank { null }
                    ?: note.displayName.ifBlank { "Friend" }
                val avatar = livePeer?.avatarUrl?.ifBlank { null } ?: note.avatarUrl
                val isPlayingThis = note.previewUrl.isNotBlank() &&
                    playbackState.activeUrl == note.previewUrl &&
                    playbackState.isPlaying
                NoteAvatarBubble(
                    label = name.substringBefore(" "),
                    displayName = name,
                    avatarKey = avatar,
                    noteText = note.noteText,
                    trackTitle = note.trackTitle,
                    artistName = note.artistName,
                    artworkUrl = note.artworkUrl,
                    hasActiveNote = true,
                    isOwnBubble = false,
                    isPlaying = isPlayingThis,
                    onClick = { onClickFriendNote(note) },
                    modifier = Modifier.testTag("friend_note_bubble_${note.userId}")
                )
            }
        }
    }
}

@Composable
private fun NoteAvatarBubble(
    label: String,
    displayName: String,
    avatarKey: String,
    noteText: String,
    trackTitle: String,
    artistName: String,
    artworkUrl: String,
    hasActiveNote: Boolean,
    isOwnBubble: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasMusic = trackTitle.isNotBlank()
    val ringBrush = remember(hasMusic, isPlaying, hasActiveNote) {
        if (hasMusic || isPlaying) {
            Brush.linearGradient(
                colors = listOf(Color(0xFF00C853), Color(0xFF00B0FF), Color(0xFFE040FB))
            )
        } else {
            null
        }
    }

    Column(
        modifier = modifier
            .width(94.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(92.dp)
                .height(98.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            // Avatar with optional gradient music ring
            Box(
                modifier = Modifier
                    .padding(bottom = 2.dp)
                    .size(64.dp)
                    .then(
                        if (ringBrush != null) {
                            Modifier
                                .border(width = 2.5.dp, brush = ringBrush, shape = CircleShape)
                                .padding(4.dp)
                        } else {
                            Modifier.padding(2.dp)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                UserAvatar(
                    name = displayName,
                    avatarKey = avatarKey,
                    size = 56
                )
            }

            // Bottom-right badge: album art thumbnail or + badge
            if (artworkUrl.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surface),
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 2.dp)
                        .size(22.dp)
                ) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = trackTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.clip(CircleShape)
                    )
                }
            } else if (isOwnBubble && !hasActiveNote) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 2.dp)
                        .size(22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.notes_leave_note_hint),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Floating Instagram-style thought bubble overlapping top of avatar
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (hasActiveNote) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                tonalElevation = if (hasActiveNote) 4.dp else 1.dp,
                shadowElevation = if (hasActiveNote) 3.dp else 1.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isPlaying) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    }
                ),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(1f)
                    .width(90.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!hasActiveNote) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "Note / Song",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        if (noteText.isNotBlank()) {
                            Text(
                                text = noteText,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = if (hasMusic) 1 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasMusic) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = if (artistName.isNotBlank() && noteText.isBlank()) {
                                        "$trackTitle · $artistName"
                                    } else {
                                        trackTitle
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (isPlaying || hasActiveNote) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditStatusNoteSheet(
    currentProfile: UserProfile?,
    initialNote: StatusNote?,
    onDismiss: () -> Unit,
    onSave: suspend (noteText: String, track: SongTrack?) -> Result<Unit>,
    onClear: suspend () -> Result<Unit>
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var noteText by rememberSaveable { mutableStateOf(initialNote?.noteText.orEmpty()) }
    var selectedTrack by remember {
        mutableStateOf(
            if (initialNote != null && initialNote.previewUrl.isNotBlank()) {
                SongTrack(
                    trackId = initialNote.trackId,
                    title = initialNote.trackTitle,
                    artist = initialNote.artistName,
                    album = "",
                    artworkUrl = initialNote.artworkUrl,
                    previewUrl = initialNote.previewUrl
                )
            } else {
                null
            }
        )
    }
    var songQuery by rememberSaveable { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SongTrack>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }

    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val playbackState by MusicClipPlayer.state.collectAsStateWithLifecycle()

    fun runSearch(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        scope.launch {
            isSearching = true
            searchError = null
            hasSearched = true
            SongSearchService.searchSongs(clean).fold(
                onSuccess = { tracks ->
                    searchResults = tracks
                    isSearching = false
                },
                onFailure = { err ->
                    searchResults = emptyList()
                    searchError = err.localizedMessage ?: "Couldn't reach online song catalog."
                    isSearching = false
                }
            )
        }
    }

    // Debounced auto-search while typing >= 2 chars
    LaunchedEffect(songQuery) {
        val trimmed = songQuery.trim()
        if (trimmed.length < 2) return@LaunchedEffect
        delay(450L)
        isSearching = true
        searchError = null
        hasSearched = true
        SongSearchService.searchSongs(trimmed).fold(
            onSuccess = { tracks ->
                searchResults = tracks
                isSearching = false
            },
            onFailure = { err ->
                searchResults = emptyList()
                searchError = err.localizedMessage ?: "Couldn't reach online song catalog."
                isSearching = false
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            MusicClipPlayer.stop()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            MusicClipPlayer.stop()
            onDismiss()
        },
        sheetState = sheetState
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("note_editor_list"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // Header row
            item(key = "editor_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.notes_editor_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Visible to friends for 24 hours",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (initialNote != null) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    isSaving = true
                                    saveError = null
                                    val res = onClear()
                                    isSaving = false
                                    if (res.isSuccess) {
                                        MusicClipPlayer.stop()
                                        onDismiss()
                                    } else {
                                        saveError = res.exceptionOrNull()?.localizedMessage ?: "Failed to clear note."
                                    }
                                }
                            },
                            enabled = !isSaving,
                            modifier = Modifier.testTag("note_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.notes_clear_button),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Live bubble preview + selected track
            item(key = "editor_preview") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(
                            name = currentProfile?.displayName?.ifBlank { "You" } ?: "You",
                            avatarKey = currentProfile?.avatarUrl.orEmpty(),
                            size = 48
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = noteText.ifBlank {
                                    if (selectedTrack != null) "Listening to music" else "Write a thought or pick a song..."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (noteText.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (noteText.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selectedTrack != null) {
                                val track = selectedTrack!!
                                val isTrackPlaying = playbackState.activeUrl == track.previewUrl && playbackState.isPlaying
                                Spacer(modifier = Modifier.height(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (track.artworkUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = track.artworkUrl,
                                                contentDescription = track.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.MusicNote,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = track.artist,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { MusicClipPlayer.togglePlay(track.previewUrl, track.title) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isTrackPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = "Preview selected song",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (playbackState.activeUrl == track.previewUrl) {
                                                    MusicClipPlayer.stop()
                                                }
                                                selectedTrack = null
                                            },
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("note_remove_selected_song")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove selected song",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Note text input
            item(key = "editor_note_input") {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { if (it.length <= 60) noteText = it },
                    label = { Text("Share a thought...") },
                    placeholder = { Text("What are you up to right now?") },
                    supportingText = { Text("${noteText.length}/60") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_text_input")
                )
            }

            // Save action button
            item(key = "editor_save_row") {
                if (saveError != null) {
                    Text(
                        text = saveError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            isSaving = true
                            saveError = null
                            val res = onSave(noteText, selectedTrack)
                            isSaving = false
                            if (res.isSuccess) {
                                MusicClipPlayer.stop()
                                onDismiss()
                            } else {
                                saveError = res.exceptionOrNull()?.localizedMessage ?: "Couldn't share note."
                            }
                        }
                    },
                    enabled = !isSaving && (noteText.isNotBlank() || selectedTrack != null),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("note_save_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.notes_share_button))
                }
            }

            // Online song search section
            item(key = "editor_song_search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Add a 30s Online Song Clip",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = songQuery,
                            onValueChange = { songQuery = it },
                            placeholder = { Text("Search songs or artists...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (songQuery.isNotEmpty()) {
                                    IconButton(onClick = {
                                        songQuery = ""
                                        searchResults = emptyList()
                                        searchError = null
                                        hasSearched = false
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runSearch(songQuery) }),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("note_song_search_input")
                        )
                        FilledTonalIconButton(
                            onClick = { runSearch(songQuery) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("note_song_search_button")
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search songs")
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(QUICK_SONG_CHIPS) { preset ->
                            FilterChip(
                                selected = songQuery.equals(preset, ignoreCase = true),
                                onClick = {
                                    songQuery = preset
                                    runSearch(preset)
                                },
                                label = { Text(preset) }
                            )
                        }
                    }
                }
            }

            if (isSearching) {
                item(key = "song_loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Searching online catalog...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (searchError != null) {
                item(key = "song_error") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = searchError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { runSearch(songQuery) }) {
                                Text("Retry")
                            }
                        }
                    }
                }
            } else if (hasSearched && searchResults.isEmpty()) {
                item(key = "song_empty") {
                    Text(
                        text = "No playable 30s clips found for \"$songQuery\". Try another song or artist.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            } else {
                items(searchResults, key = { it.trackId }) { track ->
                    val isSelected = selectedTrack?.previewUrl == track.previewUrl
                    val isThisPlaying = playbackState.activeUrl == track.previewUrl && playbackState.isPlaying
                    val isThisLoading = playbackState.activeUrl == track.previewUrl && playbackState.isLoading
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = if (isSelected) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTrack = track }
                            .testTag("song_result_${track.trackId}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                if (track.artworkUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = track.artworkUrl,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${track.artist} · 30s preview",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { MusicClipPlayer.togglePlay(track.previewUrl, track.title) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("song_preview_btn_${track.trackId}")
                            ) {
                                if (isThisLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = if (isThisPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isThisPlaying) "Pause preview" else "Play preview"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendNotePlayerSheet(
    note: StatusNote,
    liveProfile: UserProfile?,
    onDismiss: () -> Unit,
    onReplyInChat: (friendUserId: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val playbackState by MusicClipPlayer.state.collectAsStateWithLifecycle()

    val displayName = liveProfile?.displayName?.ifBlank { null }
        ?: note.displayName.ifBlank { "Friend" }
    val username = liveProfile?.username?.ifBlank { null } ?: note.username
    val avatarKey = liveProfile?.avatarUrl?.ifBlank { null } ?: note.avatarUrl

    val remainingHours = remember(note.expiresAtMs) {
        val diffMs = (note.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
        val hours = (diffMs / (60L * 60L * 1000L)).toInt()
        if (hours >= 1) "${hours}h left" else "Under 1h left"
    }

    // Auto-start 30s music clip when opening friend's note bubble
    LaunchedEffect(note.userId, note.previewUrl) {
        if (note.previewUrl.isNotBlank()) {
            MusicClipPlayer.togglePlay(
                previewUrl = note.previewUrl,
                trackTitle = note.trackTitle,
                loop = true
            )
        }
    }

    DisposableEffect(note.userId) {
        onDispose {
            MusicClipPlayer.stop()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            MusicClipPlayer.stop()
            onDismiss()
        },
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UserAvatar(name = displayName, avatarKey = avatarKey, size = 50)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (username.isNotBlank()) {
                            Text(
                                text = "@$username · ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = remainingHours,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (note.noteText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "\"${note.noteText}\"",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            if (note.previewUrl.isNotBlank()) {
                val isThisActive = playbackState.activeUrl == note.previewUrl
                val isPlaying = isThisActive && playbackState.isPlaying
                val isLoading = isThisActive && playbackState.isLoading
                val progress = if (isThisActive && playbackState.durationMs > 0L) {
                    (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                if (note.artworkUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = note.artworkUrl,
                                        contentDescription = note.trackTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = note.trackTitle.ifBlank { "Song Clip" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (note.artistName.isNotBlank()) {
                                    Text(
                                        text = note.artistName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${formatClipSec(if (isThisActive) playbackState.positionMs else 0L)} / ${formatClipSec(playbackState.durationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    MusicClipPlayer.togglePlay(
                                        previewUrl = note.previewUrl,
                                        trackTitle = note.trackTitle,
                                        loop = true
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("friend_note_play_toggle")
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause clip" else "Play clip"
                                    )
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 4.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )

                        if (playbackState.errorMessage != null) {
                            Text(
                                text = playbackState.errorMessage!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        MusicClipPlayer.stop()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Close")
                }
                FilledTonalButton(
                    onClick = {
                        MusicClipPlayer.stop()
                        onReplyInChat(note.userId)
                    },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("friend_note_reply_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.notes_reply_in_chat))
                }
            }
        }
    }
}

private fun formatClipSec(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}
