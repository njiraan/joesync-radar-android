package com.joesync.radar.cv

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CvStructuredContentEditorTest {
    @Test
    fun updatesPersonalFieldWithoutDroppingOtherSections() {
        val original = buildJsonObject {
            put("personal", buildJsonObject { put("name", "Ada"); put("email", "ada@example.com") })
            put("summary", "Engineer")
            put("custom_source", "preserve me")
        }
        val updated = CvStructuredContentEditor.updatePersonalField(original, "name", "Ada Lovelace")
        assertEquals("Ada Lovelace", updated["personal"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("ada@example.com", updated["personal"]!!.jsonObject["email"]!!.jsonPrimitive.content)
        assertEquals("Engineer", updated["summary"]!!.jsonPrimitive.content)
        assertEquals("preserve me", updated["custom_source"]!!.jsonPrimitive.content)
    }

    @Test
    fun updatesPrimitiveArrayFromOneItemPerLine() {
        val original = buildJsonObject { put("skills", kotlinx.serialization.json.JsonArray(emptyList())) }
        val updated = CvStructuredContentEditor.updatePrimitiveArray(original, "skills", "Kotlin\nAutomation\n\n")
        assertEquals(listOf("Kotlin", "Automation"), updated["skills"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun editsAnExperienceFieldAndPreservesOtherFields() {
        val original = buildJsonObject {
            put("experience", kotlinx.serialization.json.buildJsonArray {
                add(buildJsonObject {
                    put("role", "Technician")
                    put("employer", "Example Ltd")
                    put("start_date", "2022")
                })
            })
        }
        val updated = CvStructuredContentEditor.updateObjectField(original, "experience", 0, "role", "Automation Engineer")
        val entry = updated["experience"]!!.jsonArray.first().jsonObject
        assertEquals("Automation Engineer", entry["role"]!!.jsonPrimitive.content)
        assertEquals("Example Ltd", entry["employer"]!!.jsonPrimitive.content)
        assertEquals("2022", entry["start_date"]!!.jsonPrimitive.content)
    }

    @Test
    fun addsAndRemovesExperienceEntryWithoutChangingOtherSections() {
        val original = buildJsonObject { put("summary", "Original") }
        val added = CvStructuredContentEditor.addObject(original, "experience")
        assertEquals(1, added["experience"]!!.jsonArray.size)
        assertNotNull(added["experience"]!!.jsonArray.first().jsonObject["employer"])
        val removed = CvStructuredContentEditor.removeObject(added, "experience", 0)
        assertTrue(removed["experience"]!!.jsonArray.isEmpty())
        assertEquals("Original", removed["summary"]!!.jsonPrimitive.content)
    }
}
