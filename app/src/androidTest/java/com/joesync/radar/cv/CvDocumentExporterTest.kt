package com.joesync.radar.cv

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
class CvDocumentExporterTest {
    private val exporter = CvDocumentExporter()

    @Test
    fun createsPdfWithPdfSignature() {
        val pdf = exporter.toPdf("Candidate Name", 3, sampleContent())
        assertTrue(pdf.size > 500)
        assertTrue(pdf.copyOfRange(0, 5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun createsEditableDocxWithExpectedOfficePartsAndEscapedText() {
        val docx = exporter.toDocx("Candidate Name", 3, sampleContent())
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(docx)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name.endsWith(".xml")) {
                    entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                }
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries.containsKey("word/styles.xml"))
        val document = entries["word/document.xml"].orEmpty()
        assertTrue(document.contains("Candidate Name"))
        assertTrue(document.contains("Engineer &amp; Analyst"))
        assertTrue(document.contains("Professional Summary"))
        assertFalse(document.contains("Engineer & Analyst"))
    }

    @Test
    fun rejectsEmptyCvContent() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            exporter.toDocx("Candidate Name", 1, buildJsonObject {})
        }
    }

    private fun sampleContent() = buildJsonObject {
        put("personal", buildJsonObject {
            put("name", "Candidate Name")
            put("email", "candidate@example.com")
            put("location", "Lagos")
        })
        put("summary", "Engineer & Analyst with practical project experience.")
        put("skills", kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("Kotlin"))
            add(kotlinx.serialization.json.JsonPrimitive("Automation"))
        })
    }
}
