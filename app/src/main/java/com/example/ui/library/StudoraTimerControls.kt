package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.PomodoroConfig

enum class StudoraSubScreen {
    HISTORY,
    ANALYTICS,
    NOTES,
    ROOMS,
    GOALS,
    LEADERBOARD
}

@Composable
fun StudoraSuiteHubCard(
    sessionsCount: Int,
    streakDays: Int,
    notesCount: Int,
    roomsCount: Int,
    activeGoalsCount: Int,
    leaderboardJoined: Boolean,
    onNavigate: (StudoraSubScreen) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studora_suite_hub")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Study Suite",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SuiteTile(
                    icon = Icons.Default.History,
                    title = "History",
                    subtitle = "$sessionsCount logged",
                    testTag = "studora_nav_history",
                    onClick = { onNavigate(StudoraSubScreen.HISTORY) },
                    modifier = Modifier.weight(1f)
                )
                SuiteTile(
                    icon = Icons.Default.Analytics,
                    title = "Analytics",
                    subtitle = "${streakDays}d streak",
                    testTag = "studora_nav_analytics",
                    onClick = { onNavigate(StudoraSubScreen.ANALYTICS) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SuiteTile(
                    icon = Icons.Default.Description,
                    title = "Notes",
                    subtitle = "$notesCount notes",
                    testTag = "studora_nav_notes",
                    onClick = { onNavigate(StudoraSubScreen.NOTES) },
                    modifier = Modifier.weight(1f)
                )
                SuiteTile(
                    icon = Icons.Default.Groups,
                    title = "Rooms",
                    subtitle = "$roomsCount active",
                    testTag = "studora_nav_rooms",
                    onClick = { onNavigate(StudoraSubScreen.ROOMS) },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SuiteTile(
                    icon = Icons.Default.Flag,
                    title = "Goals & Badges",
                    subtitle = "$activeGoalsCount goals",
                    testTag = "studora_nav_goals",
                    onClick = { onNavigate(StudoraSubScreen.GOALS) },
                    modifier = Modifier.weight(1f)
                )
                SuiteTile(
                    icon = Icons.Default.Leaderboard,
                    title = "Leaderboard",
                    subtitle = if (leaderboardJoined) "Opted in" else "Opt-in",
                    testTag = "studora_nav_leaderboard",
                    onClick = { onNavigate(StudoraSubScreen.LEADERBOARD) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SuiteTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CustomCountdownDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var minsText by remember { mutableStateOf(initialMinutes.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Timer Duration", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = minsText,
                onValueChange = { minsText = it.filter { ch -> ch.isDigit() }.take(3) },
                label = { Text("Minutes (1–720)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_countdown_minutes_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val mins = (minsText.toIntOrNull() ?: 25).coerceIn(1, 720)
                    onConfirm(mins)
                },
                modifier = Modifier.testTag("custom_countdown_confirm_button")
            ) {
                Text("Set Timer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PomodoroConfigDialog(
    initial: PomodoroConfig,
    onDismiss: () -> Unit,
    onConfirm: (PomodoroConfig) -> Unit
) {
    var focusText by remember { mutableStateOf(initial.focusMinutes.toString()) }
    var shortText by remember { mutableStateOf(initial.shortBreakMinutes.toString()) }
    var longText by remember { mutableStateOf(initial.longBreakMinutes.toString()) }
    var roundsText by remember { mutableStateOf(initial.rounds.toString()) }
    var noBreaks by remember { mutableStateOf(initial.noBreaks) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pomodoro Settings", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = focusText,
                        onValueChange = { focusText = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text("Focus (m)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = roundsText,
                        onValueChange = { roundsText = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Rounds") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = shortText,
                        onValueChange = { shortText = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Short Break (m)") },
                        enabled = !noBreaks,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = longText,
                        onValueChange = { longText = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Long Break (m)") },
                        enabled = !noBreaks,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { noBreaks = !noBreaks },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = noBreaks, onCheckedChange = { noBreaks = it })
                    Text("No breaks (continuous rounds)", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        PomodoroConfig(
                            focusMinutes = (focusText.toIntOrNull() ?: 25).coerceIn(1, 180),
                            shortBreakMinutes = (shortText.toIntOrNull() ?: 5).coerceIn(1, 60),
                            longBreakMinutes = (longText.toIntOrNull() ?: 15).coerceIn(1, 90),
                            rounds = (roundsText.toIntOrNull() ?: 4).coerceIn(1, 12),
                            noBreaks = noBreaks
                        )
                    )
                },
                modifier = Modifier.testTag("pomodoro_config_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
