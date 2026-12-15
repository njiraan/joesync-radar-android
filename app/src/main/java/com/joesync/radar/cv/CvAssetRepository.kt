package com.joesync.radar.cv

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.Storage
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID

private val SUPPORTED_SOURCE_MIME_TYPES = setOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
)

enum class CandidateImageKind(val filePrefix: String) {
    PROFILE_AVATAR("avatar"),
    CV_PORTRAIT("cv-portrait")
}

data class UploadedCandidateImage(
    val storagePath: String,
    val mimeType: String,
    val sizeBytes: Int
)

data class UploadedCvSource(
    val storagePath: String,
    val mimeType: String,
    val sizeBytes: Int
)

enum class CvExportFormat(val extension: String, val mimeType: String) {
    PDF("pdf", "application/pdf"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
}

data class UploadedCvExport(
    val storagePath: String,
    val format: CvExportFormat,
    val sizeBytes: Int
)

/**
 * Uploads private candidate images through the Clerk-authenticated Supabase client.
 * The database stores object paths only; public URLs are never created.
 */
class CvAssetRepository {
    suspend fun uploadCandidateImage(
        context: Context,
        uri: Uri,
        kind: CandidateImageKind
    ): UploadedCandidateImage {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)
            ?: throw IllegalArgumentException("The selected image format could not be identified.")
        val extension = when (mimeType.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> throw IllegalArgumentException("Choose a JPG, PNG or WebP image.")
        }

        val bytes = resolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_IMAGE_BYTES) {
                    throw IllegalArgumentException("Images must be 5 MB or smaller.")
                }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: throw IOException("The selected image could not be opened.")

        if (bytes.isEmpty()) throw IllegalArgumentException("The selected image is empty.")
        require(bytes.matchesImageSignature(mimeType)) {
            "The selected file does not match its declared image format."
        }

        val (workspaceId, userId) = currentMembership()
        val column = when (kind) {
            CandidateImageKind.PROFILE_AVATAR -> "avatar_storage_path"
            CandidateImageKind.CV_PORTRAIT -> "cv_photo_storage_path"
        }
        val previousPath = SupabaseClientProvider.client.from("job_candidate_profiles").select {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
            limit(1)
        }.decodeList<kotlinx.serialization.json.JsonObject>().firstOrNull()
            ?.get(column)?.jsonPrimitive?.contentOrNull.orEmpty()
        val path = "$userId/profile/${kind.filePrefix}-${UUID.randomUUID()}.$extension"
        val bucket = SupabaseClientProvider.client.pluginManager.getPlugin(Storage).from(BUCKET)
        bucket.upload(path, bytes) { upsert = false }

        try {
            val client = SupabaseClientProvider.client
            client.from("job_candidate_profiles").upsert(
                buildJsonObject {
                    put("workspace_id", workspaceId)
                    put("user_id", userId)
                    when (kind) {
                        CandidateImageKind.PROFILE_AVATAR -> put("avatar_storage_path", path)
                        CandidateImageKind.CV_PORTRAIT -> put("cv_photo_storage_path", path)
                    }
                    put("updated_at", java.time.Instant.now().toString())
                }
            ) {
                onConflict = "workspace_id,user_id"
            }
        } catch (error: Exception) {
            throw IllegalStateException(
                "The image uploaded but its profile reference could not be saved. Please retry.",
                error
            )
        }

