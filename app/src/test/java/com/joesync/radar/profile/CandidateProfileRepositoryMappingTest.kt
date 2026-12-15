package com.joesync.radar.profile

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateProfileRepositoryMappingTest {
    @Test
    fun learnedPreferencesOnlyExposePrimitiveSignals() {
        val row = Json.parseToJsonElement(
            """
            {
              "learned_preferences": {
                "preferred_role": "Virtual Assistant",
                "confidence": 0.82,
                "remote_only": true,
                "unsafe_nested": { "secret": "must not be flattened" },
                "unsafe_array": ["one", "two"],
                "empty": null
              }
            }
            """.trimIndent()
        ).jsonObject

        assertEquals(
            mapOf(
                "preferred_role" to "Virtual Assistant",
                "confidence" to "0.82",
                "remote_only" to "true"
            ),
            row.toSafeLearnedPreferences()
        )
    }

    @Test
    fun missingOrNonObjectLearnedPreferencesReturnEmptyMap() {
        val missing = Json.parseToJsonElement("""{"other":"value"}""").jsonObject
        val malformed = Json.parseToJsonElement("""{"learned_preferences":["not","an","object"]}""").jsonObject

        assertEquals(emptyMap<String, String>(), missing.toSafeLearnedPreferences())
        assertEquals(emptyMap<String, String>(), malformed.toSafeLearnedPreferences())
    }
}
