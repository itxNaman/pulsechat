package com.example.ui.call

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.PhoneDisabled
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CallSession
import com.example.data.model.UserProfile
import com.example.ui.chat.UserAvatar
import com.example.ui.chat.formatTimestamp

@Composable
fun CallLogsTabContent(
    calls: List<CallSession>,
    currentUserId: String,
    peerProfiles: Map<String, UserProfile>,
    onStartAudioCall: (calleeId: String, calleeName: String, calleeAvatar: String) -> Unit,
    onStartVideoCall: (calleeId: String, calleeName: String, calleeAvatar: String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (calls.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(32.dp)
                .testTag("call_logs_empty"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Call,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "No recent calls yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Your voice and video call history with friends will show up here with quick 1-tap callback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("call_logs_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(calls, key = { it.id }) { call ->
                val isOutgoing = call.callerId == currentUserId
                val peerId = if (isOutgoing) call.calleeId else call.callerId
                val livePeer = peerProfiles[peerId]
                val peerName = livePeer?.displayName?.ifBlank { null }
                    ?: (if (isOutgoing) call.calleeName else call.callerName).ifBlank { "PulseChat User" }
                val peerAvatar = livePeer?.avatarUrl?.ifBlank { null }
                    ?: (if (isOutgoing) call.calleeAvatar else call.callerAvatar)
                val isVideo = call.callType == "video"

                val (statusLabel, statusColor, statusIcon) = when {
                    call.status == "busy" -> Triple(
                        if (isOutgoing) "Busy" else "Missed (Busy)",
                        Color(0xFFD97706),
                        Icons.Default.PhoneDisabled
                    )
                    call.status == "rejected" -> Triple(
                        if (isOutgoing) "Declined" else "Declined",
                        MaterialTheme.colorScheme.error,
                        Icons.AutoMirrored.Filled.CallMissed
                    )
                    call.status == "missed" || (!isOutgoing && call.status in listOf("ringing", "waiting")) -> Triple(
                        if (isOutgoing) "No answer" else "Missed",
                        MaterialTheme.colorScheme.error,
                        Icons.AutoMirrored.Filled.CallMissed
                    )
                    isOutgoing -> Triple(
                        "Outgoing",
                        MaterialTheme.colorScheme.primary,
                        Icons.AutoMirrored.Filled.CallMade
                    )
                    else -> Triple(
                        "Incoming",
                        Color(0xFF16A34A),
                        Icons.AutoMirrored.Filled.CallReceived
                    )
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_log_item_${call.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(name = peerName, avatarKey = peerAvatar, size = 46)
                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = peerName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isVideo) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ) {
                                    Text(
                                        text = if (isVideo) "Video" else "Audio",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(3.dp))

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = statusIcon,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "$statusLabel • ${formatTimestamp(call.createdAt).ifBlank { "Just now" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = statusColor
                                )
                            }
                        }

                        IconButton(
                            onClick = { onStartAudioCall(peerId, peerName, peerAvatar) },
                            modifier = Modifier.testTag("call_log_audio_${call.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Voice Call $peerName",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        IconButton(
                            onClick = { onStartVideoCall(peerId, peerName, peerAvatar) },
                            modifier = Modifier.testTag("call_log_video_${call.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = "Video Call $peerName",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }
    }
}
