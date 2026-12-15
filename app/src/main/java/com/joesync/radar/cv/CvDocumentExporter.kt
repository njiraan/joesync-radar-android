package com.joesync.radar.cv

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class CvExportLine(
    val text: String,
    val heading: Boolean = false
)

/**
 * Produces offline PDF and editable DOCX bytes from one immutable CV version.
 * Callers must pass the exact version the user selected; this class never
 * fetches or mutates database records.
 */
class CvDocumentExporter {
    fun toPdf(
        candidateName: String,
        versionNumber: Int,
        content: JsonObject
    ): ByteArray {
        require(versionNumber > 0) { "A valid CV version is required." }
        val lines = formatContent(candidateName, content)
        require(lines.any { !it.heading && it.text.isNotBlank() }) {
            "Add CV details before exporting."
        }

        val document = PdfDocument()
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textSize = BODY_TEXT_SIZE
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = SECTION_TEXT_SIZE
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = TITLE_TEXT_SIZE
        }
        val output = ByteArrayOutputStream()
        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        fun startPage() {
            pageNumber += 1
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
            y = TOP_MARGIN
            if (pageNumber == 1) {
                page?.canvas?.drawText(exportName(candidateName, content).take(90), LEFT_MARGIN, y, titlePaint)
                y += 30f
                page?.canvas?.drawText("CV · Version $versionNumber", LEFT_MARGIN, y, bodyPaint)
                y += 26f
            }
        }

        fun finishPage() {
            page?.let(document::finishPage)
            page = null
        }

        fun drawTextLine(text: String, paint: Paint, lineHeight: Float) {
            var remaining = text.replace('\n', ' ').replace('\r', ' ')
            if (remaining.isBlank()) {
                y += lineHeight
                return
            }
            while (remaining.isNotEmpty()) {
                if (y > PAGE_HEIGHT - BOTTOM_MARGIN) {
                    finishPage()
                    startPage()
                }
                val available = (PAGE_WIDTH - LEFT_MARGIN - RIGHT_MARGIN).toInt()
                val count = paint.breakText(remaining, true, available.toFloat(), null)
                    .coerceAtLeast(1)
                var splitAt = count
                if (count < remaining.length) {
                    val space = remaining.lastIndexOf(' ', count - 1)
                    if (space > 0) splitAt = space
                }
                val part = remaining.substring(0, splitAt).trimEnd()
                page?.canvas?.drawText(part, LEFT_MARGIN, y, paint)
                remaining = remaining.substring(splitAt).trimStart()
                y += lineHeight
            }
        }