        if (previousPath.isNotBlank() && previousPath != path) {
            runCatching { bucket.delete(previousPath) }
        }
        return UploadedCandidateImage(path, mimeType, bytes.size)
    }

    /**
     * Reads a selected source CV and extracts its text locally before the
     * assistant uses it. No file bytes are sent to an AI provider by this method.
     */
    suspend fun extractCvSourceText(
        context: Context,
        uri: Uri
    ): String {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)
            ?: throw IllegalArgumentException("The selected document format could not be identified.")
        require(mimeType in SUPPORTED_SOURCE_MIME_TYPES) {
            "Upload a PDF or DOCX document."
        }
        val bytes = readBounded(
            resolver.openInputStream(uri)
                ?: throw IOException("The selected CV could not be opened."),
            MAX_DOCUMENT_BYTES
        )
        require(bytes.isNotEmpty()) { "The selected CV is empty." }
        val validSignature = when (mimeType) {
            "application/pdf" -> bytes.matchesDocumentSignature("pdf")
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ->
                bytes.matchesDocumentSignature("docx")
            else -> false
        }
        require(validSignature) {
            "The selected file does not contain a valid document signature."
        }
        return CvSourceTextExtractor(context).extract(mimeType, bytes)
    }

    suspend fun uploadCvSource(
        context: Context,
        uri: Uri,
        documentId: String
    ): UploadedCvSource {
        require(documentId.matches(Regex("^[0-9a-fA-F-]{36}$"))) {
            "Choose a valid CV document."
        }
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)
            ?: throw IllegalArgumentException("The selected document format could not be identified.")
        val extension = when (mimeType.lowercase()) {
            "application/pdf" -> "pdf"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            else -> throw IllegalArgumentException("Upload a PDF or DOCX document.")
        }
        val bytes = readBounded(
            resolver.openInputStream(uri) ?: throw IOException("The selected CV could not be opened."),
            MAX_DOCUMENT_BYTES
        )
        if (bytes.isEmpty()) throw IllegalArgumentException("The selected CV is empty.")
        require(bytes.matchesDocumentSignature(extension)) {
            "The selected file does not contain a valid $extension document signature."
        }

        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client
        client.from("job_cv_documents").select {
            filter {
                eq("id", documentId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
            limit(1)
        }.decodeList<kotlinx.serialization.json.JsonObject>().firstOrNull()
            ?: throw IllegalArgumentException("That CV document is not available in your account.")
        val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?.take(255)
            ?: "uploaded-cv.$extension"
        val path = "$userId/cv/source/$documentId-${UUID.randomUUID()}.$extension"
        client.pluginManager.getPlugin(Storage).from(BUCKET).upload(path, bytes) { upsert = false }

        try {
            client.from("job_cv_documents").update({
                set("source_file_name", displayName)
                set("source_file_mime_type", mimeType)
                set("source_storage_path", path)
                set("updated_at", java.time.Instant.now().toString())
            }) {
                filter {
                    eq("id", documentId)
                    eq("workspace_id", workspaceId)
                    eq("user_id", userId)
                }
            }
        } catch (error: Exception) {
            throw IllegalStateException(
                "The CV uploaded but its document record could not be updated. Please retry.",
                error
            )
        }
        return UploadedCvSource(path, mimeType, bytes.size)
    }

    /**
     * Stores a generated export privately and attaches its object path to the
     * exact immutable CV version. A failed database update removes the new file.
     */
    suspend fun saveCvExport(
        versionId: String,
        format: CvExportFormat,
        bytes: ByteArray
    ): UploadedCvExport {
        require(versionId.matches(Regex("^[0-9a-fA-F-]{36}$"))) {
            "Choose a valid CV version."
        }
        require(bytes.isNotEmpty() && bytes.size <= MAX_DOCUMENT_BYTES) {
            "Generated CV exports must be between 1 byte and 10 MB."
        }
        require(bytes.matchesExportSignature(format)) {
            "The generated file does not match the selected export format."
        }

        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client
        val version = client.from("job_cv_versions").select {
            filter {
                eq("id", versionId)
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
            limit(1)
        }.decodeList<kotlinx.serialization.json.JsonObject>().firstOrNull()
            ?: throw IllegalArgumentException("That CV version is not available in your account.")

        val column = when (format) {
            CvExportFormat.PDF -> "pdf_storage_path"
            CvExportFormat.DOCX -> "docx_storage_path"
        }
        val previousPath = version[column]?.jsonPrimitive?.contentOrNull.orEmpty()
        val extension = format.extension
        val path = "$userId/cv/exports/$versionId-${UUID.randomUUID()}.$extension"
        val bucket = client.pluginManager.getPlugin(Storage).from(BUCKET)
        bucket.upload(path, bytes) { upsert = false }

        try {
            client.from("job_cv_versions").update({
                set(column, path)
            }) {
                filter {
                    eq("id", versionId)
                    eq("workspace_id", workspaceId)
                    eq("user_id", userId)
                }
            }
        } catch (error: Exception) {
            runCatching { bucket.delete(path) }
            throw IllegalStateException(
                "The export uploaded but could not be linked to its CV version. Please retry.",
                error
            )
        }

        if (previousPath.isNotBlank() && previousPath != path) {
            runCatching { bucket.delete(previousPath) }
        }
        return UploadedCvExport(path, format, bytes.size)
    }

    suspend fun deleteCandidateImage(kind: CandidateImageKind) {
        val (workspaceId, userId) = currentMembership()
        val client = SupabaseClientProvider.client
        val row = client.from("job_candidate_profiles").select {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
            limit(1)
        }.decodeList<kotlinx.serialization.json.JsonObject>().firstOrNull()
        val column = when (kind) {
            CandidateImageKind.PROFILE_AVATAR -> "avatar_storage_path"
            CandidateImageKind.CV_PORTRAIT -> "cv_photo_storage_path"
        }
        val oldPath = row?.get(column)?.jsonPrimitive?.contentOrNull.orEmpty()
        if (oldPath.isBlank()) return

        client.from("job_candidate_profiles").update({
            if (kind == CandidateImageKind.PROFILE_AVATAR) set("avatar_storage_path", null as String?)
            else set("cv_photo_storage_path", null as String?)
            set("updated_at", java.time.Instant.now().toString())
        }) {
            filter {
                eq("workspace_id", workspaceId)
                eq("user_id", userId)
            }
        }
        client.pluginManager.getPlugin(Storage).from(BUCKET).delete(oldPath)
    }

    suspend fun downloadPrivateAsset(path: String): ByteArray {
        val (_, userId) = currentMembership()
        require(path.startsWith("$userId/") && !path.contains("..")) {
            "This file does not belong to the signed-in account."
        }
        return SupabaseClientProvider.client.pluginManager.getPlugin(Storage).from(BUCKET).downloadAuthenticated(path)
    }

    private suspend fun currentMembership(): Pair<String, String> {
        val rows = SupabaseClientProvider.client.from("workspace_members")
            .select()
            .decodeList<kotlinx.serialization.json.JsonObject>()
        val row = rows.firstOrNull()
            ?: throw IllegalStateException("No workspace membership is available for this account.")
        val workspaceId = row["workspace_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val userId = row["user_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (workspaceId.isBlank() || userId.isBlank()) {
            throw IllegalStateException("Your workspace membership could not be verified.")
        }
        return workspaceId to userId
    }

    private companion object {
        const val BUCKET = "joesync-user-assets"
        const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        const val MAX_DOCUMENT_BYTES = 10 * 1024 * 1024
    }
}

private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray = input.use { stream ->
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0
    while (true) {
        val count = stream.read(buffer)
        if (count < 0) break
        total += count
        if (total > maxBytes) throw IllegalArgumentException("Files must be 10 MB or smaller.")
        output.write(buffer, 0, count)
    }
    output.toByteArray()
}

private fun ByteArray.matchesImageSignature(mimeType: String): Boolean = when (mimeType.lowercase()) {
    "image/jpeg", "image/jpg" ->
        size >= 3 && this[0] == 0xFF.toByte() && this[1] == 0xD8.toByte() && this[2] == 0xFF.toByte()
    "image/png" ->
        size >= 8 && copyOfRange(0, 8).contentEquals(byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        ))
    "image/webp" ->
        size >= 12 &&
            this[0] == 'R'.code.toByte() &&
            this[1] == 'I'.code.toByte() &&
            this[2] == 'F'.code.toByte() &&
            this[3] == 'F'.code.toByte() &&
            this[8] == 'W'.code.toByte() &&
            this[9] == 'E'.code.toByte() &&
            this[10] == 'B'.code.toByte() &&
            this[11] == 'P'.code.toByte()
    else -> false
}

private fun ByteArray.matchesExportSignature(format: CvExportFormat): Boolean = when (format) {
    CvExportFormat.PDF -> matchesDocumentSignature("pdf")
    CvExportFormat.DOCX -> matchesDocumentSignature("docx")
}

private fun ByteArray.matchesDocumentSignature(extension: String): Boolean = when (extension) {
    "pdf" -> {
        val marker = "%PDF-".encodeToByteArray()
        val searchLimit = minOf(size, 1024)
        (0..(searchLimit - marker.size).coerceAtLeast(-1)).any { offset ->
            copyOfRange(offset, offset + marker.size).contentEquals(marker)
        }
    }
    "docx" ->
        size >= 4 &&
            this[0] == 'P'.code.toByte() &&
            this[1] == 'K'.code.toByte() &&
            this[2] == 0x03.toByte() &&
            this[3] == 0x04.toByte()
    else -> false
}
