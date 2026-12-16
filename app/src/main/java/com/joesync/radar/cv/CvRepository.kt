package com.joesync.radar.cv

import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID

data class CvDocument(
    val id: String,
    val title: String,
    val isMaster: Boolean,
    val status: String,
    val sourceFileName: String?,
    val sourceFileMimeType: String?,
    val sourceStoragePath: String?,
    val updatedAt: String?
)

data class CvSavedDraft(
    val id: String,
    val draftType: String,
    val subject: String,
    val body: String,
    val status: String,
    val updatedAt: String?
)

data class CvVersion(
    val id: String,
    val documentId: String,
    val versionNumber: Int,
    val label: String,
    val isTailored: Boolean,
    val content: JsonObject,
    val tailoringSummary: JsonObject,
    val savedJobId: String?,
    val includesCvPhoto: Boolean,
    val pdfStoragePath: String?,
    val docxStoragePath: String?,
    val createdAt: String?
)

/**
 * User-scoped persistence for master CVs and immutable CV versions.
 * RLS is the authority for ownership; workspace/user IDs are resolved from the
 * authenticated membership and never accepted from UI input.
 */
class CvRepository {
    suspend fun loadDocuments(): List<CvDocument> {
        val (workspaceId, userId) = currentMembership()
        return SupabaseClientProvider.client.from("job_cv_documents").select {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
                eq("status", "active")
            }
            order("updated_at", Order.DESCENDING)
            limit(50)
        }.decodeList<JsonObject>().mapNotNull(JsonObject::toCvDocumentOrNull)
    }

    suspend fun loadSavedDrafts(): List<CvSavedDraft> {
        val (workspaceId, userId) = currentMembership()
        return SupabaseClientProvider.client.from("job_application_drafts").select {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
            order("updated_at", Order.DESCENDING)
            limit(100)
        }.decodeList<JsonObject>().mapNotNull { row ->
            val id = row.stringValue("id")
            val body = row.stringValue("body")
            if (id.isBlank() || body.isBlank()) null else CvSavedDraft(
                id = id,
                draftType = row.stringValue("draft_type"),
                subject = row.stringValue("subject"),
                body = body,
                status = row.stringValue("status"),
                updatedAt = row.stringValue("updated_at").ifBlank { null }
            )
        }
    }

    suspend fun loadVersions(documentId: String): List<CvVersion> {
        require(documentId.isNotBlank()) { "Choose a CV first." }
        val (workspaceId, userId) = currentMembership()
        return SupabaseClientProvider.client.from("job_cv_versions").select {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
                eq("cv_document_id", documentId)
            }
            order("version_number", Order.DESCENDING)
            limit(100)
        }.decodeList<JsonObject>().mapNotNull(JsonObject::toCvVersionOrNull)
    }

    suspend fun createDocument(
        title: String,
        sourceFileName: String? = null,
        sourceFileMimeType: String? = null,
        sourceStoragePath: String? = null
    ): String {
        val cleanTitle = title.trim().take(160)
        require(cleanTitle.isNotBlank()) { "Give your CV a name." }
        require(sourceFileMimeType == null || sourceFileMimeType in SUPPORTED_CV_MIME_TYPES) {
            "Upload a PDF or DOCX CV."
        }
        val (workspaceId, userId) = currentMembership()
        val id = UUID.randomUUID().toString()
        SupabaseClientProvider.client.from("job_cv_documents").insert(
            buildJsonObject {
                put("id", id)
                put("workspace_id", workspaceId)
                put("user_id", userId)
                put("title", cleanTitle)
                put("is_master", false)
                put("status", "active")
                sourceFileName?.let { put("source_file_name", it.take(255)) }
                sourceFileMimeType?.let { put("source_file_mime_type", it) }
                sourceStoragePath?.let { put("source_storage_path", it) }
                put("created_at", Instant.now().toString())
                put("updated_at", Instant.now().toString())
            }
        )
        return id
    }

    suspend fun saveVersion(
        documentId: String,
        label: String,
        content: JsonObject,
        isTailored: Boolean = false,
        tailoringSummary: JsonObject = buildJsonObject {},
        savedJobId: String? = null,
        includesCvPhoto: Boolean = false
    ): String {
        require(documentId.isNotBlank()) { "Choose a CV first." }
        require(content.isNotEmpty()) { "Add CV details before saving." }
        val (workspaceId, _) = currentMembership()

        // The database locks the parent document and allocates the next number
        // in one transaction. Client-side max(version_number)+1 is race-prone.
        val result = SupabaseClientProvider.client.postgrest.rpc(
            function = "save_job_cv_version",
            parameters = buildJsonObject {
                put("p_document_id", documentId)
                put("p_workspace_id", workspaceId)
                put("p_version_label", label.trim().take(160))
                put("p_content", content)
                put("p_is_tailored", isTailored)
                put("p_tailoring_summary", tailoringSummary)
                savedJobId?.takeIf(String::isNotBlank)?.let { put("p_saved_job_id", it) }
                put("p_includes_cv_photo", includesCvPhoto)
            }
        )
        return result.decodeAs<String>()
    }

    suspend fun setMasterDocument(documentId: String) {
        require(documentId.isNotBlank()) { "Choose a CV first." }
        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client
        client.from("job_cv_documents").update({
            set("is_master", false)
            set("updated_at", Instant.now().toString())
        }) {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
                eq("is_master", true)
            }
        }
        client.from("job_cv_documents").update({
            set("is_master", true)
            set("updated_at", Instant.now().toString())
        }) {
            filter {
                eq("id", documentId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
                eq("status", "active")
            }
        }
    }

    private suspend fun currentMembership(): Pair<String, String> {
        val rows = SupabaseClientProvider.client.from("workspace_members")
            .select()
            .decodeList<JsonObject>()
        val row = rows.firstOrNull()
            ?: throw IllegalStateException("No workspace membership is available for this account.")
        val workspaceId = row.stringValue("workspace_id")
        val userId = row.stringValue("user_id")
        if (workspaceId.isBlank() || userId.isBlank()) {
            throw IllegalStateException("Your workspace membership could not be verified.")
        }
        return workspaceId to userId
    }
}

