package com.joesync.radar.cv

import android.content.Context
import android.net.Uri
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ImportedSourceCv(
    val documentId: String,
    val versionId: String,
    val sourceStoragePath: String,
    val assistantResult: CvAssistantResult
)

/**
 * Imports an existing CV without modifying the original file.
 *
 * The original document is uploaded first and retained if AI structuring
 * fails, allowing a later retry without losing the user's source material.
 * A version is only created after the assistant returns structured content.
 */
class CvSourceImportService(
    private val assets: CvAssetRepository = CvAssetRepository(),
    private val assistant: CvAssistantRepository = CvAssistantRepository(),
    private val cvs: CvRepository = CvRepository()
) {
    suspend fun import(
        context: Context,
        uri: Uri,
        title: String
    ): ImportedSourceCv {
        require(title.isNotBlank()) { "Give this CV a name." }

        // Extract locally before any upload or AI request, so malformed or
        // image-only files fail early and do not create partial records.
        val extractedText = assets.extractCvSourceText(context, uri)
        require(extractedText.isNotBlank()) { "No readable CV text was found." }

        val documentId = cvs.createDocument(title.trim().take(160))
        val uploadedSource = assets.uploadCvSource(context, uri, documentId)

        val generated = try {
            assistant.createCvFromSource(extractedText)
        } catch (error: Exception) {
            throw IllegalStateException(
                "The original CV is safely stored, but structuring did not finish. " +
                    "Retry the import from this CV document.",
                error
            )
        }

        val content = generated.cvContent
            ?: throw IllegalStateException(
                "The original CV is safely stored, but the assistant returned no structured CV. " +
                    "Retry the import from this CV document."
            )
        require(content.isNotEmpty()) {
            "The original CV is safely stored, but no editable CV details were produced."
        }

        val versionId = cvs.saveVersion(
            documentId = documentId,
            label = "Imported source CV",
            content = content,
            isTailored = false,
            tailoringSummary = buildJsonObject {
                put("source", "uploaded_cv")
                put("summary", generated.summary)
                put("questions", buildJsonArray {
                    generated.questions.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                })
            }
        )

        return ImportedSourceCv(
            documentId = documentId,
            versionId = versionId,
            sourceStoragePath = uploadedSource.storagePath,
            assistantResult = generated
        )
    }
}
