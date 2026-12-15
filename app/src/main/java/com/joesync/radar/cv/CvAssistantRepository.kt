package com.joesync.radar.cv

import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.ktor.client.call.body
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class CvAssistantChange(
    val section: String,
    val before: String,
    val after: String,
    val reason: String
)

data class CvAssistantCoverLetter(
    val subject: String,
    val body: String
)

data class CvAssistantResult(
    val action: String,
    val cvContent: JsonObject?,
    val changes: List<CvAssistantChange>,
    val matchedKeywords: List<String>,
    val missingRequirements: List<String>,
    val questions: List<String>,
    val summary: String,
    val coverLetter: CvAssistantCoverLetter?,
    val provider: String,
    val model: String
)

class CvAssistantRepository {
    suspend fun createCv(userNotes: String = ""): CvAssistantResult =
        invoke(buildJsonObject {
            put("action", "create_cv")
            if (userNotes.isNotBlank()) put("user_notes", userNotes.trim().take(6000))
        })

    suspend fun tailorCv(
        cvVersionId: String,
        savedJobId: String? = null,
        jobTitle: String = "",
        companyName: String = "",
        jobDescription: String = "",
        userNotes: String = ""
    ): CvAssistantResult {
        require(cvVersionId.isNotBlank()) { "Choose a saved CV version first." }
        require(savedJobId?.isNotBlank() == true || jobDescription.isNotBlank()) {
            "Choose a saved job or provide its full description."
        }
        return invoke(buildJsonObject {
            put("action", "tailor_cv")
            put("cv_version_id", cvVersionId)
            savedJobId?.takeIf(String::isNotBlank)?.let { put("saved_job_id", it) }
            if (jobTitle.isNotBlank()) put("job_title", jobTitle.trim().take(180))
            if (companyName.isNotBlank()) put("company_name", companyName.trim().take(180))
            if (jobDescription.isNotBlank()) put("job_description", jobDescription.trim().take(12000))
            if (userNotes.isNotBlank()) put("user_notes", userNotes.trim().take(6000))
        })
    }

    suspend fun createCoverLetter(
        savedJobId: String? = null,
        cvVersionId: String? = null,
        jobTitle: String = "",
        companyName: String = "",
        jobDescription: String = "",
        userNotes: String = ""
    ): CvAssistantResult {
        require(savedJobId?.isNotBlank() == true || jobDescription.isNotBlank()) {
            "Choose a saved job or provide its full description."
        }
        return invoke(buildJsonObject {
            put("action", "create_cover_letter")
            savedJobId?.takeIf(String::isNotBlank)?.let { put("saved_job_id", it) }
            cvVersionId?.takeIf(String::isNotBlank)?.let { put("cv_version_id", it) }
            if (jobTitle.isNotBlank()) put("job_title", jobTitle.trim().take(180))
            if (companyName.isNotBlank()) put("company_name", companyName.trim().take(180))
            if (jobDescription.isNotBlank()) put("job_description", jobDescription.trim().take(12000))
            if (userNotes.isNotBlank()) put("user_notes", userNotes.trim().take(6000))
        })
    }

    private suspend fun invoke(request: JsonObject): CvAssistantResult {
        val response = SupabaseClientProvider.client.functions.invoke(
            function = "cv-assistant",
            body = request
        ).body<JsonObject>()
        val result = response["result"] as? JsonObject
            ?: throw IllegalStateException("The CV assistant returned an invalid response.")
        val action = response.stringValue("action")
        val changes = result.arrayValue("change_summary").mapNotNull { item ->
            val row = item as? JsonObject ?: return@mapNotNull null
            CvAssistantChange(
                section = row.stringValue("section"),
                before = row.stringValue("before"),
                after = row.stringValue("after"),
                reason = row.stringValue("reason")
            )
        }
        val cover = result.objectValue("cover_letter")?.let { letter ->
            CvAssistantCoverLetter(
                subject = letter.stringValue("subject"),
                body = letter.stringValue("body")
            )
        }
        return CvAssistantResult(
            action = action,
            cvContent = result.objectValue("cv_content"),
            changes = changes,
            matchedKeywords = result.stringArray("matched_keywords"),
            missingRequirements = result.stringArray("missing_requirements"),
            questions = result.stringArray("questions"),
            summary = result.stringValue("summary"),
            coverLetter = cover,
            provider = response.stringValue("provider"),
            model = response.stringValue("model")
        )
    }
}

private fun JsonObject.stringValue(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

private fun JsonObject.objectValue(key: String): JsonObject? =
    this[key] as? JsonObject

private fun JsonObject.arrayValue(key: String): JsonArray =
    this[key] as? JsonArray ?: JsonArray(emptyList())

private fun JsonObject.stringArray(key: String): List<String> =
    arrayValue(key).mapNotNull { item ->
        (item as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
    }