private val SUPPORTED_CV_MIME_TYPES = setOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
)

private fun JsonObject.toCvDocumentOrNull(): CvDocument? {
    val id = stringValue("id")
    if (id.isBlank()) return null
    return CvDocument(
        id = id,
        title = stringValue("title"),
        isMaster = stringValue("is_master").toBoolean(),
        status = stringValue("status"),
        sourceFileName = stringValue("source_file_name").ifBlank { null },
        sourceFileMimeType = stringValue("source_file_mime_type").ifBlank { null },
        sourceStoragePath = stringValue("source_storage_path").ifBlank { null },
        updatedAt = stringValue("updated_at").ifBlank { null }
    )
}

private fun JsonObject.toCvVersionOrNull(): CvVersion? {
    val id = stringValue("id")
    val documentId = stringValue("cv_document_id")
    if (id.isBlank() || documentId.isBlank()) return null
    return CvVersion(
        id = id,
        documentId = documentId,
        versionNumber = stringValue("version_number").toIntOrNull() ?: 1,
        label = stringValue("version_label"),
        isTailored = stringValue("is_tailored").toBoolean(),
        content = this["content"] as? JsonObject ?: buildJsonObject {},
        tailoringSummary = this["tailoring_summary"] as? JsonObject ?: buildJsonObject {},
        savedJobId = stringValue("saved_job_id").ifBlank { null },
        includesCvPhoto = stringValue("includes_cv_photo").toBoolean(),
        pdfStoragePath = stringValue("pdf_storage_path").ifBlank { null },
        docxStoragePath = stringValue("docx_storage_path").ifBlank { null },
        createdAt = stringValue("created_at").ifBlank { null }
    )
}

private fun JsonObject.stringValue(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
