package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.model.ChatMessage
import com.example.util.AppCheckDiagnostics
import com.example.util.AppCheckProviderMode
import com.example.util.ensureAppCheckTokenReady
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "PulseAiViewModel"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "try again"
)

sealed interface AiTextUiState {
    data object Idle : AiTextUiState
    data object Loading : AiTextUiState
    data class Streaming(val text: String) : AiTextUiState
    data class Success(val text: String) : AiTextUiState
    data class Error(val message: String) : AiTextUiState
}

sealed interface SmartReplyUiState {
    data object Idle : SmartReplyUiState
    data object Loading : SmartReplyUiState
    data class Success(val replies: List<String>) : SmartReplyUiState
    data class Error(val message: String) : SmartReplyUiState
}

data class StudyQuizQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

sealed interface StudyQuizUiState {
    data object Idle : StudyQuizUiState
    data object Loading : StudyQuizUiState
    data class Success(
        val topic: String,
        val questions: List<StudyQuizQuestion>
    ) : StudyQuizUiState
    data class Error(val message: String) : StudyQuizUiState
}

data class StudyBuddyTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val hasImage: Boolean = false
)

class PulseAiViewModel : ViewModel() {

    private fun createGeneralModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are PulseChat's helpful built-in AI assistant. " +
                        "Be accurate, concise, friendly, and clear."
                )
            }
        )

    private val primaryGeneralModel by lazy { createGeneralModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackGeneralModel by lazy { createGeneralModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    // Latency-sensitive Smart Reply & Polish Draft: Flash-Lite MINIMAL primary -> Hydrogen LOW failover
    private fun createSmartReplyModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        val schema = Schema.obj(
            properties = mapOf(
                "replies" to Schema.array(
                    items = Schema.string(description = "A concise natural reply option under 12 words"),
                    description = "Exactly 3 distinct natural reply options"
                )
            )
        )
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private val primarySmartReplyModel by lazy { createSmartReplyModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }
    private val fallbackSmartReplyModel by lazy { createSmartReplyModel(PRIMARY_MODEL, ThinkingLevel.LOW) }

    private fun createQuizModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        val questionSchema = Schema.obj(
            properties = mapOf(
                "question" to Schema.string(description = "Clear practice question"),
                "options" to Schema.array(
                    items = Schema.string(description = "Answer choice"),
                    description = "Exactly 4 concise options"
                ),
                "correctIndex" to Schema.integer(description = "0-based index of the correct option (0 to 3)"),
                "explanation" to Schema.string(description = "Brief 1-2 sentence explanation of the answer")
            )
        )
        val quizSchema = Schema.obj(
            properties = mapOf(
                "topic" to Schema.string(description = "Quiz topic title"),
                "questions" to Schema.array(
                    items = questionSchema,
                    description = "4 multiple choice questions"
                )
            )
        )
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = quizSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private val primaryQuizModel by lazy { createQuizModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackQuizModel by lazy { createQuizModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private val _summaryState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val summaryState: StateFlow<AiTextUiState> = _summaryState.asStateFlow()

    private val _smartReplyState = MutableStateFlow<SmartReplyUiState>(SmartReplyUiState.Idle)
    val smartReplyState: StateFlow<SmartReplyUiState> = _smartReplyState.asStateFlow()

    private val _polishDraftState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val polishDraftState: StateFlow<AiTextUiState> = _polishDraftState.asStateFlow()

    private val _studyBuddyTurns = MutableStateFlow<List<StudyBuddyTurn>>(emptyList())
    val studyBuddyTurns: StateFlow<List<StudyBuddyTurn>> = _studyBuddyTurns.asStateFlow()

    private val _studyBuddyState = MutableStateFlow<AiTextUiState>(AiTextUiState.Idle)
    val studyBuddyState: StateFlow<AiTextUiState> = _studyBuddyState.asStateFlow()

    private val _studyQuizState = MutableStateFlow<StudyQuizUiState>(StudyQuizUiState.Idle)
    val studyQuizState: StateFlow<StudyQuizUiState> = _studyQuizState.asStateFlow()

    fun clearSmartReplies() {
        _smartReplyState.value = SmartReplyUiState.Idle
    }

    fun clearPolishDraft() {
        _polishDraftState.value = AiTextUiState.Idle
    }

    fun clearStudyBuddyChat() {
        _studyBuddyTurns.value = emptyList()
        _studyBuddyState.value = AiTextUiState.Idle
    }

    private class AppCheckAttestationException(
        message: String,
        cause: Throwable? = null
    ) : Exception(message, cause)

    private fun isTokenAttestationError(e: Throwable): Boolean {
        if (e is AppCheckAttestationException) return true
        val msg = e.message.orEmpty().lowercase()
        return "app check" in msg ||
            "appcheck" in msg ||
            "invalid token" in msg ||
            "attestation" in msg ||
            "recaptcha" in msg ||
            Regex("\\b403\\b").containsMatchIn(msg)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        val msg = e.message.orEmpty().lowercase()
        if (isTokenAttestationError(e) || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
            return false
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in msg }
        }
        return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
            TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in msg }
    }

    private suspend fun ensureFreshAppCheckBeforeInference() {
        val initial = ensureAppCheckTokenReady(forceRefresh = false)
        if (initial.isSuccess) return
        delay(350L)
        val refreshed = ensureAppCheckTokenReady(forceRefresh = true)
        if (refreshed.isFailure) {
            val cause = refreshed.exceptionOrNull()
            val detail = cause?.localizedMessage
                ?: AppCheckDiagnostics.lastTokenError
                ?: "App Check token could not be obtained."
            throw AppCheckAttestationException(detail, cause)
        }
    }

    private suspend fun <T> executeWithFreshTokenRetry(
        model: GenerativeModel,
        timeoutMs: Long,
        block: suspend (GenerativeModel) -> T
    ): T {
        return try {
            withTimeout(timeoutMs) { block(model) }
        } catch (e: TimeoutCancellationException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is AppCheckAttestationException && isTokenAttestationError(e)) {
                Log.w(TAG, "Detected App Check token error; forcing one-time token refresh and retry", e)
                val refreshed = ensureAppCheckTokenReady(forceRefresh = true)
                if (refreshed.isFailure) {
                    val cause = refreshed.exceptionOrNull()
                    throw AppCheckAttestationException(
                        cause?.localizedMessage ?: e.localizedMessage ?: "App Check token refresh failed",
                        cause ?: e
                    )
                }
                delay(300L)
                withTimeout(timeoutMs) { block(model) }
            } else {
                throw e
            }
        }
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        ensureFreshAppCheckBeforeInference()
        try {
            return executeWithFreshTokenRetry(primary, PRIMARY_TIMEOUT_MS, block)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; switching to fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            currentCoroutineContext().ensureActive()
            delay(300L)
            Log.w(TAG, "Primary model hit transient error (${e.message}); switching to fallback", e)
        }
        return executeWithFreshTokenRetry(fallback, FALLBACK_TIMEOUT_MS, block)
    }

    private fun readableAiError(e: Exception, defaultMsg: String): String =
        formatReadableAiError(
            e = e,
            defaultMsg = defaultMsg,
            isDebugBuild = BuildConfig.DEBUG,
            hasInjectedDebugToken = AppCheckDiagnostics.hasInjectedDebugToken,
            providerMode = AppCheckDiagnostics.providerMode,
            lastTokenError = AppCheckDiagnostics.lastTokenError
        )

    fun summarizeChat(
        messages: List<ChatMessage>,
        currentUserId: String,
        chatTitle: String
    ) {
        val transcript = formatTranscript(messages, currentUserId)
        if (transcript.isBlank()) {
            _summaryState.value = AiTextUiState.Error(
                "Send or receive a few text messages first to summarize this chat."
            )
            return
        }

        viewModelScope.launch {
            _summaryState.value = AiTextUiState.Loading
            try {
                val prompt = """
                    Summarize the recent conversation in "$chatTitle".
                    Give 3 to 5 crisp bullet points covering:
                    - Main topics discussed
                    - Key decisions, plans, or times mentioned
                    - Any unanswered questions or pending action items
                    Keep it brief and scannable.
                    
                    Conversation:
                    $transcript
                """.trimIndent()

                val finalText = runWithFallback(primaryGeneralModel, fallbackGeneralModel) { model ->
                    val accumulated = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            _summaryState.value = AiTextUiState.Streaming(accumulated.toString())
                        }
                    }
                    accumulated.toString().trim()
                }
                if (finalText.isNotEmpty()) {
                    _summaryState.value = AiTextUiState.Success(finalText)
                } else {
                    _summaryState.value = AiTextUiState.Error("Gemini returned an empty summary.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat summary timed out", e)
                _summaryState.value = AiTextUiState.Error(
                    "Summary timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat summary failed", e)
                _summaryState.value = AiTextUiState.Error(
                    readableAiError(e, "Could not summarize conversation.")
                )
            }
        }
    }

    fun generateSmartReplies(
        messages: List<ChatMessage>,
        currentUserId: String,
        chatTitle: String
    ) {
        val transcript = formatTranscript(messages.takeLast(14), currentUserId)
        if (transcript.isBlank()) {
            _smartReplyState.value = SmartReplyUiState.Error(
                "No recent messages yet for smart reply suggestions."
            )
            return
        }

        viewModelScope.launch {
            _smartReplyState.value = SmartReplyUiState.Loading
            try {
                val prompt = """
                    Suggest 3 natural, varied quick replies for "Me" in this chat with "$chatTitle".
                    Make each reply under 10 words, polite and casual, matching the conversation language/tone.
                    
                    Recent messages:
                    $transcript
                """.trimIndent()

                val jsonText = runWithFallback(primarySmartReplyModel, fallbackSmartReplyModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
                if (jsonText.isBlank()) {
                    _smartReplyState.value = SmartReplyUiState.Error("Empty smart reply response.")
                    return@launch
                }
                val json = JSONObject(jsonText)
                val arr = json.getJSONArray("replies")
                val replies = (0 until arr.length())
                    .map { arr.optString(it).trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(3)

                if (replies.isEmpty()) {
                    _smartReplyState.value = SmartReplyUiState.Error("No reply suggestions returned.")
                } else {
                    _smartReplyState.value = SmartReplyUiState.Success(replies)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Smart reply timed out", e)
                _smartReplyState.value = SmartReplyUiState.Error(
                    "Smart reply timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Smart reply generation failed", e)
                _smartReplyState.value = SmartReplyUiState.Error(
                    readableAiError(e, "Failed to generate smart replies.")
                )
            }
        }
    }

    fun polishDraft(
        draft: String,
        messages: List<ChatMessage>,
        currentUserId: String,
        onPolished: (String) -> Unit
    ) {
        val clean = draft.trim()
        if (clean.isBlank()) return

        viewModelScope.launch {
            _polishDraftState.value = AiTextUiState.Loading
            try {
                val contextLines = formatTranscript(messages.takeLast(6), currentUserId)
                val prompt = buildString {
                    appendLine("Rewrite the following chat message to fix grammar/typos and make it clear and natural.")
                    appendLine("Keep the same meaning, approximate length, and conversational tone. Return ONLY the rewritten message text.")
                    if (contextLines.isNotBlank()) {
                        appendLine("\nRecent context:\n$contextLines")
                    }
                    appendLine("\nDraft to polish:\n$clean")
                }

                val polished = runWithFallback(fallbackGeneralModel, primaryGeneralModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString().trim()
                }
                if (polished.isNotBlank()) {
                    _polishDraftState.value = AiTextUiState.Success(polished)
                    onPolished(polished)
                } else {
                    _polishDraftState.value = AiTextUiState.Error("Could not polish this draft.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Polish draft timed out", e)
                _polishDraftState.value = AiTextUiState.Error("Draft polish timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Polish draft failed", e)
                _polishDraftState.value = AiTextUiState.Error(
                    readableAiError(e, "Could not polish draft.")
                )
            }
        }
    }

    fun askStudyBuddy(
        question: String,
        subjectName: String,
        category: String,
        noteBitmap: Bitmap? = null
    ) {
        val cleanQuestion = question.trim().ifBlank {
            if (noteBitmap != null) "Explain what is shown in these study notes clearly." else ""
        }
        if (cleanQuestion.isBlank()) return

        val previousTurns = _studyBuddyTurns.value
        val userTurn = StudyBuddyTurn(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            text = cleanQuestion,
            hasImage = noteBitmap != null
        )
        _studyBuddyTurns.value = previousTurns + userTurn

        viewModelScope.launch {
            _studyBuddyState.value = AiTextUiState.Loading
            try {
                val subjectContext = if (subjectName.isNotBlank()) {
                    "Subject/Focus area: $subjectName ($category)."
                } else {
                    "General study session."
                }
                val systemContext = """
                    You are an encouraging AI Study Buddy inside PulseChat Focus Studio.
                    $subjectContext
                    Explain concepts step-by-step using clear formatting, helpful examples, and short sections.
                """.trimIndent()

                val answer = runWithFallback(primaryGeneralModel, fallbackGeneralModel) { model ->
                    val accumulated = StringBuilder()
                    val stream = if (noteBitmap != null) {
                        model.generateContentStream(
                            content {
                                text("$systemContext\n\nStudent question: $cleanQuestion")
                                image(noteBitmap)
                            }
                        )
                    } else {
                        val historyContent = buildList {
                            add(content("user") { text(systemContext) })
                            add(content("model") { text("Got it! Ask me anything about ${subjectName.ifBlank { "your studies" }} and I will break it down clearly.") })
                            previousTurns.takeLast(8).forEach { turn ->
                                add(
                                    content(if (turn.isUser) "user" else "model") {
                                        text(turn.text)
                                    }
                                )
                            }
                        }
                        val chat = model.startChat(history = historyContent)
                        chat.sendMessageStream(cleanQuestion)
                    }

                    stream.collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            _studyBuddyState.value = AiTextUiState.Streaming(accumulated.toString())
                        }
                    }
                    accumulated.toString().trim()
                }

                if (answer.isNotEmpty()) {
                    _studyBuddyTurns.value = _studyBuddyTurns.value + StudyBuddyTurn(
                        id = "ai_${System.currentTimeMillis()}",
                        isUser = false,
                        text = answer
                    )
                    _studyBuddyState.value = AiTextUiState.Success(answer)
                } else {
                    _studyBuddyState.value = AiTextUiState.Error("Model returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Study Buddy timed out", e)
                _studyBuddyState.value = AiTextUiState.Error(
                    "Study Buddy timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study Buddy failed", e)
                _studyBuddyState.value = AiTextUiState.Error(
                    readableAiError(e, "Study Buddy could not answer right now.")
                )
            }
        }
    }

    fun generateStudyQuiz(
        subjectName: String,
        focusTopic: String
    ) {
        val effectiveSubject = subjectName.ifBlank { "General Knowledge" }
        val topicLabel = if (focusTopic.isNotBlank()) "$effectiveSubject - $focusTopic" else effectiveSubject

        viewModelScope.launch {
            _studyQuizState.value = StudyQuizUiState.Loading
            try {
                val prompt = """
                    Create a 4-question multiple-choice practice quiz for "$topicLabel".
                    Each question must have 4 concise answer options, a valid 0-based correctIndex (0..3), and a brief explanation.
                """.trimIndent()

                val jsonText = runWithFallback(primaryQuizModel, fallbackQuizModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
                if (jsonText.isBlank()) {
                    _studyQuizState.value = StudyQuizUiState.Error("Quiz model returned empty response.")
                    return@launch
                }
                val root = JSONObject(jsonText)
                val topic = root.optString("topic", topicLabel).ifBlank { topicLabel }
                val qArr = root.getJSONArray("questions")
                val parsed = mutableListOf<StudyQuizQuestion>()
                for (i in 0 until qArr.length()) {
                    val qObj = qArr.getJSONObject(i)
                    val optArr = qObj.getJSONArray("options")
                    val options = (0 until optArr.length()).map { optArr.getString(it) }
                    if (options.isNotEmpty()) {
                        val correctIdx = qObj.optInt("correctIndex", 0).coerceIn(0, options.lastIndex)
                        parsed.add(
                            StudyQuizQuestion(
                                question = qObj.getString("question"),
                                options = options,
                                correctIndex = correctIdx,
                                explanation = qObj.optString("explanation", "")
                            )
                        )
                    }
                }

                if (parsed.isEmpty()) {
                    _studyQuizState.value = StudyQuizUiState.Error("No quiz questions were generated.")
                } else {
                    _studyQuizState.value = StudyQuizUiState.Success(topic = topic, questions = parsed)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Quiz generation timed out", e)
                _studyQuizState.value = StudyQuizUiState.Error(
                    "Quiz generation timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quiz generation failed", e)
                _studyQuizState.value = StudyQuizUiState.Error(
                    readableAiError(e, "Failed to generate practice quiz.")
                )
            }
        }
    }

    private fun formatTranscript(messages: List<ChatMessage>, currentUserId: String): String {
        return messages
            .filter { !it.isDeletedForEveryone }
            .takeLast(35)
            .mapNotNull { msg ->
                val sender = if (msg.senderId == currentUserId) "Me" else msg.senderName.ifBlank { "Friend" }
                val content = when {
                    msg.text.isNotBlank() -> msg.text.trim()
                    msg.mediaType == "image" -> "[Photo shared]"
                    msg.mediaType == "audio" -> "[Voice note ${msg.mediaName}]"
                    msg.mediaType == "file" -> "[File: ${msg.mediaName}]"
                    else -> ""
                }
                if (content.isBlank()) null else "$sender: $content"
            }
            .joinToString("\n")
    }

    companion object {
        suspend fun loadScaledBitmap(
            context: Context,
            uri: Uri,
            maxDimension: Int = 1024
        ): Result<Bitmap> = withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    return@withContext Result.failure(IllegalArgumentException("Unable to read image."))
                }
                var sampleSize = 1
                var w = bounds.outWidth
                var h = bounds.outHeight
                while (w / 2 >= maxDimension || h / 2 >= maxDimension) {
                    w /= 2
                    h /= 2
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext Result.failure(IllegalArgumentException("Failed to decode image."))

                val maxSide = maxOf(decoded.width, decoded.height)
                val finalBmp = if (maxSide > maxDimension) {
                    val scale = maxDimension.toFloat() / maxSide.toFloat()
                    val tw = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val th = (decoded.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, tw, th, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }
                Result.success(finalBmp)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        internal fun formatReadableAiError(
            e: Exception,
            defaultMsg: String,
            isDebugBuild: Boolean,
            hasInjectedDebugToken: Boolean,
            providerMode: AppCheckProviderMode,
            lastTokenError: String?
        ): String {
            val raw = (e.localizedMessage ?: e.message).orEmpty().trim()
            val low = raw.lowercase()
            val isTokenErr = "app check" in low ||
                "appcheck" in low ||
                "invalid token" in low ||
                "attestation" in low ||
                "recaptcha" in low ||
                Regex("\\b403\\b").containsMatchIn(low)

            if (isTokenErr) {
                val detail = (raw.ifBlank { lastTokenError.orEmpty() }).take(140)
                return when {
                    isDebugBuild && !hasInjectedDebugToken -> {
                        val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                        "Debug APK isn't authorized for App Check on a physical device$suffix. Install the signed Release APK or copy your Debug Token in Settings > About."
                    }
                    providerMode == AppCheckProviderMode.MISSING_SITE_KEY ->
                        "Release App Check key (recaptcha_site_key) is missing from this build."
                    !isDebugBuild -> {
                        val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                        "App Check verification failed$suffix. Check internet & Google Play Services, then tap Retry."
                    }
                    else -> {
                        val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                        "App Check token validation failed$suffix. Check your connection and tap Retry."
                    }
                }
            }

            if (TRANSIENT_SERVER_ERROR_PHRASES.any { it in low } ||
                Regex("\\b(?:429|503|504)\\b").containsMatchIn(low)
            ) {
                val suffix = if (raw.isNotBlank()) " (${raw.take(100)})" else ""
                return "AI servers are temporarily busy$suffix. Tap Retry in a few seconds."
            }

            return raw.ifBlank { defaultMsg }
        }
    }
}
