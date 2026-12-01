package com.example.ui.chat

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.DiagnosticError
import com.example.core.DiagnosticErrorMapper
import com.example.data.ai.AiChatRepository
import com.example.data.ai.SandboxAiModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "AiChatViewModel"

enum class ChatRole {
    USER,
    MODEL,
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val text: String,
    val modelId: String? = null,
    val latencyMs: Long? = null,
    val isStreaming: Boolean = false,
)

data class AiChatUiState(
    val selectedModel: SandboxAiModel = SandboxAiModel.GEMINI_35_FLASH_LITE,
    val messages: List<ChatMessage> = emptyList(),
    val isGenerating: Boolean = false,
    val lastLatencyMs: Long? = null,
    val error: DiagnosticError? = null,
)

class AiChatViewModel(
    private val repository: AiChatRepository = AiChatRepository(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiChatUiState())
    val uiState: StateFlow<AiChatUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    fun selectModel(model: SandboxAiModel) {
        if (_uiState.value.isGenerating) return
        _uiState.update { it.copy(selectedModel = model, error = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun resetConversation() {
        activeJob?.cancel()
        repository.resetSession(_uiState.value.selectedModel)
        _uiState.update {
            it.copy(
                messages = emptyList(),
                isGenerating = false,
                lastLatencyMs = null,
                error = null,
            )
        }
    }

    fun sendPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _uiState.value.isGenerating) return

        val model = _uiState.value.selectedModel
        val userMessage = ChatMessage(
            role = ChatRole.USER,
            text = prompt,
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val placeholderAssistant = ChatMessage(
            id = assistantMsgId,
            role = ChatRole.MODEL,
            text = "",
            modelId = model.modelId,
            isStreaming = true,
        )

        _uiState.update {
            it.copy(
                messages = it.messages + userMessage + placeholderAssistant,
                isGenerating = true,
                error = null,
            )
        }

        val startMs = SystemClock.elapsedRealtime()
        activeJob = viewModelScope.launch {
            try {
                var latestText = ""
                repository.sendMessageStream(model, prompt).collect { partialText ->
                    latestText = partialText
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMsgId) {
                                    msg.copy(text = partialText, isStreaming = true)
                                } else {
                                    msg
                                }
                            },
                        )
                    }
                }
                val elapsedMs = SystemClock.elapsedRealtime() - startMs
                _uiState.update { state ->
                    state.copy(
                        isGenerating = false,
                        lastLatencyMs = elapsedMs,
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantMsgId) {
                                msg.copy(
                                    text = latestText,
                                    latencyMs = elapsedMs,
                                    isStreaming = false,
                                )
                            } else {
                                msg
                            }
                        },
                    )
                }
            } catch (e: CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) {
                    Log.e(TAG, "AI streaming timed out", e)
                    handleFailure(assistantMsgId, e)
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI Logic generation failed", e)
                handleFailure(assistantMsgId, e)
            }
        }
    }

    private fun handleFailure(assistantMsgId: String, throwable: Throwable) {
        val mapped = DiagnosticErrorMapper.fromAiError(throwable)
        _uiState.update { state ->
            // Remove empty streaming placeholder if nothing was streamed before error
            val cleaned = state.messages.mapNotNull { msg ->
                if (msg.id == assistantMsgId) {
                    if (msg.text.isBlank()) null else msg.copy(isStreaming = false)
                } else {
                    msg
                }
            }
            state.copy(
                messages = cleaned,
                isGenerating = false,
                error = mapped,
            )
        }
    }
}
