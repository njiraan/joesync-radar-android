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
 * fails. A later retry re-downloads that private source file and creates a
 * new immutable version on the same CV document.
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
        return structureAndSave(documentId, uploadedSource.storagePath, extractedText)
    }

    /**
     * Retries AI structuring from the original private source file already
     * attached to a CV document. It never asks the user to upload the file
     * again and never replaces or deletes the original source asset.
     */
    suspend fun retry(context: Context, documentId: String): ImportedSourceCv {
        require(documentId.isNotBlank()) { "Choose a CV document first." }
        val document = cvs.loadDocuments().firstOrNull { it.id == documentId }
            ?: throw IllegalArgumentException("That CV document is not available in your account.")
        val sourcePath = document.sourceStoragePath
            ?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException("This CV document has no stored source file to retry.")
        val mimeType = document.sourceFileMimeType
            ?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException("The original CV file type is missing. Upload the source file again.")

        val sourceBytes = assets.downloadPrivateAsset(sourcePath)
        val extractedText = CvSourceTextExtractor(context).extract(mimeType, sourceBytes)
        require(extractedText.isNotBlank()) { "No readable CV text was found in the stored source file." }
        return structureAndSave(documentId, sourcePath, extractedText)
    }

    private suspend fun structureAndSave(
        documentId: String,
        sourceStoragePath: String,
        extractedText: String
    ): ImportedSourceCv {
        val generated = try {
            assistant.createCvFromSource(extractedText)
        } catch (error: Exception) {
            throw IllegalStateException(
                "The original CV is safely stored, but structuring did not finish. " +
                    "You can retry from this CV document.",
                error
            )
        }

        val content = generated.cvContent
            ?: throw IllegalStateException(
                "The original CV is safely stored, but the assistant returned no structured CV. " +
                    "You can retry from this CV document."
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
            sourceStoragePath = sourceStoragePath,
            assistantResult = generated
        )
    }
}
