package com.joesync.radar.chat

import com.joesync.radar.data.remote.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

data class PersistedConversation(
    val id: String,
    val messages: List<ChatMessage>,
    val searchSessionId: String? = null,
    val searchStatus: String? = null,
    val resultsFound: Int? = null
)

/**
 * Reads only rows visible to the active Clerk-authenticated user.
 * Supabase RLS remains the authority for workspace and user isolation.
 */
class JobConversationRepository {
    suspend fun loadLatestConversation(): PersistedConversation? {
        val client = SupabaseClientProvider.client
        val conversation = client.from("job_conversations")
            .select {
                order("last_message_at", Order.DESCENDING)
                limit(1)
            }
            .decodeList<JsonObject>()
            .firstOrNull() ?: return null

        val conversationId = conversation.stringValue("id")
            ?: throw IllegalStateException("Conversation ID was not returned.")

        val messages = client.from("job_messages")
            .select {
                filter { eq("conversation_id", conversationId) }
                order("created_at", Order.ASCENDING)
                limit(200)
            }
            .decodeList<JsonObject>()
            .mapNotNull { it.toChatMessageOrNull() }

        val latestSearch = client.from("job_search_sessions")
            .select {
                filter { eq("conversation_id", conversationId) }
                order("created_at", Order.DESCENDING)
                limit(1)
            }
            .decodeList<JsonObject>()
            .firstOrNull()

        return PersistedConversation(
            id = conversationId,
            messages = messages,
            searchSessionId = latestSearch?.stringValue("id"),
            searchStatus = latestSearch?.stringValue("status"),
            resultsFound = latestSearch?.stringValue("results_found")?.toIntOrNull()
        )
    }
}

internal fun JsonObject.toChatMessageOrNull(): ChatMessage? {
    val role = stringValue("role") ?: return null
    if (role != "user" && role != "assistant") return null
    val content = stringValue("content")?.takeIf { it.isNotBlank() } ?: return null
    val id = stringValue("id") ?: return null
    return ChatMessage(id = id, role = role, content = content)
}

private fun JsonObject.stringValue(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull
