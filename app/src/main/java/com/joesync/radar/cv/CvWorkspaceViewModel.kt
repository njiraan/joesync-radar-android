package com.joesync.radar.cv

import android.content.Context
import android.net.Uri

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CvWorkspaceUiState(
    val loading: Boolean = false,
    val working: Boolean = false,
    val documents: List<CvDocument> = emptyList(),
    val savedDrafts: List<CvSavedDraft> = emptyList(),
    val selectedDocumentId: String? = null,
    val versions: List<CvVersion> = emptyList(),
    val selectedVersionId: String? = null,
    val editorContent: String = "",
    val cvTitle: String = "My master CV",
    val versionLabel: String = "Master CV",
    val notes: String = "",
    val jobTitle: String = "",
    val companyName: String = "",
    val jobDescription: String = "",
    val result: CvAssistantResult? = null,
    val coverLetter: CvAssistantCoverLetter? = null,
    val error: String? = null,
    val message: String? = null,
    val pendingExport: GeneratedCvExport? = null
)

class CvWorkspaceViewModel : ViewModel() {
    private val documents = CvRepository()
    private val assistant = CvAssistantRepository()
    private val _uiState = MutableStateFlow(CvWorkspaceUiState())
    val uiState = _uiState.asStateFlow()
    private var generation = 0L

    fun clearSession() {
        generation++
        _uiState.value = CvWorkspaceUiState()
    }

    fun load() {
        val request = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(loading = true, error = null)
            try {
                val rows = withContext(Dispatchers.IO) { documents.loadDocuments() }
                val drafts = withContext(Dispatchers.IO) { documents.loadSavedDrafts() }
                if (request == generation) {
                    val selectedId = _uiState.value.selectedDocumentId?.takeIf { id -> rows.any { it.id == id } }
                        ?: rows.firstOrNull { it.isMaster }?.id
                        ?: rows.firstOrNull()?.id
                    _uiState.value = _uiState.value.copy(
                        loading = false,
                        documents = rows,
                        savedDrafts = drafts,
                        selectedDocumentId = selectedId
                    )
                    selectedId?.let(::selectDocument)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = e.message ?: "Could not load your CV workspace. Please retry."
                )
            }
        }
    }

    fun updateTitle(value: String) { _uiState.value = _uiState.value.copy(cvTitle = value, error = null) }
    fun updateVersionLabel(value: String) { _uiState.value = _uiState.value.copy(versionLabel = value, error = null) }
    fun updateNotes(value: String) { _uiState.value = _uiState.value.copy(notes = value, error = null) }
    fun updateJobTitle(value: String) { _uiState.value = _uiState.value.copy(jobTitle = value, error = null) }
    fun updateCompany(value: String) { _uiState.value = _uiState.value.copy(companyName = value, error = null) }
    fun updateJobDescription(value: String) { _uiState.value = _uiState.value.copy(jobDescription = value, error = null) }
    fun updateCoverLetterSubject(value: String) {
        _uiState.value.coverLetter?.let { letter ->
            _uiState.value = _uiState.value.copy(coverLetter = letter.copy(subject = value), error = null)
        }
    }
    fun updateCoverLetterBody(value: String) {
        _uiState.value.coverLetter?.let { letter ->
            _uiState.value = _uiState.value.copy(coverLetter = letter.copy(body = value), error = null)
        }
    }

    fun selectDocument(id: String) {
        val request = generation
        _uiState.value = _uiState.value.copy(selectedDocumentId = id, selectedVersionId = null, error = null)
        viewModelScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) { documents.loadVersions(id) }
                if (request == generation) {
                    val selected = rows.firstOrNull()
                    _uiState.value = _uiState.value.copy(
                        versions = rows,
                        selectedVersionId = selected?.id,
                        editorContent = selected?.content?.toString().orEmpty()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    error = e.message ?: "Could not load CV versions."
                )
            }
        }
    }

    fun selectVersion(id: String) {
        val version = _uiState.value.versions.firstOrNull { it.id == id }
        _uiState.value = _uiState.value.copy(
            selectedVersionId = id,
            editorContent = version?.content?.toString().orEmpty()
        )
    }

    fun updateEditorContent(value: String) {
        _uiState.value = _uiState.value.copy(editorContent = value, error = null)
    }

    fun saveEditedVersion() {
        val snapshot = _uiState.value
        val documentId = snapshot.selectedDocumentId
        val version = snapshot.versions.firstOrNull { it.id == snapshot.selectedVersionId }
        if (documentId.isNullOrBlank() || version == null) {
            _uiState.value = snapshot.copy(error = "Choose a saved CV version before editing.")
            return
        }
        val content = CvStructuredContentEditor.parse(snapshot.editorContent)
            ?: run {
                _uiState.value = snapshot.copy(error = "Review the CV fields before saving; the content is invalid.")
                return
            }
        val request = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(working = true, error = null, message = null)
            try {
                withContext(Dispatchers.IO) {
                    documents.saveVersion(
                        documentId = documentId,
                        label = "Edited version",
                        content = content,
                        isTailored = version.isTailored,
                        tailoringSummary = version.tailoringSummary,
                        savedJobId = version.savedJobId,
                        includesCvPhoto = version.includesCvPhoto
                    )
                }
                if (request == generation) {
                    _uiState.value = _uiState.value.copy(
                        working = false,
                        message = "Your edits were saved as a new immutable CV version."
                    )
                    load()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    error = error.message ?: "Could not save the edited CV."
                )
            }
        }
    }

    fun prepareExport(format: CvExportFormat) {
        val snapshot = _uiState.value
        val version = snapshot.versions.firstOrNull { it.id == snapshot.selectedVersionId }
        if (version == null) {
            _uiState.value = snapshot.copy(error = "Select a saved CV version before exporting.")
            return
        }
        val documentTitle = snapshot.documents.firstOrNull { it.id == version.documentId }?.title.orEmpty()
        val candidateName = version.content["personal"]?.let { personal ->
            (personal as? kotlinx.serialization.json.JsonObject)?.get("name")
                ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
        }.orEmpty().ifBlank { documentTitle }
        val request = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(working = true, error = null, message = null, pendingExport = null)
            try {
                val export = CvExportService().generateForDevice(version, candidateName, format)
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    pendingExport = export,
                    message = "Your ${format.extension.uppercase()} is ready. Choose where to save it on this device."
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    error = error.message ?: "Could not generate the CV export."
                )
            }
        }
    }

    fun savePendingExport(context: Context, destination: Uri) {
        val export = _uiState.value.pendingExport ?: return
        val request = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(working = true, error = null)
            try {
                CvExportService().saveToDevice(context, destination, export)
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    pendingExport = null,
                    message = "${export.fileName} saved on this device."
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    error = error.message ?: "Could not save the CV export."
                )
            }
        }
    }

    fun cancelPendingExport() {
        _uiState.value = _uiState.value.copy(pendingExport = null)
    }

    fun importSource(context: Context, uri: Uri) {
        val request = generation
        val title = _uiState.value.cvTitle
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(working = true, error = null, message = null)
            try {
                val imported = withContext(Dispatchers.IO) {
                    CvSourceImportService().import(context, uri, title)
                }
                if (request == generation) {
                    _uiState.value = _uiState.value.copy(
                        working = false,
                        selectedDocumentId = imported.documentId,
                        selectedVersionId = imported.versionId,
                        result = imported.assistantResult,
                        message = "Your original CV is stored privately and an editable version has been created."
                    )
                    load()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    error = e.message ?: "Could not import this CV."
                )
            }
        }
    }

    fun generateCv() = runAssistant {
        assistant.createCv(_uiState.value.notes)
    }

    fun tailorCv() {
        val snapshot = _uiState.value
        val versionId = snapshot.selectedVersionId
        if (versionId.isNullOrBlank()) {
            _uiState.value = snapshot.copy(error = "Choose a saved CV version before tailoring.")
            return
        }
        runAssistant {
            assistant.tailorCv(
                cvVersionId = versionId,
                jobTitle = snapshot.jobTitle,
                companyName = snapshot.companyName,
                jobDescription = snapshot.jobDescription
            )
        }
    }

    fun generateCoverLetter() {
        val snapshot = _uiState.value
        runAssistant {
            assistant.createCoverLetter(
                cvVersionId = snapshot.selectedVersionId,
                jobTitle = snapshot.jobTitle,
                companyName = snapshot.companyName,
                jobDescription = snapshot.jobDescription
            )
        }
    }

    fun saveGeneratedVersion() {
        val snapshot = _uiState.value
        val content = snapshot.result?.cvContent
        if (content == null) {
            _uiState.value = snapshot.copy(error = "Generate or tailor a CV before saving.")
            return
        }
        val request = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(working = true, error = null, message = null)
            try {
                val documentId = withContext(Dispatchers.IO) {
                    val existing = snapshot.selectedDocumentId
                    val id = existing ?: documents.createDocument(snapshot.cvTitle)
                    documents.saveVersion(
                        documentId = id,
                        label = snapshot.versionLabel,
                        content = content,
                        isTailored = snapshot.result?.action == "tailor_cv"
                    )
                    id
                }
                if (request == generation) {
                    _uiState.value = _uiState.value.copy(
                        working = false,
                        selectedDocumentId = documentId,
                        message = "CV version saved to your private workspace."
                    )
                    load()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    error = e.message ?: "Could not save this CV version."
                )
            }
        }
    }

    fun saveCoverLetter() {
        val letter = _uiState.value.coverLetter
        if (letter == null) {
            _uiState.value = _uiState.value.copy(error = "Generate a cover letter before saving.")
            return
        }
        val request = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(working = true, error = null, message = null)
            try {
                withContext(Dispatchers.IO) {
                    assistant.saveCoverLetterDraft(
                        coverLetter = letter,
                        cvVersionId = _uiState.value.selectedVersionId
                    )
                }
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    message = "Cover-letter draft saved. It has not been sent."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    error = e.message ?: "Could not save the cover-letter draft."
                )
            }
        }
    }

    private fun runAssistant(block: suspend () -> CvAssistantResult) {
        val request = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(working = true, error = null, message = null)
            try {
                val result = withContext(Dispatchers.IO) { block() }
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    result = result,
                    coverLetter = result.coverLetter,
                    message = result.summary.ifBlank { "Draft generated. Review it before saving." }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == generation) _uiState.value = _uiState.value.copy(
                    working = false,
                    error = e.message ?: "The CV assistant could not complete that request."
                )
            }
        }
    }
}