        try {
            startPage()
            lines.forEach { line ->
                if (line.heading) {
                    y += 8f
                    drawTextLine(line.text, headingPaint, SECTION_LINE_HEIGHT)
                    y += 4f
                } else {
                    drawTextLine(line.text, bodyPaint, BODY_LINE_HEIGHT)
                }
            }
            finishPage()
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            page?.let(document::finishPage)
            document.close()
        }
    }

    fun toDocx(
        candidateName: String,
        versionNumber: Int,
        content: JsonObject
    ): ByteArray {
        require(versionNumber > 0) { "A valid CV version is required." }
        val lines = formatContent(candidateName, content)
        require(lines.any { !it.heading && it.text.isNotBlank() }) {
            "Add CV details before exporting."
        }

        val documentXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
            appendParagraph(exportName(candidateName, content), "Title")
            appendParagraph("CV · Version $versionNumber", null)
            lines.forEach { line ->
                appendParagraph(line.text, if (line.heading) "Heading1" else null)
            }
            append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr></w:body></w:document>""")
        }

        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(CONTENT_TYPES_XML.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(ROOT_RELATIONSHIPS_XML.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/styles.xml"))
            zip.write(STYLES_XML.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
            zip.write(DOCUMENT_RELATIONSHIPS_XML.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    fun formatContent(candidateName: String, content: JsonObject): List<CvExportLine> {
        val lines = mutableListOf<CvExportLine>()
        val personal = content["personal"] as? JsonObject
        val contact = listOfNotNull(
            personal?.stringField("email"),
            personal?.stringField("phone"),
            personal?.stringField("location"),
            personal?.stringField("links")
        ).filter(String::isNotBlank).joinToString(" · ")
        if (contact.isNotBlank()) lines += CvExportLine(contact)

        val sectionOrder = (content["section_order"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .orEmpty()
        val defaultKeys = listOf(
            "summary", "experience", "education", "skills", "projects",
            "certifications", "achievements", "languages"
        )
        val keys = (sectionOrder + defaultKeys + content.keys).distinct()
        keys.forEach { key ->
            if (key in setOf("personal", "section_order", "template_id")) return@forEach
            val value = content[key] ?: return@forEach
            val title = SECTION_TITLES[key] ?: key.toSectionTitle()
            val sectionLines = mutableListOf<CvExportLine>()
            appendValue(sectionLines, value)
            val nonEmpty = sectionLines.filter { it.text.isNotBlank() }
            if (nonEmpty.isNotEmpty()) {
                lines += CvExportLine(title, heading = true)
                lines += nonEmpty
            }
        }
        require(lines.size <= MAX_EXPORT_LINES && lines.sumOf { it.text.length } <= MAX_EXPORT_CHARACTERS) {
            "This CV is too large to export. Shorten the content and try again."
        }
        return lines
    }

    private fun appendValue(target: MutableList<CvExportLine>, value: JsonElement) {
        when (value) {
            is JsonObject -> value.forEach { (key, child) ->
                if (key in setOf("id", "template_id", "section_order")) return@forEach
                val before = target.size
                appendValue(target, child)
                if (target.size > before && child !is JsonPrimitive) {
                    // Object field names are retained as labels so dates, roles,
                    // employers and qualifications remain understandable.
                    target.add(before, CvExportLine(key.toSectionTitle(), heading = true))
                }
            }
            is JsonArray -> value.forEach { item ->
                if (item is JsonObject) {
                    val before = target.size
                    appendValue(target, item)
                    if (target.size > before) target.add(before, CvExportLine("•", heading = false))
                } else appendValue(target, item)
            }
            is JsonPrimitive -> if (value.isString) {
                value.contentOrNull?.takeIf(String::isNotBlank)?.let {
                    target += CvExportLine(it)
                }
            } else if (value.toString() != "null") {
                target += CvExportLine(value.toString())
            }
            JsonNull -> Unit
        }
    }

    private fun exportName(candidateName: String, content: JsonObject): String =\n        candidateName.ifBlank { (content["personal"] as? JsonObject)?.stringField("name").orEmpty() }\n            .ifBlank { "Curriculum Vitae" }\n\n    private fun StringBuilder.appendParagraph(text: String, style: String?) {
        append("<w:p>")
        if (style != null) append("""<w:pPr><w:pStyle w:val="$style"/></w:pPr>""")
        append("<w:r><w:t xml:space=\"preserve\">")
        append(text.xmlEscape())
        append("</w:t></w:r></w:p>")
    }

    private fun String.xmlEscape(): String = buildString {
        this@xmlEscape.filter { it.code >= 0x20 || it in "\t\n\r" }.forEach { char ->
            append(
                when (char) {
                    '&' -> "&amp;"
                    '<' -> "&lt;"
                    '>' -> "&gt;"
                    '"' -> "&quot;"
                    '\'' -> "&apos;"
                    else -> char
                }
            )
        }
    }

    private fun String.toSectionTitle(): String =
        replace('_', ' ').split(Regex("\\s+"))
            .filter(String::isNotBlank)
            .joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

    private fun JsonObject.stringField(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private companion object {
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        const val LEFT_MARGIN = 48f
        const val RIGHT_MARGIN = 48f
        const val TOP_MARGIN = 54f
        const val BOTTOM_MARGIN = 52f
        const val TITLE_TEXT_SIZE = 20f
        const val SECTION_TEXT_SIZE = 12f
        const val BODY_TEXT_SIZE = 10f
        const val SECTION_LINE_HEIGHT = 17f
        const val BODY_LINE_HEIGHT = 14f
        const val MAX_EXPORT_LINES = 2_500
        const val MAX_EXPORT_CHARACTERS = 150_000

        val SECTION_TITLES = mapOf(
            "summary" to "Professional Summary",
            "experience" to "Work Experience",
            "education" to "Education",
            "skills" to "Skills",
            "projects" to "Projects",
            "certifications" to "Certifications",
            "achievements" to "Achievements",
            "languages" to "Languages"
        )

        const val CONTENT_TYPES_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>"""
        const val ROOT_RELATIONSHIPS_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""
        const val DOCUMENT_RELATIONSHIPS_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>"""
        const val STYLES_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:rPr><w:b/><w:sz w:val="36"/></w:rPr></w:style><w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="26"/></w:rPr></w:style><w:style w:type="paragraph" w:styleId="Normal"><w:name w:val="Normal"/><w:rPr><w:sz w:val="20"/></w:rPr></w:style></w:styles>"""
    }
}
