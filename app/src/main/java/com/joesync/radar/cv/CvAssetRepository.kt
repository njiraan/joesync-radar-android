package com.joesync.radar.cv

import android.content.Context
import android.net.Uri
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.from
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID

enum class CandidateImageKind(val filePrefix: String) {
    PROFILE_AVATAR("avatar"),
    CV_PORTRAIT("cv-portrait")
}

data class UploadedCandidateImage(
    val storagePath: String,
    val mimeType: String,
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

        val (workspaceId, userId) = currentMembership()
        val path = "$userId/profile/${kind.filePrefix}-${UUID.randomUUID()}.$extension"
        val bucket = SupabaseClientProvider.client.storage.from(BUCKET)
        bucket.upload(path, bytes) {
            upsert = false
        }

        try {
            val client = SupabaseClientProvider.client
            client.from("job_candidate_profiles").upsert(
                buildJsonArray {
                    add(buildJsonObject {
                        put("workspace_id", workspaceId)
                        put("user_id", userId)
                        when (kind) {
                            CandidateImageKind.PROFILE_AVATAR -> put("avatar_storage_path", path)
                            CandidateImageKind.CV_PORTRAIT -> put("cv_photo_storage_path", path)
                        }
                        put("updated_at", java.time.Instant.now().toString())
                    })
                }
            ) {
                onConflict = "workspace_id,user_id"
            }
        } catch (error: Exception) {
            // Do not expose a path as saved if its profile reference failed to persist.
            // The private orphan can be removed by a later cleanup pass.
            throw IllegalStateException("The image uploaded but its profile reference could not be saved. Please retry.", error)
        }

        return UploadedCandidateImage(path, mimeType, bytes.size)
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
    }
}
