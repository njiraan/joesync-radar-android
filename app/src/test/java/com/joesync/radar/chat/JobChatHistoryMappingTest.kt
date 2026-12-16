package com.joesync.radar.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JobChatHistoryMappingTest {
    @Test
    fun mapsPersistedUserAndAssistantMessages() {
        val user = Json.parseToJsonElement(
            """{"id":"message-user","role":"user","content":"I need remote admin work"}"""
        ).jsonObject
        val assistant = Json.parseToJsonElement(
            """{"id":"message-assistant","role":"assistant","content":"What countries can you work from?"}"""
        ).jsonObject

        assertEquals(
            ChatMessage("message-user", "user", "I need remote admin work"),
            user.toChatMessageOrNull()
        )
        assertEquals(
            ChatMessage("message-assistant", "assistant", "What countries can you work from?"),
            assistant.toChatMessageOrNull()
        )
    }

    @Test
    fun ignoresUnsupportedRolesAndEmptyMessages() {
        val system = Json.parseToJsonElement(
            """{"id":"system-message","role":"system","content":"internal"}"""
        ).jsonObject
        val empty = Json.parseToJsonElement(
            """{"id":"empty-message","role":"assistant","content":"  "}"""
        ).jsonObject

        assertNull(system.toChatMessageOrNull())
        assertNull(empty.toChatMessageOrNull())
    }
}
