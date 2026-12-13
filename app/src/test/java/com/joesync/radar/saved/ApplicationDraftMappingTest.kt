package com.joesync.radar.saved

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApplicationDraftMappingTest {
    @Test
    fun mapsSupportedDraftAndDefaultsOptionalFields() {
        val row = Json.parseToJsonElement(
            """{"id":"draft-1","draft_type":"cover_letter","body":"Dear hiring team","version":3}"""
        ).jsonObject

        val draft = row.toApplicationDraftOrNull()

        assertEquals("draft-1", draft?.id)
        assertEquals("cover_letter", draft?.draftType)
        assertEquals("Dear hiring team", draft?.body)
        assertEquals("", draft?.subject)
        assertEquals(3, draft?.version)
        assertEquals("draft", draft?.status)
    }

    @Test
    fun rejectsUnsupportedTypeOrMissingRequiredFields() {
        val unsupported = Json.parseToJsonElement(
            """{"id":"draft-2","draft_type":"linkedin_message","body":"Hello"}"""
        ).jsonObject
        val missingId = Json.parseToJsonElement(
            """{"draft_type":"follow_up","body":"Checking in"}"""
        ).jsonObject
        val missingBody = Json.parseToJsonElement(
            """{"id":"draft-3","draft_type":"follow_up"}"""
        ).jsonObject

        assertNull(unsupported.toApplicationDraftOrNull())
        assertNull(missingId.toApplicationDraftOrNull())
        assertNull(missingBody.toApplicationDraftOrNull())
    }
}
