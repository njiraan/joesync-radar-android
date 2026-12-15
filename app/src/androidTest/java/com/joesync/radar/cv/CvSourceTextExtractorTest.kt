package com.joesync.radar.cv

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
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
        val extracted = CvSourceTextExtractor(context).extract(DOCX_MIME_TYPE, docx(xml))
        assertEquals(
            "Jonathan Sakanwi\nElectrical and Electronics Engineer",
            extracted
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

    private fun docx(documentXml: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private companion object {
        const val DOCX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }
}
