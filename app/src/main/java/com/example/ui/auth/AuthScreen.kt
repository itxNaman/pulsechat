package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthMissingActivityForRecaptchaException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var isPhoneLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var autoSignInJob by remember { mutableStateOf<Job?>(null) }

    // Phone Number OTP state (saveable across Chrome / reCAPTCHA activity transitions)
    var showPhoneAuth by rememberSaveable { mutableStateOf(false) }
    var selectedCountryCode by rememberSaveable { mutableStateOf("+91") }
    var phoneInput by rememberSaveable { mutableStateOf("") }
    var otpCode by rememberSaveable { mutableStateOf("") }
    var verificationId by rememberSaveable { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var phoneStatusInfo by rememberSaveable { mutableStateOf<String?>(null) }
    var resendCooldownSec by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(resendCooldownSec) {
        if (resendCooldownSec > 0) {
            delay(1000L)
            resendCooldownSec--
        }
    }

    // Fail-safe watchdog so a stalled reCAPTCHA/Play Integrity flow can never permanently lock Auth buttons
    LaunchedEffect(isPhoneLoading) {
        if (isPhoneLoading) {
            delay(35_000L)
            if (isPhoneLoading) {
                isPhoneLoading = false
                phoneStatusInfo = null
                errorMessage = "Phone verification timed out. Please check your connection and try again."
            }
        }
    }

    LaunchedEffect(Unit) {
        autoSignInJob = attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onSuccess = {
                onAuthSuccess()
            },
            onUnauthenticated = { }
        )
    }

    fun normalizeE164Phone(): String {
        val raw = phoneInput.trim().replace(" ", "").replace("-", "")
        return if (raw.startsWith("+")) {
            "+" + raw.drop(1).filter { it.isDigit() }
        } else {
            val digits = raw.filter { it.isDigit() }.trimStart('0')
            if (digits.isEmpty()) "" else "$selectedCountryCode$digits"
        }
    }

    fun sendPhoneOtp(forceResend: Boolean = false) {
        autoSignInJob?.cancel()
        val activity = context.findActivity()
        if (activity == null) {
            errorMessage = "Unable to launch phone verification from this context."
            return
        }
        val cleanPhone = normalizeE164Phone()
        if (!cleanPhone.startsWith("+") || cleanPhone.length < 10 || cleanPhone.length > 16) {
            errorMessage = "Enter a valid phone number (e.g. $selectedCountryCode 9876543210)."
            return
        }

        isPhoneLoading = true
        errorMessage = null
        phoneStatusInfo = "Checking number & sending verification..."

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                scope.launch {
                    try {
                        Firebase.auth.signInWithCredential(credential).await()
                        isPhoneLoading = false
                        onAuthSuccess()
                    } catch (e: CancellationException) {
                        isPhoneLoading = false
                        throw e
                    } catch (e: Exception) {
                        isPhoneLoading = false
                        errorMessage = e.localizedMessage ?: "Auto verification failed."
                    }
                }
            }

            override fun onVerificationFailed(e: FirebaseException) {
                isPhoneLoading = false
                phoneStatusInfo = null
                val code = (e as? FirebaseAuthException)?.errorCode.orEmpty()
                val msg = e.localizedMessage.orEmpty()
                Log.e("AuthScreen", "Phone verification failed [code=$code]: $msg", e)
                errorMessage = when {
                    e is FirebaseAuthInvalidCredentialsException ->
                        "Invalid phone number or verification format. Check your country code & digits."
                    e is FirebaseTooManyRequestsException ->
                        "SMS quota exceeded or too many attempts. Try again later or use Sign in with Google."
                    e is FirebaseAuthMissingActivityForRecaptchaException ->
                        "reCAPTCHA check requires a visible Activity window. Please try again."
                    msg.contains("BILLING_NOT_ENABLED", ignoreCase = true) ->
                        "Real SMS OTP requires a Firebase Blaze billing plan. Sign in free with Google, or add a test phone number in Firebase Console."
                    msg.contains("SMS_NOT_ALLOWED", ignoreCase = true) ||
                        msg.contains("region", ignoreCase = true) ->
                        "SMS OTP for this country is disabled in Firebase Console (Authentication -> Settings -> SMS region policy). ($msg)"
                    code == "ERROR_OPERATION_NOT_ALLOWED" ||
                        msg.contains("operation is not allowed", ignoreCase = true) ->
                        "Firebase blocked Phone OTP (${code.ifBlank { "OPERATION_NOT_ALLOWED" }}): ${msg.ifBlank { "SMS may require Blaze billing or SMS region approval." }} Use Sign in with Google instead."
                    else -> msg.ifBlank {
                        "Phone verification failed. Please check your connection or use Sign in with Google."
                    }
                }
            }

            override fun onCodeSent(
                verId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                isPhoneLoading = false
                verificationId = verId
                resendToken = token
                resendCooldownSec = 60
                phoneStatusInfo = "6-digit OTP sent to $cleanPhone"
            }

            override fun onCodeAutoRetrievalTimeOut(verId: String) {
                isPhoneLoading = false
                verificationId = verId
                phoneStatusInfo = "Enter the 6-digit SMS code sent to $cleanPhone"
            }
        }

        try {
            val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
                .setPhoneNumber(cleanPhone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(callbacks)

            if (forceResend && resendToken != null) {
                builder.setForceResendingToken(resendToken!!)
            }
            PhoneAuthProvider.verifyPhoneNumber(builder.build())
        } catch (e: Exception) {
            isPhoneLoading = false
            phoneStatusInfo = null
            errorMessage = e.localizedMessage ?: "Unable to start phone verification."
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Logo & Hero Header
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ChatBubble,
                        contentDescription = "PulseChat Logo",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "PulseChat",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Real-time, private messaging with friends, voice calls, and shared study tracking.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Feature Highlights Cards (compact when Phone OTP card is expanded)
            AnimatedVisibility(visible = !showPhoneAuth) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FeatureRow(
                        icon = Icons.Default.ChatBubble,
                        title = "Instant 1-on-1 & Group Chats",
                        subtitle = "Live delivery, read ticks & background alerts"
                    )
                    FeatureRow(
                        icon = Icons.Default.PhotoCamera,
                        title = "Rich Media, Voice & Calling",
                        subtitle = "Share photos, voice notes, files & real-time calls"
                    )
                    FeatureRow(
                        icon = Icons.Default.Group,
                        title = "Exact Handles & Phone Contacts",
                        subtitle = "Private exact @username search & contact matching"
                    )
                    FeatureRow(
                        icon = Icons.Default.Lock,
                        title = "Verified Cloud Security",
                        subtitle = "Zero-trust Firebase security rules"
                    )
                }
            }

            // Phone OTP Flow Card
            AnimatedVisibility(visible = showPhoneAuth) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Sign in with Phone OTP",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pick country code or enter full international number with +.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (verificationId == null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "+91" to "IN +91",
                                    "+1" to "US +1",
                                    "+44" to "UK +44",
                                    "+971" to "UAE +971",
                                    "+61" to "AU +61"
                                ).forEach { (code, label) ->
                                    FilterChip(
                                        selected = selectedCountryCode == code,
                                        onClick = {
                                            selectedCountryCode = code
                                            errorMessage = null
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { input ->
                                phoneInput = input.filter { it.isDigit() || it == '+' }
                                errorMessage = null
                            },
                            label = { Text("Phone Number") },
                            placeholder = { Text("9876543210 or +919876543210") },
                            prefix = {
                                if (!phoneInput.startsWith("+")) {
                                    Text("$selectedCountryCode ")
                                }
                            },
                            leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            enabled = verificationId == null && !isPhoneLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("phone_auth_number_input")
                        )

                        if (phoneStatusInfo != null) {
                            Text(
                                text = phoneStatusInfo ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (verificationId == null) {
                            Button(
                                onClick = { sendPhoneOtp(forceResend = false) },
                                enabled = !isPhoneLoading,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("phone_auth_send_otp_button")
                            ) {
                                if (isPhoneLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sending OTP...")
                                } else {
                                    Text("Send OTP")
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = otpCode,
                                onValueChange = { input ->
                                    val digits = input.filter { it.isDigit() }
                                    if (digits.length <= 6) otpCode = digits
                                    errorMessage = null
                                },
                                label = { Text("6-Digit OTP Code") },
                                leadingIcon = { Icon(Icons.Default.Pin, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("phone_auth_otp_input")
                            )

                            Button(
                                onClick = {
                                    val verId = verificationId ?: return@Button
                                    if (otpCode.length < 6) {
                                        errorMessage = "Enter the 6-digit OTP code."
                                        return@Button
                                    }
                                    isPhoneLoading = true
                                    errorMessage = null
                                    scope.launch {
                                        try {
                                            val credential = PhoneAuthProvider.getCredential(verId, otpCode)
                                            Firebase.auth.signInWithCredential(credential).await()
                                            isPhoneLoading = false
                                            onAuthSuccess()
                                        } catch (e: CancellationException) {
                                            isPhoneLoading = false
                                            throw e
                                        } catch (e: Exception) {
                                            isPhoneLoading = false
                                            errorMessage = when (e) {
                                                is FirebaseAuthInvalidCredentialsException -> "Incorrect OTP code. Check the SMS and try again."
                                                else -> e.localizedMessage ?: "OTP verification failed. Please try again."
                                            }
                                        }
                                    }
                                },
                                enabled = !isPhoneLoading,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("phone_auth_verify_otp_button")
                            ) {
                                if (isPhoneLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Verifying...")
                                } else {
                                    Text("Verify & Sign In")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(
                                    onClick = {
                                        isPhoneLoading = false
                                        verificationId = null
                                        otpCode = ""
                                        phoneStatusInfo = null
                                        resendCooldownSec = 0
                                    }
                                ) {
                                    Text("Change Number")
                                }
                                TextButton(
                                    onClick = { sendPhoneOtp(forceResend = true) },
                                    enabled = !isPhoneLoading && resendCooldownSec == 0
                                ) {
                                    Text(
                                        if (resendCooldownSec > 0) "Resend in ${resendCooldownSec}s"
                                        else "Resend OTP"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Bottom CTA
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                            .testTag("auth_error_text")
                    )
                }

                Button(
                    onClick = {
                        autoSignInJob?.cancel()
                        isPhoneLoading = false
                        isGoogleLoading = true
                        errorMessage = null
                        signInWithGoogle(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onSuccess = {
                                isGoogleLoading = false
                                onAuthSuccess()
                            },
                            onError = { err ->
                                isGoogleLoading = false
                                errorMessage = err
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            },
                            onCancelled = { reason ->
                                isGoogleLoading = false
                                errorMessage = reason
                            }
                        )
                    },
                    enabled = !isGoogleLoading,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("google_sign_in_button")
                ) {
                    if (isGoogleLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Opening Google Sign-In...")
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Sign in with Google",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f))
                    Text(
                        text = "  OR  ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        autoSignInJob?.cancel()
                        isPhoneLoading = false
                        isGoogleLoading = false
                        showPhoneAuth = !showPhoneAuth
                        errorMessage = null
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("toggle_phone_otp_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Phone,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (showPhoneAuth) "Hide Phone OTP" else "Sign in with Phone Number (OTP)",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "By signing in, you agree to connect to PulseChat cloud messaging.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun FeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSuccess: () -> Unit,
    onUnauthenticated: () -> Unit
): Job {
    if (Firebase.auth.currentUser != null) {
        onSuccess()
        return Job().apply { complete() }
    }
    val activity = context.findActivity()
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return Job().apply { complete() }
    }
    if (activity == null) {
        onUnauthenticated()
        return Job().apply { complete() }
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return scope.launch {
        try {
            val result = withTimeoutOrNull(12_000L) {
                credentialManager.getCredential(activity, request)
            }
            val credential = result?.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                Firebase.auth.signInWithCredential(authCredential).await()
                onSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun signInWithGoogle(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    onCancelled: (String) -> Unit
) {
    val activity = context.findActivity()
    if (activity == null) {
        onError("Unable to open Google Sign-In window from this screen.")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onError("Google Sign-In configuration missing: default_web_client_id")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()

    scope.launch {
        try {
            val result = try {
                withTimeoutOrNull(25_000L) {
                    credentialManager.getCredential(activity, request)
                }
            } catch (primaryErr: GetCredentialException) {
                if (primaryErr is GetCredentialCancellationException) throw primaryErr
                Log.w("Auth", "GetSignInWithGoogleOption failed (${primaryErr.javaClass.simpleName}), trying GetGoogleIdOption fallback", primaryErr)
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                withTimeoutOrNull(25_000L) {
                    credentialManager.getCredential(activity, fallbackRequest)
                }
            }

            if (result == null) {
                onError("Google Sign-In timed out. Check Google Play Services or try Phone Number (OTP).")
                return@launch
            }
            val credential = result.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                Firebase.auth.signInWithCredential(authCredential).await()
                onSuccess()
            } else {
                onError("Unexpected credential format received.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google credentials found on device: ${e.message}", e)
            onError("No Google account found on this device. Add a Google account in device Settings or sign in with Phone Number (OTP).")
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onCancelled("Google Sign-In cancelled. Tap \"Sign in with Google\" to try again or use Phone Number (OTP).")
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onError(e.localizedMessage ?: "Sign in failed. Please try again.")
        }
    }
}

fun signOutUser(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    beforeSignOut: suspend () -> Unit = {},
    onSignOutComplete: () -> Unit
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                beforeSignOut()
            } catch (e: Exception) {
                Log.w("Auth", "Pre-signout cleanup warning: ${e.message}")
            }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
