package com.example.ui.chat

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.launch

/**
 * Keeps an in-memory session grace window so unlocking a locked chat stays effortless
 * when hopping in and out of conversations, while still relocking automatically or on demand.
 */
object ChatLockSessionManager {
    private const val SESSION_UNLOCK_WINDOW_MS = 3 * 60 * 1000L
    private val unlockedUntilByUser = mutableStateMapOf<String, Long>()

    fun isUnlocked(userId: String): Boolean {
        val until = unlockedUntilByUser[userId] ?: return false
        return System.currentTimeMillis() < until
    }

    fun markUnlocked(userId: String) {
        unlockedUntilByUser[userId] = System.currentTimeMillis() + SESSION_UNLOCK_WINDOW_MS
    }

    fun relock(userId: String) {
        unlockedUntilByUser.remove(userId)
    }
}

fun canUseBiometrics(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val bm = context.getSystemService(BiometricManager::class.java) ?: return false
        val status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        } else {
            @Suppress("DEPRECATION")
            bm.canAuthenticate()
        }
        return status == BiometricManager.BIOMETRIC_SUCCESS
    }
    return true
}

@RequiresApi(Build.VERSION_CODES.P)
fun triggerBiometricUnlock(
    context: Context,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onFallbackPin: () -> Unit
) {
    try {
        val signal = CancellationSignal()
        val prompt = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButton("Use PIN", context.mainExecutor) { _, _ ->
                onFallbackPin()
            }
            .build()

        prompt.authenticate(
            signal,
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onFallbackPin()
                }
            }
        )
    } catch (_: Exception) {
        onFallbackPin()
    }
}

@Composable
fun ChatLockDialog(
    existingPinHash: String,
    title: String,
    subtitle: String,
    repository: ChatRepository,
    onUnlocked: (savedPinHash: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isSetupMode = existingPinHash.isBlank()
    val biometricsAvailable = remember(context) { canUseBiometrics(context) }

    var pinInput by remember { mutableStateOf("") }
    var firstSetupPin by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    // Trigger system fingerprint/face unlock automatically if a lock PIN is already configured
    LaunchedEffect(existingPinHash, biometricsAvailable) {
        if (!isSetupMode && biometricsAvailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            triggerBiometricUnlock(
                context = context,
                title = title,
                subtitle = subtitle,
                onSuccess = { onUnlocked(null) },
                onFallbackPin = { /* Stay open cleanly on the 4-digit PIN pad */ }
            )
        }
    }

    fun handleDigit(digit: String) {
        if (isSaving || pinInput.length >= 4) return
        errorMessage = null
        val updated = pinInput + digit
        pinInput = updated
        if (updated.length == 4) {
            if (isSetupMode) {
                if (firstSetupPin == null) {
                    firstSetupPin = updated
                    pinInput = ""
                } else if (firstSetupPin != updated) {
                    errorMessage = "PINs did not match. Try again."
                    firstSetupPin = null
                    pinInput = ""
                } else {
                    isSaving = true
                    scope.launch {
                        val res = repository.saveLockPinHash(updated)
                        isSaving = false
                        if (res.isSuccess) {
                            onUnlocked(res.getOrNull())
                        } else {
                            errorMessage = res.exceptionOrNull()?.message ?: "Could not save PIN."
                            firstSetupPin = null
                            pinInput = ""
                        }
                    }
                }
            } else {
                val enteredHash = repository.hashChatLockPin(updated)
                if (enteredHash == existingPinHash) {
                    onUnlocked(null)
                } else {
                    errorMessage = "Incorrect PIN. Try again."
                    pinInput = ""
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = when {
                        isSetupMode && firstSetupPin == null -> "Create Quick 4-Digit PIN"
                        isSetupMode -> "Confirm Your 4-Digit PIN"
                        else -> title
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (isSetupMode) {
                        "Used once per session to keep locked chats private"
                    } else {
                        subtitle
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                // 4-dot PIN indicator
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { index ->
                        val filled = index < pinInput.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                    shape = CircleShape
                                )
                        )
                    }
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMessage ?: "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Fast Numeric Keypad
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            row.forEach { digit ->
                                PinKeyButton(
                                    label = digit,
                                    onClick = { handleDigit(digit) },
                                    modifier = Modifier.testTag("pin_key_$digit")
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isSetupMode && biometricsAvailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            IconButton(
                                onClick = {
                                    triggerBiometricUnlock(
                                        context = context,
                                        title = title,
                                        subtitle = subtitle,
                                        onSuccess = { onUnlocked(null) },
                                        onFallbackPin = {}
                                    )
                                },
                                modifier = Modifier
                                    .size(58.dp)
                                    .testTag("pin_biometric_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = "Unlock with Biometrics",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.size(58.dp))
                        }

                        PinKeyButton(
                            label = "0",
                            onClick = { handleDigit("0") },
                            modifier = Modifier.testTag("pin_key_0")
                        )

                        IconButton(
                            onClick = {
                                if (pinInput.isNotEmpty()) {
                                    pinInput = pinInput.dropLast(1)
                                }
                            },
                            modifier = Modifier
                                .size(58.dp)
                                .testTag("pin_backspace_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = "Backspace",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun PinKeyButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(58.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
