package com.joesync.radar.cv

import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.ktor.client.call.body
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID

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

    suspend fun createCvFromSource(sourceCvText: String): CvAssistantResult {
        val source = sourceCvText.trim()
        require(source.isNotBlank()) { "The source CV contains no readable text." }
        require(source.length <= 18000) { "The extracted CV is too long to import. Shorten the document and try again." }
        return invoke(buildJsonObject {
            put("action", "create_cv")
            put("source_cv_text", source)
        })
    }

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

    /**
     * Persists a reviewed cover-letter draft only when the user explicitly asks
     * to save it. Generation itself never writes or sends application content.
     */
    suspend fun saveCoverLetterDraft(
        coverLetter: CvAssistantCoverLetter,
        savedJobId: String? = null,
        cvVersionId: String? = null
    ): String {
        require(coverLetter.body.isNotBlank()) { "Cover-letter content cannot be empty." }
        require(coverLetter.body.length <= 30000) { "Cover-letter content is too long." }
        require(coverLetter.subject.length <= 300) { "Cover-letter subject is too long." }
        require(savedJobId?.isNotBlank() == true || cvVersionId?.isNotBlank() == true) {
            "Link the cover letter to a saved job or a CV version."
        }

        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client

        savedJobId?.takeIf(String::isNotBlank)?.let { jobId ->
            val ownedJob = client.from("saved_jobs").select {
                filter {
                    eq("id", jobId)
                    eq("workspace_id", workspaceId)
                    eq("user_id", userId)
                }
                limit(1)
            }.decodeList<JsonObject>().firstOrNull()
            requireNotNull(ownedJob) { "That saved job is not available in your account." }
        }
        cvVersionId?.takeIf(String::isNotBlank)?.let { versionId ->
            val ownedVersion = client.from("job_cv_versions").select {
                filter {
                    eq("id", versionId)
                    eq("workspace_id", workspaceId)
                    eq("user_id", userId)
                }
                limit(1)
            }.decodeList<JsonObject>().firstOrNull()
            requireNotNull(ownedVersion) { "That CV version is not available in your account." }
        }

        val draftId = UUID.randomUUID().toString()
        val now = Instant.now().toString()
        client.from("job_application_drafts").insert(buildJsonObject {
            put("id", draftId)
            put("workspace_id", workspaceId)
            put("user_id", userId)
            savedJobId?.takeIf(String::isNotBlank)?.let { put("saved_job_id", it) }
            cvVersionId?.takeIf(String::isNotBlank)?.let { put("cv_version_id", it) }
            put("draft_type", "cover_letter")
            put("subject", coverLetter.subject.trim())
            put("body", coverLetter.body.trim())
            put("version", 1)
            put("status", "draft")
            put("generated_by", "ai")
            put("created_at", now)
            put("updated_at", now)
        })
        return draftId
    }

    private suspend fun currentMembership(): Pair<String, String> {
        val rows = SupabaseClientProvider.client.from("workspace_members")
            .select()
            .decodeList<JsonObject>()
        val row = rows.firstOrNull()
            ?: throw IllegalStateException("No workspace membership is available for this account.")
        val workspaceId = row.stringValue("workspace_id")
        val userId = row.stringValue("user_id")
        require(workspaceId.isNotBlank() && userId.isNotBlank()) {
            "Your workspace membership could not be verified."
        }
        return workspaceId to userId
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
