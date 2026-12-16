package com.joesync.radar.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.chat.SavedJobOpportunity
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant

internal val APPLICATION_DRAFT_TYPES = linkedMapOf(
    "cover_letter" to "Cover letter",
    "application_email" to "Application email",
    "follow_up" to "Follow-up message"
)

data class ApplicationDraft(
    val id: String,
    val draftType: String,
    val subject: String,
    val body: String,
    val version: Int,
    val status: String,
    val updatedAt: String
)

private class ApplicationDraftRepository {
    suspend fun load(saved: SavedJobOpportunity): List<ApplicationDraft> {
        val job = saved.opportunity
        return SupabaseClientProvider.client.from("job_application_drafts").select {
            filter {
                eq("saved_job_id", saved.savedJobId)
                eq("workspace_id", job.workspaceId)
                eq("user_id", job.userId)
            }
            order("updated_at", Order.DESCENDING)
            limit(50)
        }.decodeList<JsonObject>().mapNotNull(JsonObject::toApplicationDraftOrNull)
    }

    suspend fun save(
        saved: SavedJobOpportunity,
        draftId: String?,
        draftType: String,
        subject: String,
        body: String
    ) {
        require(draftType in APPLICATION_DRAFT_TYPES) { "Unsupported application draft type." }
        require(body.isNotBlank()) { "Write some draft content before saving." }
        require(body.length <= 30000) { "Draft content must be 30,000 characters or fewer." }
        require(subject.length <= 300) { "Subject must be 300 characters or fewer." }
        val job = saved.opportunity
        val client = SupabaseClientProvider.client
        if (draftId == null) {
            client.from("job_application_drafts").insert(buildJsonObject {
                put("workspace_id", job.workspaceId)
                put("user_id", job.userId)
                put("saved_job_id", saved.savedJobId)
                put("draft_type", draftType)
                put("subject", subject.trim())
                put("body", body.trim())
                put("version", 1)
                put("status", "draft")
                put("generated_by", "user")
            })
        } else {
            val existing = client.from("job_application_drafts").select {
                filter {
                    eq("id", draftId)
                    eq("saved_job_id", saved.savedJobId)
                    eq("workspace_id", job.workspaceId)
                    eq("user_id", job.userId)
                }
                limit(1)
            }.decodeList<JsonObject>().firstOrNull()
                ?: throw IllegalArgumentException("Draft not found in this workspace.")
            val currentVersion = existing["version"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: throw IllegalArgumentException("This draft has an invalid version. Refresh and try again.")
            val updatedRows = client.from("job_application_drafts").update({
                set("draft_type", draftType)
                set("subject", subject.trim())
                set("body", body.trim())
                set("version", currentVersion + 1)
                set("status", "draft")
                set("updated_at", Instant.now().toString())
            }) {
                select()
                filter {
                    eq("id", draftId)
                    eq("saved_job_id", saved.savedJobId)
                    eq("workspace_id", job.workspaceId)
                    eq("user_id", job.userId)
                    eq("version", currentVersion)
                }
            }.decodeList<JsonObject>()
            if (updatedRows.isEmpty()) {
                throw IllegalArgumentException(
                    "This draft was changed elsewhere. Refresh the drafts and apply your edit again."
                )
            }
        }
    }
}

internal fun JsonObject.toApplicationDraftOrNull(): ApplicationDraft? {
    fun value(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    val id = value("id")?.takeIf(String::isNotBlank) ?: return null
    val type = value("draft_type")?.takeIf { it in APPLICATION_DRAFT_TYPES } ?: return null
    val body = value("body") ?: return null
    return ApplicationDraft(
        id = id,
        draftType = type,
        subject = value("subject").orEmpty(),
        body = body,
        version = value("version")?.toIntOrNull() ?: 1,
        status = value("status") ?: "draft",
        updatedAt = value("updated_at").orEmpty()
    )
}

data class ApplicationDraftsUiState(
    val drafts: List<ApplicationDraft> = emptyList(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val savingSavedJobId: String? = null,
    val error: String? = null
)

class ApplicationDraftsViewModel : ViewModel() {
    private val repository = ApplicationDraftRepository()
    private val _uiState = MutableStateFlow(ApplicationDraftsUiState())
    val uiState = _uiState.asStateFlow()
    private var activeSavedJobId: String? = null
    private var loadGeneration = 0

    fun clearSession() {
        loadGeneration += 1
        activeSavedJobId = null
        _uiState.value = ApplicationDraftsUiState()
    }

    fun load(saved: SavedJobOpportunity) {
        val requestedJobId = saved.savedJobId
        val requestGeneration = ++loadGeneration
        val switchedJob = activeSavedJobId != requestedJobId
        activeSavedJobId = requestedJobId
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                drafts = if (switchedJob) emptyList() else _uiState.value.drafts,
                isLoading = true,
                isSaving = if (switchedJob) false else _uiState.value.isSaving,
                savingSavedJobId = if (switchedJob) null else _uiState.value.savingSavedJobId,
                error = null
            )
            try {
                val drafts = withContext(Dispatchers.IO) { repository.load(saved) }
                if (activeSavedJobId == requestedJobId && loadGeneration == requestGeneration) {
                    _uiState.value = _uiState.value.copy(drafts = drafts, isLoading = false)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (activeSavedJobId == requestedJobId && loadGeneration == requestGeneration) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "Application drafts could not be loaded. Check your connection and retry."
                    )
                }
            }
        }
    }

    fun save(
        saved: SavedJobOpportunity,
        draftId: String?,
        draftType: String,
        subject: String,
        body: String
    ) {
        val requestedJobId = saved.savedJobId
        if (_uiState.value.isSaving || activeSavedJobId != requestedJobId) return
        val requestGeneration = loadGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, savingSavedJobId = requestedJobId, error = null)
            try {
                withContext(Dispatchers.IO) { repository.save(saved, draftId, draftType, subject, body) }
                val drafts = withContext(Dispatchers.IO) { repository.load(saved) }
                if (activeSavedJobId == requestedJobId && loadGeneration == requestGeneration) {
                    _uiState.value = _uiState.value.copy(
                        drafts = drafts,
                        isSaving = false,
                        savingSavedJobId = null
                    )
                }
            } catch (error: CancellationException) {
                if (activeSavedJobId == requestedJobId && loadGeneration == requestGeneration) {
                    _uiState.value = _uiState.value.copy(isSaving = false, savingSavedJobId = null)
                }
                throw error
            } catch (error: IllegalArgumentException) {
                if (activeSavedJobId == requestedJobId && loadGeneration == requestGeneration) {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        savingSavedJobId = null,
                        error = error.message
                    )
                }
            } catch (_: Exception) {
                if (activeSavedJobId == requestedJobId && loadGeneration == requestGeneration) {
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        savingSavedJobId = null,
                        error = "Your draft could not be saved. Your existing draft has been kept."
                    )
                }
            }
        }
    }
}

@Composable
fun ApplicationDraftsPanel(
    saved: SavedJobOpportunity,
    state: ApplicationDraftsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSave: (String?, String, String, String) -> Unit
) {
    var editorOpen by rememberSaveable(saved.savedJobId) { mutableStateOf(false) }
    var editingId by rememberSaveable(saved.savedJobId) { mutableStateOf<String?>(null) }
    var draftType by rememberSaveable(saved.savedJobId) { mutableStateOf("application_email") }
    var subject by rememberSaveable(saved.savedJobId) { mutableStateOf("") }
    var body by rememberSaveable(saved.savedJobId) { mutableStateOf("") }
    var typeMenuOpen by rememberSaveable(saved.savedJobId) { mutableStateOf(false) }
    var saveWasInProgress by rememberSaveable(saved.savedJobId) { mutableStateOf(false) }

    LaunchedEffect(state.isSaving, state.savingSavedJobId, state.error, saved.savedJobId) {
        if (state.isSaving && state.savingSavedJobId == saved.savedJobId) {
            saveWasInProgress = true
        } else if (saveWasInProgress) {
            if (state.error == null) {
                editorOpen = false
                editingId = null
                subject = ""
                body = ""
            }
            saveWasInProgress = false
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text("Back to saved jobs") }
            TextButton(onClick = onRefresh, enabled = !state.isLoading) { Text("Refresh") }
        }
        Text("Application drafts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "${saved.opportunity.title} · ${saved.opportunity.company}",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "Drafts are saved privately. Nothing is sent from this screen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        if (editorOpen) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(if (editingId == null) "New draft" else "Edit draft", fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(APPLICATION_DRAFT_TYPES[draftType] ?: "Draft type")
                        TextButton(onClick = { typeMenuOpen = true }) { Text("Change") }
                        DropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                            APPLICATION_DRAFT_TYPES.forEach { (key, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    draftType = key
                                    typeMenuOpen = false
                                })
                            }
                        }
                    }
                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Subject (optional)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Draft content") },
                        minLines = 5,
                        maxLines = 12
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSave(editingId, draftType, subject, body) },
                            enabled = !(state.isSaving && state.savingSavedJobId == saved.savedJobId) && body.isNotBlank()
                        ) { Text(if (state.isSaving && state.savingSavedJobId == saved.savedJobId) "Saving…" else "Save draft") }
                        TextButton(onClick = { editorOpen = false }) { Text("Cancel") }
                    }
                }
            }
        } else {
            Button(onClick = {
                editingId = null
                draftType = "application_email"
                subject = ""
                body = ""
                editorOpen = true
            }, modifier = Modifier.fillMaxWidth()) { Text("Create a draft") }
        }

        if (state.isLoading && state.drafts.isEmpty()) {
            CircularProgressIndicator()
        } else if (state.drafts.isEmpty() && !editorOpen) {
            Text("No drafts for this opportunity yet. Create a cover letter, application email or follow-up message.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(state.drafts, key = { it.id }) { draft ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(APPLICATION_DRAFT_TYPES[draft.draftType] ?: "Application draft", fontWeight = FontWeight.SemiBold)
                            if (draft.subject.isNotBlank()) Text(draft.subject, style = MaterialTheme.typography.bodyMedium)
                            Text(draft.body.take(240), style = MaterialTheme.typography.bodySmall)
                            Text("Version ${draft.version} · ${draft.status}", style = MaterialTheme.typography.labelSmall)
                            TextButton(onClick = {
                                editingId = draft.id
                                draftType = draft.draftType
                                subject = draft.subject
                                body = draft.body
                                editorOpen = true
                            }) { Text("Edit draft") }
                        }
                    }
                }
            }
        }
    }
}
