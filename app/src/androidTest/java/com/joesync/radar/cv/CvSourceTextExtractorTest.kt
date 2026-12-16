package com.joesync.radar.cv

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class CvSourceTextExtractorTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun extractsTextFromDocxMainDocument() = runBlocking {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p><w:r><w:t>Jonathan Sakanwi</w:t></w:r></w:p>
                <w:p><w:r><w:t>Electrical and Electronics Engineer</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        assertEquals(
            "Jonathan Sakanwi\nElectrical and Electronics Engineer",
            CvSourceTextExtractor(context).extract(DOCX_MIME_TYPE, docx(xml))
        )
    }

    @Test
    fun decodesXmlEntitiesInDocxText() = runBlocking {
        val xml = """
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body><w:p><w:r><w:t>Research &amp; Development</w:t></w:r></w:p></w:body>
            </w:document>
        """.trimIndent()

        assertEquals(
            "Research & Development",
            CvSourceTextExtractor(context).extract(DOCX_MIME_TYPE, docx(xml))
        )
    }

    @Test
    fun rejectsUnsupportedMimeType() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                CvSourceTextExtractor(context).extract("text/plain", byteArrayOf(1, 2, 3))
            }
        }
    }

    @Test
    fun rejectsInvalidPdfSignature() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                CvSourceTextExtractor(context).extract("application/pdf", "not a pdf".encodeToByteArray())
            }
        }
    }

    @Test
    fun rejectsDocxWithoutMainDocumentPart() = runBlocking {
        val bytes = zip("word/styles.xml", "<w:styles/>")
        assertThrows(IOException::class.java) {
            runBlocking {
                CvSourceTextExtractor(context).extract(DOCX_MIME_TYPE, bytes)
            }
        }
    }

    @Test
    fun rejectsEmptySourceFile() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                CvSourceTextExtractor(context).extract(DOCX_MIME_TYPE, byteArrayOf())
            }
        }
    }

    private fun docx(documentXml: String): ByteArray =
        zip("word/document.xml", documentXml)

    private fun zip(entryName: String, entryContent: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(entryName))
            zip.write(entryContent.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private companion object {
        const val DOCX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }
}
