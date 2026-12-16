package com.joesync.radar.cv

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

data class GeneratedCvExport(
    val versionId: String,
    val fileName: String,
    val format: CvExportFormat,
    val storagePath: String,
    val bytes: ByteArray
)

/**
 * Coordinates deterministic export generation, private version-linked storage,
 * and user-mediated saving through Android's Storage Access Framework.
 */
class CvExportService(
    private val exporter: CvDocumentExporter = CvDocumentExporter(),
    private val assets: CvAssetRepository = CvAssetRepository()
) {
    /**
     * Generates a selected immutable version for the Android save dialog.
     * This path is intentionally local-only: it does not require the optional
     * private Supabase Storage bucket to be configured.
     */
    suspend fun generateForDevice(
        version: CvVersion,
        candidateName: String,
        format: CvExportFormat
    ): GeneratedCvExport = withContext(Dispatchers.IO) {
        require(version.id.isNotBlank()) { "Choose a saved CV version." }
        val bytes = when (format) {
            CvExportFormat.PDF -> exporter.toPdf(candidateName, version.versionNumber, version.content)
            CvExportFormat.DOCX -> exporter.toDocx(candidateName, version.versionNumber, version.content)
        }
        GeneratedCvExport(
            versionId = version.id,
            fileName = fileName(candidateName, version.versionNumber, format),
            format = format,
            storagePath = "",
            bytes = bytes
        )
    }

    suspend fun generateAndStore(
        version: CvVersion,
        candidateName: String
    ): GeneratedCvExport = withContext(Dispatchers.IO) {
        require(version.id.isNotBlank()) { "Choose a saved CV version." }
        val format = CvExportFormat.PDF
        val bytes = exporter.toPdf(candidateName, version.versionNumber, version.content)
        val uploaded = assets.saveCvExport(version.id, format, bytes)
        GeneratedCvExport(
            versionId = version.id,
            fileName = fileName(candidateName, version.versionNumber, format),
            format = format,
            storagePath = uploaded.storagePath,
            bytes = bytes
        )
    }

    suspend fun generateAndStoreDocx(
        version: CvVersion,
        candidateName: String
    ): GeneratedCvExport = withContext(Dispatchers.IO) {
        require(version.id.isNotBlank()) { "Choose a saved CV version." }
        val format = CvExportFormat.DOCX
        val bytes = exporter.toDocx(candidateName, version.versionNumber, version.content)
        val uploaded = assets.saveCvExport(version.id, format, bytes)
        GeneratedCvExport(
            versionId = version.id,
            fileName = fileName(candidateName, version.versionNumber, format),
            format = format,
            storagePath = uploaded.storagePath,
            bytes = bytes
        )
    }

    suspend fun saveToDevice(
        context: Context,
        destination: Uri,
        export: GeneratedCvExport
    ) = withContext(Dispatchers.IO) {
        require(export.bytes.isNotEmpty()) { "The generated export is empty." }
        val output = context.contentResolver.openOutputStream(destination, "w")
            ?: throw IOException("Android could not open the selected save location.")
        output.use {
            it.write(export.bytes)
            it.flush()
        }
    }

    private fun fileName(
        candidateName: String,
        versionNumber: Int,
        format: CvExportFormat
    ): String {
        val safeName = candidateName.trim()
            .replace(Regex("[^A-Za-z0-9_-]+"), "-")
            .trim('-')
            .take(48)
            .ifBlank { "CV" }
        return "$safeName-v$versionNumber.${format.extension}"
    }
}
