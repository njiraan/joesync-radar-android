package com.joesync.radar.cv

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Pure transformations for the form-based CV editor. Existing keys and
 * unedited sections are retained so the UI never needs to expose raw JSON.
 */
object CvStructuredContentEditor {
    fun parse(raw: String): JsonObject? = runCatching {
        Json.parseToJsonElement(raw) as? JsonObject
    }.getOrNull()

    fun displayValue(value: JsonElement?): String = when (value) {
        is JsonPrimitive -> value.contentOrNull.orEmpty()
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString("\n")
        else -> ""
    }

    fun updatePersonalField(content: JsonObject, key: String, value: String): JsonObject {
        val personal = (content["personal"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
        personal[key] = JsonPrimitive(value)
        return content.toMutableMap().apply { put("personal", JsonObject(personal)) }.let { JsonObject(it) }
    }

    fun updateScalar(content: JsonObject, key: String, value: String): JsonObject =
        content.toMutableMap().apply { put(key, JsonPrimitive(value)) }.let { JsonObject(it) }

    fun updatePrimitiveArray(content: JsonObject, key: String, value: String): JsonObject {
        val values = value.lines().map(String::trim).filter(String::isNotEmpty).map { JsonPrimitive(it) }
        return content.toMutableMap().apply { put(key, JsonArray(values)) }.let { JsonObject(it) }
    }

    fun updateObjectField(content: JsonObject, section: String, index: Int, key: String, value: String): JsonObject {
        val items = (content[section] as? JsonArray)?.toMutableList() ?: mutableListOf()
        val original = items.getOrNull(index) as? JsonObject ?: return content
        val oldValue = original[key]
        val replacement: JsonElement = if (oldValue is JsonArray) {
            JsonArray(value.lines().map(String::trim).filter(String::isNotEmpty).map { JsonPrimitive(it) })
        } else {
            JsonPrimitive(value)
        }
        items[index] = JsonObject(original.toMutableMap().apply { put(key, replacement) })
        return content.toMutableMap().apply { put(section, JsonArray(items)) }.let { JsonObject(it) }
    }

    fun addObject(content: JsonObject, section: String): JsonObject {
        val items = (content[section] as? JsonArray)?.toMutableList() ?: mutableListOf()
        val fields: Map<String, JsonElement> = when (section) {
            "experience" -> linkedMapOf(
                "role" to JsonPrimitive(""),
                "employer" to JsonPrimitive(""),
                "start_date" to JsonPrimitive(""),
                "end_date" to JsonPrimitive(""),
                "location" to JsonPrimitive(""),
                "description" to JsonPrimitive("")
            )
            "education" -> linkedMapOf(
                "qualification" to JsonPrimitive(""),
                "institution" to JsonPrimitive(""),
                "start_date" to JsonPrimitive(""),
                "end_date" to JsonPrimitive(""),
                "details" to JsonPrimitive("")
            )
            "projects" -> linkedMapOf(
                "name" to JsonPrimitive(""),
                "description" to JsonPrimitive(""),
                "technologies" to JsonArray(emptyList())
            )
            "certifications" -> linkedMapOf(
                "name" to JsonPrimitive(""),
                "issuer" to JsonPrimitive(""),
                "date" to JsonPrimitive("")
            )
            "skills" -> linkedMapOf(
                "name" to JsonPrimitive(""),
                "details" to JsonPrimitive("")
            )
            "languages" -> linkedMapOf(
                "language" to JsonPrimitive(""),
                "proficiency" to JsonPrimitive("")
            )
            "achievements" -> linkedMapOf(
                "title" to JsonPrimitive(""),
                "details" to JsonPrimitive("")
            )
            else -> return content
        }
        items.add(JsonObject(fields))
        return content.toMutableMap().apply { put(section, JsonArray(items)) }.let { JsonObject(it) }
    }

    fun removeObject(content: JsonObject, section: String, index: Int): JsonObject {
        val items = (content[section] as? JsonArray)?.toMutableList() ?: return content
        if (index !in items.indices) return content
        items.removeAt(index)
        return content.toMutableMap().apply { put(section, JsonArray(items)) }.let { JsonObject(it) }
    }
}
