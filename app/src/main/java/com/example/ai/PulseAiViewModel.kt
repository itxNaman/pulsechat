package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ChatMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "PulseAiViewModel"
private const val AI_MODEL_NAME = "gemini-3.8-flash"
private const val AI_TIMEOUT_MS = 60_000L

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

    private val generalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = AI_MODEL_NAME,
            systemInstruction = content {
                text(
                    "You are PulseChat's helpful built-in AI assistant. " +
                        "Be accurate, concise, friendly, and clear."
                )
            }
        )
    }

    private val smartReplyModel by lazy {
        val schema = Schema.obj(
            properties = mapOf(
                "replies" to Schema.array(
                    items = Schema.string(description = "A concise natural reply option under 12 words"),
                    description = "Exactly 3 distinct natural reply options"
                )
            )
        )
        Firebase.ai.generativeModel(
            modelName = AI_MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
            }
        )
    }

    private val studyQuizModel by lazy {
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
        Firebase.ai.generativeModel(
            modelName = AI_MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = quizSchema
            }
        )
    }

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
            val accumulated = StringBuilder()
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

                withTimeout(AI_TIMEOUT_MS) {
                    generalModel.generateContentStream(prompt).collect { chunk ->
                        accumulated.append(chunk.text.orEmpty())
                        if (accumulated.isNotBlank()) {
                            _summaryState.value = AiTextUiState.Streaming(accumulated.toString())
                        }
                    }
                }
                val finalText = accumulated.toString().trim()
                if (finalText.isNotEmpty()) {
                    _summaryState.value = AiTextUiState.Success(finalText)
                } else {
                    _summaryState.value = AiTextUiState.Error("Gemini returned an empty summary.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat summary timed out", e)
                _summaryState.value = AiTextUiState.Error(
                    "Summary timed out after 60 seconds. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat summary failed", e)
                _summaryState.value = AiTextUiState.Error(
                    e.localizedMessage ?: "Could not summarize conversation."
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

                val response = withTimeout(AI_TIMEOUT_MS) {
                    smartReplyModel.generateContent(prompt)
                }
                val jsonText = response.text
                    ?: throw IllegalStateException("Empty smart reply response.")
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
                    e.localizedMessage ?: "Failed to generate smart replies."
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

                val response = withTimeout(AI_TIMEOUT_MS) {
                    generalModel.generateContent(prompt)
                }
                val polished = response.text?.trim()
                if (!polished.isNullOrBlank()) {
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
                    e.localizedMessage ?: "Could not polish draft."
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
            val accumulated = StringBuilder()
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

                withTimeout(AI_TIMEOUT_MS) {
                    val stream = if (noteBitmap != null) {
                        generalModel.generateContentStream(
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
                        val chat = generalModel.startChat(history = historyContent)
                        chat.sendMessageStream(cleanQuestion)
                    }

                    stream.collect { chunk ->
                        accumulated.append(chunk.text.orEmpty())
                        if (accumulated.isNotBlank()) {
                            _studyBuddyState.value = AiTextUiState.Streaming(accumulated.toString())
                        }
                    }
                }

                val answer = accumulated.toString().trim()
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
                    "Study Buddy timed out after 60 seconds. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study Buddy failed", e)
                _studyBuddyState.value = AiTextUiState.Error(
                    e.localizedMessage ?: "Study Buddy could not answer right now."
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

                val response = withTimeout(AI_TIMEOUT_MS) {
                    studyQuizModel.generateContent(prompt)
                }
                val jsonText = response.text
                    ?: throw IllegalStateException("Quiz model returned empty response.")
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
                    "Quiz generation timed out after 60 seconds. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quiz generation failed", e)
                _studyQuizState.value = StudyQuizUiState.Error(
                    e.localizedMessage ?: "Failed to generate practice quiz."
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
    }
}
