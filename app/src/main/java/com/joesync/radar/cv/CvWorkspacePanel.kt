package com.joesync.radar.cv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Divider
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun CvWorkspacePanel(
    page: String,
    state: CvWorkspaceUiState,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    onLoad: () -> Unit,
    onTitleChange: (String) -> Unit,
    onLabelChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onJobTitleChange: (String) -> Unit,
    onCompanyChange: (String) -> Unit,
    onJobDescriptionChange: (String) -> Unit,
    onLetterSubjectChange: (String) -> Unit,
    onLetterBodyChange: (String) -> Unit,
    onSelectDocument: (String) -> Unit,
    onSelectVersion: (String) -> Unit,
    onEditorContentChange: (String) -> Unit,
    onSaveEditedVersion: () -> Unit,
    onImportSource: () -> Unit,
    onGenerateCv: () -> Unit,
    onSaveVersion: () -> Unit,
    onTailorCv: () -> Unit,
    onGenerateLetter: () -> Unit,
    onSaveLetter: () -> Unit,
    onExportPdf: () -> Unit,
    onExportDocx: () -> Unit
) {
    var selectedTemplate by rememberSaveable { mutableStateOf("Minimal") }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text("Back") }
            TextButton(onClick = onLoad, enabled = !state.loading) { Text("Refresh") }
        }
        when (page) {
            "cv_import" -> {
                Text("Import an existing CV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Choose a text-based PDF or DOCX. The original file is kept in your private workspace; JoeSync creates a structured version you can review.")
                CvField("CV name", state.cvTitle, onTitleChange)
                Button(onClick = onImportSource, enabled = !state.working, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.working) "Importing CV…" else "Choose PDF or DOCX")
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }
            "cv_create" -> {
                Text("Create your CV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Tell the assistant about your real experience. It will draft a CV for you to review.")
                CvField("CV name", state.cvTitle, onTitleChange)
                CvField("Your background, experience, skills and achievements", state.notes, onNotesChange, multiline = true)
                Button(onClick = onGenerateCv, enabled = !state.working && state.notes.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.working) "Creating your CV…" else "Generate CV draft")
                }
                GeneratedCvResult(state)
                if (state.result?.cvContent != null) {
                    CvField("Version name", state.versionLabel, onLabelChange)
                    Button(onClick = onSaveVersion, enabled = !state.working, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.working) "Saving…" else "Save CV version")
                    }
                }
            }
            "cv_templates" -> {
                Text("Choose a CV template", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Choose a layout for the document preview. Your content remains unchanged.")
                listOf("Minimal", "Modern", "Executive", "Technical", "Creative").forEach { template ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selectedTemplate == template) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                        ),
                        onClick = { selectedTemplate = template }
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(template, fontWeight = FontWeight.SemiBold)
                            Text(
                                when (template) {
                                    "Minimal" -> "Clean typography and compact spacing."
                                    "Modern" -> "Contemporary headings and clear section hierarchy."
                                    "Executive" -> "Leadership-focused, structured presentation."
                                    "Technical" -> "Skills and technical experience take priority."
                                    else -> "Expressive layout for creative portfolios."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Button(onClick = { onNavigate("cv_preview") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Preview $selectedTemplate template")
                }
            }
            "cv_tailor" -> {
                Text("Tailor your CV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Select a saved CV version and provide the target listing. The assistant will explain every suggested change.")
                if (state.versions.isEmpty()) {
                    Text("Save a CV version first, then return here to tailor it.")
                    OutlinedButton(onClick = { onNavigate("cv_create") }, modifier = Modifier.fillMaxWidth()) { Text("Create a CV first") }
                } else {
                    state.versions.forEach { version ->
                        OutlinedButton(
                            onClick = { onSelectVersion(version.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text((if (state.selectedVersionId == version.id) "✓ " else "") + version.label + " · v" + version.versionNumber)
                        }
                    }
                }
                CvField("Job title", state.jobTitle, onJobTitleChange)
                CvField("Company", state.companyName, onCompanyChange)
                CvField("Full job description", state.jobDescription, onJobDescriptionChange, multiline = true)
                Button(
                    onClick = onTailorCv,
                    enabled = !state.working && state.selectedVersionId != null && state.jobDescription.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (state.working) "Tailoring…" else "Tailor CV to this role") }
                GeneratedCvResult(state)
                if (state.result?.action == "tailor_cv" && state.result.cvContent != null) {
                    CvField("Version name", state.versionLabel, onLabelChange)
                    Button(onClick = onSaveVersion, enabled = !state.working, modifier = Modifier.fillMaxWidth()) { Text("Save tailored version") }
                    OutlinedButton(onClick = { onNavigate("cv_compare") }, modifier = Modifier.fillMaxWidth()) { Text("Review original vs tailored") }
                }
            }
            "cv_compare" -> {
                Text("Review CV changes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Review the AI's change summary before saving or using the tailored version.")
                val changes = state.result?.changes.orEmpty()
                if (changes.isEmpty()) Text("Generate a tailored CV to see the section-by-section comparison.")
                changes.forEach { change ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(change.section, fontWeight = FontWeight.SemiBold)
                            Text("Before: " + change.before, style = MaterialTheme.typography.bodySmall)
                            Text("After: " + change.after, style = MaterialTheme.typography.bodySmall)
                            Text(change.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Button(onClick = { onNavigate("cv_tailor") }, modifier = Modifier.fillMaxWidth()) { Text("Back to tailoring") }
            }
            "cover_letter" -> {
                Text("Cover letter creator", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Generate an editable draft for a specific role. Nothing is sent automatically.")
                CvField("Job title", state.jobTitle, onJobTitleChange)
                CvField("Company", state.companyName, onCompanyChange)
                CvField("Full job description", state.jobDescription, onJobDescriptionChange, multiline = true)
                Button(
                    onClick = onGenerateLetter,
                    enabled = !state.working && state.jobDescription.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (state.working) "Writing draft…" else "Generate cover letter") }
                state.coverLetter?.let { letter ->
                    CvField("Subject", letter.subject, onLetterSubjectChange)
                    CvField("Editable draft", letter.body, onLetterBodyChange, multiline = true)
                    Button(onClick = onSaveLetter, enabled = !state.working && letter.body.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text("Save draft to documents")
                    }
                    Text("You can save this as a standalone draft or link it to a CV version. Nothing is sent automatically.", style = MaterialTheme.typography.labelSmall)
                }
            }
            "cv_editor" -> {
                Text("CV editor", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Edit the structured CV content. Saving creates a new immutable version; your earlier versions remain available.")
                state.versions.forEach { version ->
                    OutlinedButton(onClick = { onSelectVersion(version.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text((if (version.id == state.selectedVersionId) "Selected · " else "") + version.label + " · v" + version.versionNumber)
                    }
                }
                CvStructuredEditor(
                    contentText = state.editorContent,
                    onContentChange = onEditorContentChange
                )
                Button(onClick = onSaveEditedVersion, enabled = !state.working && state.selectedVersionId != null, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.working) "Saving…" else "Save as new CV version")
                }
                Text("Export the selected saved version. Files are generated on-device and do not require cloud storage.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onExportPdf, enabled = !state.working && state.selectedVersionId != null, modifier = Modifier.weight(1f)) {
                        Text("Export PDF")
                    }
                    OutlinedButton(onClick = onExportDocx, enabled = !state.working && state.selectedVersionId != null, modifier = Modifier.weight(1f)) {
                        Text("Export DOCX")
                    }
                }
            }
            "cv_preview" -> {
                Text("CV preview", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Template: $selectedTemplate")
                val content = state.result?.cvContent
                    ?: state.versions.firstOrNull { it.id == state.selectedVersionId }?.content
                if (content == null) Text("Generate or select a CV version to preview it.")
                else Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Curriculum Vitae", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        CvDocumentExporter().formatContent("", content).forEach { line ->
                            Text(
                                line.text,
                                style = if (line.heading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                                fontWeight = if (line.heading) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
                OutlinedButton(onClick = { onNavigate("cv_editor") }, modifier = Modifier.fillMaxWidth()) { Text("Open CV editor") }
            }
            "documents" -> {
                Text("Saved documents", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Your private cover letters and application drafts.")
                if (state.savedDrafts.isEmpty() && !state.loading) {
                    Text("No saved application documents yet. Generate a cover letter or save a draft from an opportunity.")
                }
                state.savedDrafts.forEach { draft ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(draft.subject.ifBlank { draft.draftType.replace('_', ' ').replaceFirstChar { it.uppercase() } },
                                fontWeight = FontWeight.SemiBold)
                            Text(draft.draftType.replace('_', ' ').replaceFirstChar { it.uppercase() } + " · " + draft.status,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(draft.body, style = MaterialTheme.typography.bodySmall, maxLines = 5)
                            draft.updatedAt?.let { Text("Updated: $it", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
                Button(onClick = { onNavigate("applications") }, modifier = Modifier.fillMaxWidth()) { Text("Open application tracker") }
            }
            else -> {
                Text("My CVs", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Manage your master CV, tailored versions and supporting application documents.")
                if (state.loading) CircularProgressIndicator()
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (state.documents.isEmpty() && !state.loading) {
                    Text("No CVs saved yet. Create your first CV to get started.")
                }
                state.documents.forEach { document ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(document.title, fontWeight = FontWeight.SemiBold)
                            Text(if (document.isMaster) "Master CV" else "CV document", style = MaterialTheme.typography.labelSmall)
                            Text("Status: " + document.status, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = { onSelectDocument(document.id); onNavigate("cv_editor") }) { Text("Open CV") }
                        }
                    }
                }
                Button(onClick = { onNavigate("cv_create") }, modifier = Modifier.fillMaxWidth()) { Text("Create a CV") }
                OutlinedButton(onClick = { onNavigate("cv_import") }, modifier = Modifier.fillMaxWidth()) { Text("Import an existing CV (PDF or DOCX)") }
                OutlinedButton(onClick = { onNavigate("cv_templates") }, modifier = Modifier.fillMaxWidth()) { Text("Browse CV templates") }
                OutlinedButton(onClick = { onNavigate("cv_tailor") }, modifier = Modifier.fillMaxWidth()) { Text("Tailor CV to a job") }
                OutlinedButton(onClick = { onNavigate("cover_letter") }, modifier = Modifier.fillMaxWidth()) { Text("Create a cover letter") }
                OutlinedButton(onClick = { onNavigate("documents") }, modifier = Modifier.fillMaxWidth()) { Text("Saved documents") }
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    }
}

@Composable
private fun CvStructuredEditor(
    contentText: String,
    onContentChange: (String) -> Unit
) {
    val content = CvStructuredContentEditor.parse(contentText)
    if (content == null) {
        Text("This CV version could not be read. Select another version or refresh the workspace.", color = MaterialTheme.colorScheme.error)
        return
    }

    Text("Personal details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    listOf(
        "name" to "Full name",
        "email" to "Email",
        "phone" to "Phone",
        "location" to "Location",
        "links" to "Portfolio or professional links"
    ).forEach { (key, label) ->
        CvField(
            label = label,
            value = CvStructuredContentEditor.displayValue((content["personal"] as? JsonObject)?.get(key)),
            onChange = { value -> onContentChange(CvStructuredContentEditor.updatePersonalField(content, key, value).toString()) }
        )
    }

    Divider()
    Text("Professional summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    CvField(
        "Professional summary",
        CvStructuredContentEditor.displayValue(content["summary"]),
        { value -> onContentChange(CvStructuredContentEditor.updateScalar(content, "summary", value).toString()) },
        multiline = true
    )

    listOf("skills" to "Skills", "languages" to "Languages", "achievements" to "Achievements").forEach { (key, label) ->
        Divider()
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val values = content[key] as? JsonArray ?: JsonArray(emptyList())
        if (values.none { it is JsonObject }) {
            CvField(
                "$label (one item per line)",
                CvStructuredContentEditor.displayValue(values),
                { value -> onContentChange(CvStructuredContentEditor.updatePrimitiveArray(content, key, value).toString()) },
                multiline = true
            )
        } else {
            values.forEachIndexed { index, item ->
                if (item is JsonObject) {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("$label ${index + 1}", fontWeight = FontWeight.SemiBold)
                            item.forEach { (field, fieldValue) ->
                                if (fieldValue is JsonPrimitive || fieldValue is JsonArray) {
                                    CvField(
                                        field.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                        CvStructuredContentEditor.displayValue(fieldValue),
                                        { updated ->
                                            onContentChange(CvStructuredContentEditor.updateObjectField(content, key, index, field, updated).toString())
                                        },
                                        multiline = field in setOf("details", "description")
                                    )
                                }
                            }
                            TextButton(onClick = {
                                onContentChange(CvStructuredContentEditor.removeObject(content, key, index).toString())
                            }) { Text("Remove entry") }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = { onContentChange(CvStructuredContentEditor.addObject(content, key).toString()) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Add $label entry") }
        }
    }

    listOf(
        "experience" to "Work experience",
        "education" to "Education",
        "projects" to "Projects",
        "certifications" to "Certifications"
    ).forEach { (section, label) ->
        Divider()
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val entries = content[section] as? JsonArray ?: JsonArray(emptyList())
        if (entries.any { it is JsonObject }) {
            entries.forEachIndexed { index, item ->
                if (item is JsonObject) {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("$label ${index + 1}", fontWeight = FontWeight.SemiBold)
                            item.forEach { (key, value) ->
                                if (value is JsonPrimitive || value is JsonArray) {
                                    CvField(
                                        key.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                        CvStructuredContentEditor.displayValue(value),
                                        { updated ->
                                            onContentChange(CvStructuredContentEditor.updateObjectField(content, section, index, key, updated).toString())
                                        },
                                        multiline = key in setOf("description", "details", "highlights", "responsibilities", "technologies")
                                    )
                                }
                            }
                            TextButton(onClick = { onContentChange(CvStructuredContentEditor.removeObject(content, section, index).toString()) }) {
                                Text("Remove entry")
                            }
                        }
                    }
                }
            }
        } else if (entries.isNotEmpty()) {
            CvField(
                "$label (one item per line)",
                CvStructuredContentEditor.displayValue(entries),
                { updated -> onContentChange(CvStructuredContentEditor.updatePrimitiveArray(content, section, updated).toString()) },
                multiline = true
            )
        }
        OutlinedButton(
            onClick = { onContentChange(CvStructuredContentEditor.addObject(content, section).toString()) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Add $label entry") }
    }
}

@Composable
private fun GeneratedCvResult(state: CvWorkspaceUiState) {
    state.result?.let { result ->
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("AI draft ready for review", fontWeight = FontWeight.SemiBold)
                Text(result.summary, style = MaterialTheme.typography.bodySmall)
                if (result.questions.isNotEmpty()) Text("Questions to complete: " + result.questions.joinToString(" · "))
                if (result.matchedKeywords.isNotEmpty()) Text("Matched keywords: " + result.matchedKeywords.joinToString(", "))
                if (result.missingRequirements.isNotEmpty()) Text("Missing requirements: " + result.missingRequirements.joinToString(", "))
                Text("Provider: " + result.provider + " · Model: " + result.model, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (state.working) CircularProgressIndicator()
}

@Composable
private fun CvField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    multiline: Boolean = false,
    readOnly: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        readOnly = readOnly,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth().then(if (multiline) Modifier.heightIn(min = 120.dp) else Modifier),
        minLines = if (multiline) 3 else 1,
        maxLines = if (multiline) 8 else 1
    )
}
