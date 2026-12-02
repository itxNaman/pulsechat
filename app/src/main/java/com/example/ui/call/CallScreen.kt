package com.example.ui.call

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CallSession
import com.example.data.model.UserProfile
import com.example.data.repository.ChatRepository
import com.example.service.AppRuntimeState
import com.example.service.PulseSyncService
import com.example.ui.chat.UserAvatar
import com.example.util.CallAudioEngine
import com.example.util.MediaUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors

@Composable
fun CallScreen(
    callId: String,
    currentUserId: String,
    peerProfiles: Map<String, UserProfile> = emptyMap(),
    repository: ChatRepository,
    onCallFinished: () -> Unit
) {
    BackHandler { /* Call screen requires explicit hangup or decline */ }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val callSession by remember(callId) {
        repository.observeCallSession(callId)
    }.collectAsStateWithLifecycle(initialValue = null)

    val isVideoCall = callSession?.callType == "video"

    val audioChunks by remember(callId, callSession?.status) {
        if (callSession?.status == "accepted") {
            repository.observeCallAudioChunks(callId)
        } else {
            flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val remoteVideoFrame by remember(callId, callSession?.status, isVideoCall) {
        if (callSession?.status == "accepted" && isVideoCall) {
            repository.observeRemoteVideoFrame(callId)
        } else {
            flowOf(null)
        }
    }.collectAsStateWithLifecycle(initialValue = null)

    var isMuted by remember { mutableStateOf(false) }
    var isSpeaker by remember(isVideoCall) { mutableStateOf(isVideoCall) }
    var isCameraEnabled by remember { mutableStateOf(true) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var callDurationSec by remember { mutableIntStateOf(0) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.containsKey(Manifest.permission.RECORD_AUDIO)) {
            hasMicPermission = grants[Manifest.permission.RECORD_AUDIO] == true
        }
        if (grants.containsKey(Manifest.permission.CAMERA)) {
            hasCameraPermission = grants[Manifest.permission.CAMERA] == true
        }
    }

    val audioEngine = remember(callId) {
        CallAudioEngine(context) { seq, payload ->
            val session = callSession
            if (session != null && session.status == "accepted") {
                repository.sendCallAudioChunk(
                    callId = callId,
                    seq = seq,
                    payload = payload,
                    memberUids = listOf(session.callerId, session.calleeId)
                )
            }
        }
    }

    // Request runtime audio (and camera for video calls) permissions cleanly
    LaunchedEffect(isVideoCall) {
        val needed = mutableListOf<String>()
        if (!hasMicPermission) needed += Manifest.permission.RECORD_AUDIO
        if (isVideoCall && !hasCameraPermission) needed += Manifest.permission.CAMERA
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }

    // Ringback / Waiting / Busy telephony tones & Audio engine lifecycle
    LaunchedEffect(callSession?.status, hasMicPermission, callSession?.callerId) {
        val session = callSession ?: return@LaunchedEffect
        val status = session.status
        val isCaller = session.callerId == currentUserId

        if (status !in listOf("ringing", "waiting")) {
            PulseSyncService.stopRinging(context)
        }

        when {
            isCaller && status == "ringing" -> {
                audioEngine.startRingbackTone(scope, isWaitingTone = false)
            }
            isCaller && status == "waiting" -> {
                audioEngine.startRingbackTone(scope, isWaitingTone = true)
            }
            status == "accepted" -> {
                audioEngine.stopTone()
                if (isVideoCall) {
                    isSpeaker = true
                    audioEngine.setSpeakerphone(true)
                }
                if (hasMicPermission) {
                    audioEngine.start(scope)
                }
            }
            status == "busy" -> {
                audioEngine.stop()
                audioEngine.playBusyTone(scope)
                delay(1800L)
                audioEngine.stopTone()
                onCallFinished()
            }
            status == "rejected" || status == "ended" || status == "missed" -> {
                audioEngine.stop()
                if (isCaller && status == "rejected") {
                    audioEngine.playBusyTone(scope)
                    delay(1400L)
                } else {
                    delay(900L)
                }
                onCallFinished()
            }
        }
    }

    LaunchedEffect(audioChunks) {
        audioChunks.forEach { chunk ->
            audioEngine.playRemoteChunk(chunk.seq, chunk.payload)
        }
    }

    // Auto-mark call as missed if callee doesn't answer within 45 seconds
    LaunchedEffect(callId, callSession?.status, callSession?.callerId) {
        val session = callSession ?: return@LaunchedEffect
        if (session.callerId == currentUserId && session.status in listOf("ringing", "waiting")) {
            delay(45_000L)
            AppRuntimeState.processScope.launch {
                repository.updateCallStatus(callId, "missed")
            }
        }
    }

    LaunchedEffect(callSession?.status) {
        if (callSession?.status == "accepted") {
            callDurationSec = 0
            while (true) {
                delay(1000L)
                callDurationSec++
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            audioEngine.stop()
        }
    }

    val session: CallSession? = callSession
    val isCaller = session?.callerId == currentUserId
    val peerId = if (isCaller) session?.calleeId ?: "" else session?.callerId ?: ""
    val livePeer = peerProfiles[peerId]
    val peerName = livePeer?.displayName?.ifBlank { null }
        ?: if (isCaller) session?.calleeName ?: "Calling..." else session?.callerName ?: "Incoming Call"
    val peerAvatar = livePeer?.avatarUrl?.ifBlank { null }
        ?: if (isCaller) session?.calleeAvatar ?: "" else session?.callerAvatar ?: ""
    val status = session?.status ?: "ringing"

    val pulse = rememberInfiniteTransition(label = "call_pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val remoteBitmap = remember(remoteVideoFrame?.payload) {
        remoteVideoFrame?.payload?.let { payload ->
            MediaUtils.decodeBase64Bitmap(payload)
        }
    }

    val previewView = remember(callId) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val cameraExecutor = remember(callId) { Executors.newSingleThreadExecutor() }

    // Bind CameraX local preview + throttled remote frame transmitter when Video Call is enabled
    DisposableEffect(isVideoCall, hasCameraPermission, isCameraEnabled, useFrontCamera, status) {
        var provider: ProcessCameraProvider? = null
        var lastSentAtMs = 0L
        var frameSeq = 0

        if (isVideoCall && hasCameraPermission && isCameraEnabled && status != "ended" && status != "rejected" && status != "busy") {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                try {
                    val camProvider = future.get()
                    provider = camProvider
                    val selector = if (useFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        try {
                            val now = System.currentTimeMillis()
                            if (status == "accepted" && now - lastSentAtMs >= 220L) {
                                lastSentAtMs = now
                                val rawBmp = imageProxy.toBitmap()
                                val rot = imageProxy.imageInfo.rotationDegrees
                                val transformed = if (rot != 0) {
                                    val matrix = Matrix().apply {
                                        postRotate(rot.toFloat())
                                    }
                                    Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true)
                                        .also { if (it != rawBmp) rawBmp.recycle() }
                                } else {
                                    rawBmp
                                }
                                val maxSide = maxOf(transformed.width, transformed.height).coerceAtLeast(1)
                                val scale = 240f / maxSide.toFloat()
                                val dstW = (transformed.width * scale).toInt().coerceAtLeast(1)
                                val dstH = (transformed.height * scale).toInt().coerceAtLeast(1)
                                val scaled = Bitmap.createScaledBitmap(transformed, dstW, dstH, true)
                                if (scaled != transformed) transformed.recycle()

                                val baos = ByteArrayOutputStream()
                                scaled.compress(Bitmap.CompressFormat.JPEG, 55, baos)
                                scaled.recycle()

                                val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                                val currentSession = callSession
                                if (currentSession != null && dataUri.length <= 240_000) {
                                    val seqToSend = frameSeq++
                                    AppRuntimeState.processScope.launch {
                                        repository.sendCallVideoFrame(
                                            callId = callId,
                                            seq = seqToSend,
                                            payload = dataUri,
                                            facingFront = useFrontCamera,
                                            memberUids = listOf(currentSession.callerId, currentSession.calleeId)
                                        )
                                    }
                                }
                            }
                        } catch (_: Exception) {
                        } finally {
                            imageProxy.close()
                        }
                    }

                    camProvider.unbindAll()
                    camProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                } catch (_: Exception) {
                }
            }, ContextCompat.getMainExecutor(context))
        }

        onDispose {
            try {
                provider?.unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    val statusText = when (status) {
        "ringing" -> if (isCaller) "Calling..." else if (isVideoCall) "Incoming video call..." else "Incoming voice call..."
        "waiting" -> if (isCaller) "Ringing..." else if (isVideoCall) "Incoming video call..." else "Incoming voice call..."
        "busy" -> "Line busy • On another call"
        "accepted" -> String.format(
            Locale.getDefault(),
            "%02d:%02d",
            callDurationSec / 60,
            callDurationSec % 60
        )
        "rejected" -> "Call declined"
        "missed" -> "No answer"
        "ended" -> "Call ended"
        else -> status.replaceFirstChar { it.uppercase() }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF0B141A)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0F2A26),
                            Color(0xFF0B141A)
                        )
                    )
                )
        ) {
            // Remote Fullscreen Video Layer when connected in Video mode
            if (isVideoCall && status == "accepted" && remoteBitmap != null) {
                Image(
                    bitmap = remoteBitmap.asImageBitmap(),
                    contentDescription = "Remote Video",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.22f))
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Call Status Banner
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (isVideoCall) "PULSECHAT VIDEO CALL" else "PULSECHAT VOICE CALL",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF80CBC4),
                        letterSpacing = 1.5.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))

                    if (!(isVideoCall && status == "accepted" && remoteBitmap != null)) {
                        Box(
                            modifier = Modifier
                                .scale(if (status == "ringing" || status == "waiting") pulseScale else 1f)
                                .size(116.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            UserAvatar(name = peerName, avatarKey = peerAvatar, size = 96)
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    Text(
                        text = peerName,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (status == "busy" || status == "rejected") Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.85f)
                    )
                }

                // Bottom Controls
                if (!isCaller && (status == "ringing" || status == "waiting")) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 18.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = {
                                    PulseSyncService.stopRinging(context)
                                    AppRuntimeState.processScope.launch {
                                        repository.updateCallStatus(callId, "rejected")
                                    }
                                    onCallFinished()
                                },
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE53935))
                                    .testTag("decline_call_button")
                            ) {
                                Icon(Icons.Default.CallEnd, contentDescription = "Decline Call", tint = Color.White, modifier = Modifier.size(32.dp))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Decline", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = {
                                    PulseSyncService.stopRinging(context)
                                    val needed = mutableListOf<String>()
                                    if (!hasMicPermission) needed += Manifest.permission.RECORD_AUDIO
                                    if (isVideoCall && !hasCameraPermission) needed += Manifest.permission.CAMERA
                                    if (needed.isNotEmpty()) {
                                        permissionsLauncher.launch(needed.toTypedArray())
                                    }
                                    AppRuntimeState.processScope.launch {
                                        repository.updateCallStatus(callId, "accepted")
                                    }
                                },
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00A884))
                                    .testTag("accept_call_button")
                            ) {
                                Icon(
                                    imageVector = if (isVideoCall) Icons.Default.Videocam else Icons.Default.Call,
                                    contentDescription = "Accept Call",
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Accept", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isVideoCall) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                CallControlButton(
                                    icon = if (isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                    label = if (isCameraEnabled) "Cam On" else "Cam Off",
                                    active = !isCameraEnabled,
                                    onClick = { isCameraEnabled = !isCameraEnabled },
                                    tag = "video_toggle_camera_button"
                                )
                                CallControlButton(
                                    icon = Icons.Default.Cameraswitch,
                                    label = "Flip",
                                    active = false,
                                    onClick = { useFrontCamera = !useFrontCamera },
                                    tag = "video_flip_camera_button"
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CallControlButton(
                                icon = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                label = if (isMuted) "Unmute" else "Mute",
                                active = isMuted,
                                onClick = {
                                    isMuted = !isMuted
                                    audioEngine.isMuted = isMuted
                                },
                                tag = "mute_call_button"
                            )

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = {
                                        PulseSyncService.stopRinging(context)
                                        audioEngine.stop()
                                        AppRuntimeState.processScope.launch {
                                            repository.updateCallStatus(callId, "ended")
                                        }
                                        onCallFinished()
                                    },
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFE53935))
                                        .testTag("end_call_button")
                                ) {
                                    Icon(Icons.Default.CallEnd, contentDescription = "End Call", tint = Color.White, modifier = Modifier.size(32.dp))
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("End", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                            }

                            CallControlButton(
                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                label = "Speaker",
                                active = isSpeaker,
                                onClick = {
                                    isSpeaker = !isSpeaker
                                    audioEngine.setSpeakerphone(isSpeaker)
                                },
                                tag = "speaker_call_button"
                            )
                        }
                    }
                }
            }

            // Local PiP Camera Preview during active or outgoing Video Call
            if (isVideoCall && hasCameraPermission && isCameraEnabled && status !in listOf("ended", "rejected", "busy")) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .systemBarsPadding()
                        .padding(top = 18.dp, end = 16.dp)
                        .size(width = 104.dp, height = 148.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.5.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(if (active) Color.White else Color.White.copy(alpha = 0.14f))
                .testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color.Black else Color.White
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
    }
}
