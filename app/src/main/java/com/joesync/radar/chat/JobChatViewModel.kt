package com.joesync.radar.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.ktor.client.call.body
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String
)

data class DiscoverySourcePreview(
    val name: String,
    val platform: String,
    val readiness: String,
    val blockers: List<String>,
    val maxRunCostUsd: String
)

data class JobChatUiState(
    val messages: List<ChatMessage> = listOf(
        ChatMessage(
            id = "welcome",
            role = "assistant",
            content = "Hi! I'm your JoeSync job-search assistant. Tell me what kind of work you're looking for, where you can work from, and anything important about your experience. I'll help turn that into a focused search."
        )
    ),
    val draft: String = "",
    val isSending: Boolean = false,
    val isPreparing: Boolean = false,
    val conversationId: String? = null,
    val searchSessionId: String? = null,
    val sources: List<DiscoverySourcePreview> = emptyList(),
    val assistantIntent: String? = null,
    val error: String? = null,
    val status: String? = null
)

class JobChatViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(JobChatUiState())
    val uiState = _uiState.asStateFlow()

    fun updateDraft(value: String) {
        _uiState.value = _uiState.value.copy(draft = value, error = null)
    }

    fun sendMessage(suggestedMessage: String? = null) {
        val current = _uiState.value
        val message = (suggestedMessage ?: current.draft).trim()
        if (message.isBlank() || current.isSending || current.isPreparing) return

        val userMessage = ChatMessage(
            id = "local-${System.nanoTime()}",
            role = "user",
            content = message
        )
        _uiState.value = current.copy(
            messages = current.messages + userMessage,
            draft = "",
            isSending = true,
            error = null,
            status = null,
            sources = emptyList()
        )

        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val response = SupabaseClientProvider.client.functions.invoke(
                        function = "job-assistant",
                        body = buildJsonObject {
                            put("message", message)
                            current.conversationId?.let { put("conversation_id", it) }
                        }
                    )
                    response.body<JsonObject>()
                }

                val conversationId = result.string("conversation_id") ?: current.conversationId
                val assistantText = result.string("assistant_message")
                    ?: "I couldn't read the assistant response. Please try again."
                val intent = result.string("intent")
                val searchReady = result.boolean("search_ready")
                val sessionId = result.string("search_session_id")

                _uiState.value = _uiState.value.copy(
                    messages = _uiState.value.messages + ChatMessage(
                        id = result.string("message_id") ?: "assistant-${System.nanoTime()}",
                        role = "assistant",
                        content = assistantText
                    ),
                    conversationId = conversationId,
                    searchSessionId = sessionId,
                    assistantIntent = intent,
                    isSending = false,
                    status = if (searchReady) "Your search brief is ready. Checking which sources are available…" else null
                )

                if (searchReady && !sessionId.isNullOrBlank()) {
                    prepareSources(sessionId)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSending = false,
                    error = "I couldn't reach the job assistant. Check your connection and try again."
                )
            }
        }
    }

    private suspend fun prepareSources(sessionId: String) {
        _uiState.value = _uiState.value.copy(isPreparing = true, error = null)
        try {
            val response = withContext(Dispatchers.IO) {
                SupabaseClientProvider.client.functions.invoke(
                    function = "job-discovery",
                    body = buildJsonObject {
                        put("mode", "prepare")
                        put("search_session_id", sessionId)
                    }
                ).body<JsonObject>()
            }

            val sources = response.array("sources").mapNotNull { item ->
                val row = item as? JsonObject ?: return@mapNotNull null
                DiscoverySourcePreview(
                    name = row.string("actor_name") ?: row.string("actor_id") ?: "Discovery source",
                    platform = row.string("platform") ?: "Other",
                    readiness = row.string("readiness") ?: "blocked",
                    blockers = row.array("blockers").mapNotNull { it.jsonPrimitive.contentOrNull },
                    maxRunCostUsd = row.numberString("max_run_cost_usd") ?: "Not available"
                )
            }

            val ready = response.int("sources_ready_for_approval") ?: 0
            val blocked = response.int("sources_blocked") ?: 0
            _uiState.value = _uiState.value.copy(
                isPreparing = false,
                sources = sources,
                status = "Source check complete: $ready ready for review, $blocked blocked. No paid searches have started."
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _uiState.value = _uiState.value.copy(
                isPreparing = false,
                error = "Your search brief was saved, but source preparation failed. You can retry by sending a follow-up message."
            )
        }
    }
}

private fun JsonObject.string(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.boolean(key: String): Boolean =
    this[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false

private fun JsonObject.int(key: String): Int? =
    this[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull()

private fun JsonObject.numberString(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.array(key: String): List<kotlinx.serialization.json.JsonElement> =
    (this[key] as? JsonArray)?.toList().orEmpty()
