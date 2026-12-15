package com.joesync.radar.cv

import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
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
                set("is_master", false)
                put("status", "active")
                sourceFileName?.let { put("source_file_name", it.take(255)) }
                sourceFileMimeType?.let { put("source_file_mime_type", it) }
                sourceStoragePath?.let { put("source_storage_path", it) }
                put("created_at", Instant.now().toString())
                set("updated_at", Instant.now().toString())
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
        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client

        val document = client.from("job_cv_documents").select {
            filter {
                eq("id", documentId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
                eq("status", "active")
            }
            limit(1)
        }.decodeList<JsonObject>().firstOrNull()
            ?: throw IllegalArgumentException("That CV is not available in your account.")

        val latestVersion = client.from("job_cv_versions").select {
            filter {
                eq("cv_document_id", documentId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
            order("version_number", Order.DESCENDING)
            limit(1)
        }.decodeList<JsonObject>().firstOrNull()
        val nextNumber = ((latestVersion?.get("version_number")?.jsonPrimitive?.contentOrNull)
            ?.toIntOrNull() ?: 0) + 1
        val sourceVersionId = latestVersion?.get("id")?.jsonPrimitive?.contentOrNull
        val versionId = UUID.randomUUID().toString()

        client.from("job_cv_versions").insert(buildJsonObject {
            put("id", versionId)
            put("workspace_id", workspaceId)
            put("user_id", userId)
            put("cv_document_id", documentId)
            sourceVersionId?.let { put("source_version_id", it) }
            savedJobId?.let { put("saved_job_id", it) }
            put("version_number", nextNumber)
            put("version_label", label.trim().ifBlank { if (isTailored) "Tailored version $nextNumber" else "Version $nextNumber" }.take(160))
            put("is_tailored", isTailored)
            put("content", content)
            put("tailoring_summary", tailoringSummary)
            put("includes_cv_photo", includesCvPhoto)
            put("created_at", Instant.now().toString())
        })

        client.from("job_cv_documents").update({
            put("updated_at", Instant.now().toString())
        }) {
            filter {
                eq("id", documentId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
        }
        return versionId
    }

    suspend fun setMasterDocument(documentId: String) {
        require(documentId.isNotBlank()) { "Choose a CV first." }
        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client
        client.from("job_cv_documents").update({
            put("is_master", false)
            put("updated_at", Instant.now().toString())
        }) {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
                eq("is_master", true)
            }
        }
        client.from("job_cv_documents").update({
            set("is_master", true)
            put("updated_at", Instant.now().toString())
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
