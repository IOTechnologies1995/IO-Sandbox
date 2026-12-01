package com.example.data.ai

import android.os.SystemClock
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "AiChatRepository"
private const val CHAT_TIMEOUT_MS = 60_000L
private const val PROBE_TIMEOUT_MS = 30_000L

enum class SandboxAiModel(
    val modelId: String,
    val displayName: String,
    val badge: String,
) {
    GEMINI_35_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash Lite",
        badge = "PREFERRED",
    ),
    GEMINI_38_FLASH(
        modelId = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        badge = "BALANCED",
    ),
}

data class AiPingResult(
    val modelId: String,
    val latencyMs: Long,
    val responsePreview: String,
)

class AiChatRepository {

    private val systemPrompt = content {
        text(
            "You are the AI inference endpoint inside IO Sandbox, an internal software " +
                "development and infrastructure testing utility built by IO TechTronix. " +
                "Provide concise, accurate, engineering-grade responses.",
        )
    }

    // Lazily initialized so Firebase.ai is only evaluated upon first inference.
    private val flashLiteModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = SandboxAiModel.GEMINI_35_FLASH_LITE.modelId,
            systemInstruction = systemPrompt,
        )
    }

    private val flash38Model: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = SandboxAiModel.GEMINI_38_FLASH.modelId,
            systemInstruction = systemPrompt,
        )
    }

    private val chatSessions = mutableMapOf<SandboxAiModel, Chat>()

    private fun modelFor(selection: SandboxAiModel): GenerativeModel = when (selection) {
        SandboxAiModel.GEMINI_35_FLASH_LITE -> flashLiteModel
        SandboxAiModel.GEMINI_38_FLASH -> flash38Model
    }

    private fun getOrCreateChat(selection: SandboxAiModel): Chat {
        return chatSessions.getOrPut(selection) {
            modelFor(selection).startChat()
        }
    }

    fun resetSession(selection: SandboxAiModel) {
        chatSessions.remove(selection)
    }

    fun sendMessageStream(
        selection: SandboxAiModel,
        prompt: String,
    ): Flow<String> = flow {
        val chat = getOrCreateChat(selection)
        val accumulated = StringBuilder()
        withTimeout(CHAT_TIMEOUT_MS) {
            chat.sendMessageStream(prompt).collect { chunk ->
                val text = chunk.text.orEmpty()
                if (text.isNotEmpty()) {
                    accumulated.append(text)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("Model ${selection.modelId} returned an empty response.")
        }
    }

    suspend fun pingModel(
        selection: SandboxAiModel = SandboxAiModel.GEMINI_35_FLASH_LITE,
    ): Result<AiPingResult> {
        return try {
            val startMs = SystemClock.elapsedRealtime()
            val response = withTimeout(PROBE_TIMEOUT_MS) {
                modelFor(selection).generateContent("Reply with 'OK' and nothing else.")
            }
            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            val preview = response.text?.trim().orEmpty().ifBlank { "Empty response" }
            Result.success(
                AiPingResult(
                    modelId = selection.modelId,
                    latencyMs = elapsedMs,
                    responsePreview = preview.take(48),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Logic handshake probe failed for ${selection.modelId}", e)
            Result.failure(e)
        }
    }
}
