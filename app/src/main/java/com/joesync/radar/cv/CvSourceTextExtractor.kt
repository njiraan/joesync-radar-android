package com.joesync.radar.cv

import android.content.Context
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * Extracts editable text from a user-selected PDF or DOCX CV.
 *
 * Uploaded files are treated as untrusted data: only the DOCX main document
 * part is read, XML document declarations are disabled, and both compressed
 * input and expanded XML/text are bounded before parsing.
 */
class CvSourceTextExtractor(
    context: Context
) {
    private val appContext = context.applicationContext

    suspend fun extract(mimeType: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            require(bytes.isNotEmpty()) { "The selected CV is empty." }
            require(bytes.size <= MAX_SOURCE_BYTES) { "CV files must be 10 MB or smaller." }

            val extracted = when (mimeType.lowercase()) {
                PDF_MIME_TYPE -> extractPdf(bytes)
                DOCX_MIME_TYPE -> extractDocx(bytes)
                else -> throw IllegalArgumentException("Upload a PDF or DOCX CV.")
            }.normalizeExtractedText()

            if (extracted.isBlank()) {
                throw IllegalArgumentException(
                    "No selectable text was found. This CV may be a scanned image; upload a text-based PDF or DOCX."
                )
            }
            extracted.take(MAX_EXTRACTED_CHARACTERS)
        }

    private fun extractPdf(bytes: ByteArray): String {
        require(bytes.startsWith(PDF_SIGNATURE)) {
            "The selected file is not a valid PDF document."
        }
        PDFBoxResourceLoader.init(appContext)
        PDDocument.load(bytes).use { document ->
            require(!document.isEncrypted) { "This PDF is password-protected. Upload an unlocked copy." }
            require(document.numberOfPages in 1..MAX_PDF_PAGES) {
                "CV PDFs must contain between 1 and $MAX_PDF_PAGES pages."
            }
            return PDFTextStripper().getText(document)
        }
    }

    private fun extractDocx(bytes: ByteArray): String {
        require(bytes.startsWith(DOCX_SIGNATURE)) {
            "The selected file is not a valid DOCX document."
        }

        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == WORD_DOCUMENT_XML) {
                    val xml = readBounded(zip, MAX_DOCX_XML_BYTES)
                    return parseWordDocument(xml)
                }
            }
        }
        throw IOException("The DOCX file does not contain its main document content.")
    }

    private fun parseWordDocument(xml: ByteArray): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(ByteArrayInputStream(xml), "UTF-8")

        val output = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && output.length < MAX_EXTRACTED_CHARACTERS) {
            when (event) {
                XmlPullParser.START_TAG -> if (parser.name == "tab") output.append('\t')
                XmlPullParser.TEXT -> output.append(parser.text)
                XmlPullParser.END_TAG -> if (parser.name == "p") output.append('\n')
            }
            event = parser.next()
        }
        return output.toString()
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) {
                throw IllegalArgumentException("The DOCX document contains too much expanded content.")
            }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun String.normalizeExtractedText(): String =
        replace('\u0000'.toString(), "")
            .replace(Regex("[\\t ]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private companion object {
        const val PDF_MIME_TYPE = "application/pdf"
        const val DOCX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        const val WORD_DOCUMENT_XML = "word/document.xml"
        const val MAX_SOURCE_BYTES = 10 * 1024 * 1024
        const val MAX_DOCX_XML_BYTES = 5 * 1024 * 1024
        const val MAX_EXTRACTED_CHARACTERS = 150_000
        const val MAX_PDF_PAGES = 100
        val PDF_SIGNATURE = "%PDF-".toByteArray(Charsets.US_ASCII)
        val DOCX_SIGNATURE = byteArrayOf(0x50, 0x4b, 0x03, 0x04)
    }
}
