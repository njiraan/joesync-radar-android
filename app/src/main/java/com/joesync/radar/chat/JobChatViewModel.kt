package com.joesync.radar.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.ktor.client.call.body
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String
)

data class DiscoverySourcePreview(
    val actorRegistryId: String,
    val name: String,
    val platform: String,
    val readiness: String,
    val blockers: List<String>,
    val maxRunCostUsd: Double,
    val approvalCostUsd: Double,
    val plannedRunCount: Int,
    val countryScope: String,
    val firstPaidRunIsTest: Boolean,
    val selected: Boolean = false
)

data class JobChatUiState(
    val messages: List<ChatMessage> = listOf(
        ChatMessage(
            id = "welcome",
            role = "assistant",
            content = "Hi! I'm your JoeSync job-search assistant. Tell me what kind of work you're looking for, where you can work from, and anything important about your experience. I'll help turn that into a focused search."
        )
    ),
    val draft: String = "",
    val isSending: Boolean = false,
    val isLoadingHistory: Boolean = false,
    val isPreparing: Boolean = false,
    val isApproving: Boolean = false,
    val isExecuting: Boolean = false,
    val isCollecting: Boolean = false,
    val conversationId: String? = null,
    val searchSessionId: String? = null,
    val sources: List<DiscoverySourcePreview> = emptyList(),
    val approvalId: String? = null,
    val approvalExpiresAt: String? = null,
    val approvedTotalCapUsd: Double? = null,
    val executionStarted: Boolean = false,
    val runStatusSummary: String? = null,
    val resultsFound: Int? = null,
    val opportunities: List<JobOpportunity> = emptyList(),
    val savedJobIds: Map<String, String> = emptyMap(),
    val busyOpportunityIds: Set<String> = emptySet(),
    val searchStatus: String? = null,
    val assistantIntent: String? = null,
    val error: String? = null,
    val status: String? = null
) {
    val selectedSources: List<DiscoverySourcePreview>
        get() = sources.filter { it.selected && it.readiness == "ready_for_explicit_approval" }

    val selectedMaximumSpendUsd: Double
        get() = selectedSources.sumOf { it.approvalCostUsd }
}

class JobChatViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(JobChatUiState())
    val uiState = _uiState.asStateFlow()
    private val conversationRepository = JobConversationRepository()
    private val opportunityRepository = JobOpportunityRepository()
    private var historyLoadAttempted = false
    private var historyLoadJob: Job? = null
    private var sessionGeneration = 0L

    fun loadLatestConversation(force: Boolean = false) {
        if (historyLoadAttempted && !force) return
        historyLoadAttempted = true
        val generation = sessionGeneration
        historyLoadJob?.cancel()
        historyLoadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingHistory = true, error = null)
            try {
                val conversation = withContext(Dispatchers.IO) {
                    conversationRepository.loadLatestConversation()
                }
                if (generation != sessionGeneration) return@launch
                _uiState.value = if (conversation == null) {
                    JobChatUiState(isLoadingHistory = false)
                } else {
                    JobChatUiState(
                        messages = conversation.messages.ifEmpty {
                            JobChatUiState().messages
                        },
                        conversationId = conversation.id,
                        searchSessionId = conversation.searchSessionId,
                        searchStatus = conversation.searchStatus,
                        resultsFound = conversation.resultsFound,
                        status = conversation.searchSessionId?.let {
                            "Restored your latest search session. Loading its saved opportunities…"
                        },
                        isLoadingHistory = false
                    )
                }

                // Restore persisted listing cards when the app is reopened. This read is
                // independent of AI credentials and never starts or charges an actor run.
                conversation?.searchSessionId?.let { searchSessionId ->
                    runCatching {
                        withContext(Dispatchers.IO) {
                            opportunityRepository.loadForSearchSession(searchSessionId)
                        }
                    }.onSuccess { opportunities ->
                        if (generation == sessionGeneration) {
                            _uiState.value = _uiState.value.copy(
                                opportunities = opportunities,
                                status = "Restored your latest search and ${opportunities.size} persisted opportunity(ies)."
                            )
                        }
                    }.onFailure {
                        if (generation == sessionGeneration) {
                            _uiState.value = _uiState.value.copy(
                                status = "Search restored. Persisted opportunities could not be loaded; check your signed-in session and listing access."
                            )
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                historyLoadAttempted = false
                _uiState.value = _uiState.value.copy(
                    isLoadingHistory = false,
                    error = "I couldn't restore your previous conversation. Check your connection and retry."
                )
            }
        }
    }

    fun clearSession() {
        sessionGeneration += 1
        historyLoadJob?.cancel()
        historyLoadJob = null
        historyLoadAttempted = false
        _uiState.value = JobChatUiState()
    }

    fun updateDraft(value: String) {
        _uiState.value = _uiState.value.copy(draft = value, error = null)
    }

    fun saveOpportunity(opportunity: JobOpportunity) {
        if (opportunity.id in _uiState.value.busyOpportunityIds || _uiState.value.savedJobIds.containsKey(opportunity.id)) return
        val generation = sessionGeneration
        _uiState.value = _uiState.value.copy(busyOpportunityIds = _uiState.value.busyOpportunityIds + opportunity.id, error = null)
        viewModelScope.launch {
            try {
                val savedId = withContext(Dispatchers.IO) { opportunityRepository.save(opportunity) }
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    busyOpportunityIds = _uiState.value.busyOpportunityIds - opportunity.id,
                    savedJobIds = _uiState.value.savedJobIds + (opportunity.id to savedId),
                    status = "Job saved to your application tracker."
                )
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    busyOpportunityIds = _uiState.value.busyOpportunityIds - opportunity.id,
                    error = "Could not save this job. Check your connection and retry."
                )
            }
        }
    }

    fun rejectOpportunity(opportunity: JobOpportunity) {
        if (opportunity.id in _uiState.value.busyOpportunityIds) return
        val generation = sessionGeneration
        _uiState.value = _uiState.value.copy(busyOpportunityIds = _uiState.value.busyOpportunityIds + opportunity.id, error = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { opportunityRepository.reject(opportunity) }
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    busyOpportunityIds = _uiState.value.busyOpportunityIds - opportunity.id,
                    opportunities = _uiState.value.opportunities.filterNot { it.id == opportunity.id },
                    status = "Feedback recorded; listing removed from this view."
                )
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    busyOpportunityIds = _uiState.value.busyOpportunityIds - opportunity.id,
                    error = "Could not save your feedback. The listing remains available."
                )
            }
        }
    }

    fun updateOpportunityStage(opportunity: JobOpportunity, stage: String) {
        val savedId = _uiState.value.savedJobIds[opportunity.id] ?: return
        if (!isValidSavedJobStage(stage) || opportunity.id in _uiState.value.busyOpportunityIds) return
        val generation = sessionGeneration
        _uiState.value = _uiState.value.copy(busyOpportunityIds = _uiState.value.busyOpportunityIds + opportunity.id, error = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    opportunityRepository.updateStage(savedId, opportunity.workspaceId, opportunity.userId, stage)
                }
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    busyOpportunityIds = _uiState.value.busyOpportunityIds - opportunity.id,
                    status = "Application stage updated to " + stage.replace('_', ' ') + "."
                )
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    busyOpportunityIds = _uiState.value.busyOpportunityIds - opportunity.id,
                    error = "Could not update the application stage. Retry the action."
                )
            }
        }
    }


    fun toggleSourceSelection(actorRegistryId: String, selected: Boolean) {
        val current = _uiState.value
        if (current.approvalId != null || current.executionStarted) return
        _uiState.value = current.copy(
            sources = current.sources.map {
                if (it.actorRegistryId == actorRegistryId && it.readiness == "ready_for_explicit_approval") {
                    it.copy(selected = selected)
                } else it
            },
            error = null
        )
    }

    fun sendMessage(suggestedMessage: String? = null) {
        val current = _uiState.value
        val message = (suggestedMessage ?: current.draft).trim()
        if (message.isBlank() || current.isSending || current.isPreparing ||
            current.isApproving || current.isExecuting || current.isCollecting) return

        _uiState.value = current.copy(
            messages = current.messages + ChatMessage(
                id = "local-${System.nanoTime()}",
                role = "user",
                content = message
            ),
            draft = "",
            isSending = true,
            error = null,
            status = null,
            sources = emptyList(),
            approvalId = null,
            approvalExpiresAt = null,
            approvedTotalCapUsd = null,
            executionStarted = false,
            runStatusSummary = null,
            resultsFound = null,
            searchStatus = null
        )

        val generation = sessionGeneration
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    SupabaseClientProvider.client.functions.invoke(
                        function = "job-assistant",
                        body = buildJsonObject {
                            put("message", message)
                            current.conversationId?.let { put("conversation_id", it) }
                        }
                    ).body<JsonObject>()
                }

                if (generation != sessionGeneration) return@launch
                val sessionId = result.string("search_session_id")
                val searchReady = result.boolean("search_ready")
                _uiState.value = _uiState.value.copy(
                    messages = _uiState.value.messages + ChatMessage(
                        id = result.string("message_id") ?: "assistant-${System.nanoTime()}",
                        role = "assistant",
                        content = result.string("assistant_message")
                            ?: "I couldn't read the assistant response. Please try again."
                    ),
                    conversationId = result.string("conversation_id") ?: current.conversationId,
                    searchSessionId = sessionId ?: current.searchSessionId,
                    assistantIntent = result.string("intent"),
                    isSending = false,
                    status = when {
                        searchReady && !sessionId.isNullOrBlank() -> "Your search brief is ready. Validating live discovery sources…"
                        searchReady -> "The assistant prepared a search brief, but the backend did not return a search session. Please try again."
                        else -> null
                    },
                    error = result.string("search_session_error")?.let { "The search brief could not be saved: $it" }
                )

                if (searchReady && !sessionId.isNullOrBlank()) {
                    validateSources(sessionId, generation)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != sessionGeneration) return@launch
                // The Edge Function saves the user message before contacting the AI provider.
                // Recover the server-created conversation ID if the provider call fails.
                val recovered = runCatching {
                    withContext(Dispatchers.IO) {
                        conversationRepository.loadLatestConversation()
                    }
                }.getOrNull()
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    messages = recovered?.messages?.takeIf { it.isNotEmpty() } ?: _uiState.value.messages,
                    conversationId = recovered?.id ?: current.conversationId,
                    isSending = false,
                    error = "I couldn't reach the job assistant. Your message may have been saved; retry safely."
                )
            }
        }
    }

    private suspend fun validateSources(sessionId: String, generation: Long) {
        _uiState.value = _uiState.value.copy(isPreparing = true, error = null)
        try {
            val response = withContext(Dispatchers.IO) {
                SupabaseClientProvider.client.functions.invoke(
                    function = "job-execution",
                    body = buildJsonObject {
                        put("mode", "validate")
                        put("search_session_id", sessionId)
                    }
                ).body<JsonObject>()
            }

            if (generation != sessionGeneration) return
            val sources = response.array("sources").mapNotNull { element ->
                val row = element as? JsonObject ?: return@mapNotNull null
                val actorId = row.string("actor_registry_id") ?: return@mapNotNull null
                DiscoverySourcePreview(
                    actorRegistryId = actorId,
                    name = row.string("actor_name") ?: row.string("actor_id") ?: "Discovery source",
                    platform = row.string("platform") ?: "Other",
                    readiness = row.string("readiness") ?: "blocked",
                    blockers = row.array("blockers").mapNotNull { it.jsonPrimitive.contentOrNull },
                    maxRunCostUsd = row.double("max_run_cost_usd") ?: 0.0,
                    approvalCostUsd = row.double("approval_cost_if_selected_usd") ?: 0.0,
                    plannedRunCount = row.int("planned_run_count") ?: 1,
                    countryScope = row.string("country_scope") ?: "Country eligibility must be verified from the listing.",
                    firstPaidRunIsTest = row.boolean("first_paid_run_is_test")
                )
            }
            val ready = response.int("sources_ready_for_approval") ?: 0
            val blocked = response.int("sources_blocked") ?: 0
            val total = response.doublePath("approval_preview.total_cap_usd") ?: 0.0
            _uiState.value = _uiState.value.copy(
                isPreparing = false,
                sources = sources,
                status = "Live validation complete: $ready sources ready for approval, $blocked blocked. No paid searches have started. The maximum across all ready sources is ${total.money()} USD; selecting sources determines your actual approval cap."
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (generation != sessionGeneration) return
            _uiState.value = _uiState.value.copy(
                isPreparing = false,
                error = "Your search brief was saved, but live source validation failed. No paid searches have started."
            )
        }
    }

    fun approveSelectedSources() {
        val current = _uiState.value
        val selected = current.selectedSources
        val sessionId = current.searchSessionId
        if (selected.isEmpty() || sessionId.isNullOrBlank() ||
            current.isApproving || current.approvalId != null || current.executionStarted) return

        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isApproving = true, error = null)
            try {
                val total = selected.sumOf { it.approvalCostUsd }.round4()
                val response = withContext(Dispatchers.IO) {
                    SupabaseClientProvider.client.functions.invoke(
                        function = "job-execution",
                        body = buildJsonObject {
                            put("mode", "approve")
                            put("search_session_id", sessionId)
                            put("actor_registry_ids", buildJsonArray {
                                selected.forEach { add(JsonPrimitive(it.actorRegistryId)) }
                            })
                            put("approved_total_cap_usd", total)
                        }
                    ).body<JsonObject>()
                }
                if (generation != sessionGeneration) return@launch
                val approvalId = response.string("approval_id")
                    ?: throw IllegalStateException("Approval ID was not returned.")
                _uiState.value = _uiState.value.copy(
                    isApproving = false,
                    approvalId = approvalId,
                    approvalExpiresAt = response.string("expires_at"),
                    approvedTotalCapUsd = response.double("approved_total_cap_usd") ?: total,
                    status = "Cost approval recorded. No Apify actor has started. This approval expires in 15 minutes; execution is a separate action."
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isApproving = false,
                    error = "Cost approval could not be recorded. No paid search has started. Validate sources again and review the selected budget."
                )
            }
        }
    }

    fun executeApprovedSearch() {
        val current = _uiState.value
        val sessionId = current.searchSessionId
        val approvalId = current.approvalId
        if (sessionId.isNullOrBlank() || approvalId.isNullOrBlank() ||
            current.isExecuting || current.executionStarted) return

        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isExecuting = true, error = null)
            try {
                val response = withContext(Dispatchers.IO) {
                    SupabaseClientProvider.client.functions.invoke(
                        function = "job-execution",
                        body = buildJsonObject {
                            put("mode", "execute")
                            put("search_session_id", sessionId)
                            put("approval_id", approvalId)
                        }
                    ).body<JsonObject>()
                }
                if (generation != sessionGeneration) return@launch
                val started = response.boolean("execution_started")
                val runs = response.array("runs")
                val summary = runs.joinToString(" • ") { item ->
                    val row = item as? JsonObject
                    val status = row?.string("status") ?: "unknown"
                    val runId = row?.string("apify_run_id") ?: row?.string("id") ?: "run"
                    "$runId: $status"
                }.ifBlank { "No run records were returned." }
                _uiState.value = _uiState.value.copy(
                    isExecuting = false,
                    executionStarted = started,
                    runStatusSummary = summary,
                    status = if (started) {
                        "Paid discovery has been submitted within the approved cap. Refresh collection status to monitor results."
                    } else {
                        "The execution request returned without a confirmed Apify run. Review the run records before retrying; do not submit another approval blindly."
                    }
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isExecuting = false,
                    error = "Execution could not be confirmed. Check the run ledger before retrying to avoid duplicate charges."
                )
            }
        }
    }

    fun collectSearchResults() {
        val current = _uiState.value
        val sessionId = current.searchSessionId
        if (sessionId.isNullOrBlank() || !current.executionStarted ||
            current.isCollecting || current.isExecuting) return

        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isCollecting = true, error = null)
            try {
                val response = withContext(Dispatchers.IO) {
                    SupabaseClientProvider.client.functions.invoke(
                        function = "job-execution",
                        body = buildJsonObject {
                            put("mode", "collect")
                            put("search_session_id", sessionId)
                        }
                    ).body<JsonObject>()
                }
                if (generation != sessionGeneration) return@launch
                val found = response.int("results_found") ?: 0
                val status = response.string("status") ?: "unknown"
                val opportunityRead = runCatching {
                    withContext(Dispatchers.IO) {
                        opportunityRepository.loadForSearchSession(sessionId)
                    }
                }
                val opportunities = opportunityRead.getOrDefault(emptyList())
                val runs = response.array("run_results")
                val summary = runs.joinToString(" • ") { item ->
                    val row = item as? JsonObject
                    val runId = row?.string("run_id") ?: "run"
                    val runStatus = row?.string("status") ?: "unknown"
                    val collected = row?.int("records_collected")
                    if (collected != null) "$runId: $runStatus ($collected records)" else "$runId: $runStatus"
                }.ifBlank { "No run records were returned." }
                _uiState.value = _uiState.value.copy(
                    isCollecting = false,
                    resultsFound = found,
                    opportunities = opportunities,
                    searchStatus = status,
                    runStatusSummary = summary,
                    status = "Collection check complete: $found job listings reported by the run ledger; ${opportunities.size} persisted opportunities loaded. Search status: $status.",
                    error = opportunityRead.exceptionOrNull()?.let {
                        "Run status refreshed, but persisted job listings could not be loaded. Check the authenticated session and listing read permissions."
                    }
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isCollecting = false,
                    error = "Could not refresh the search results. Existing actor runs were not resubmitted."
                )
            }
        }
    }
}

private fun JsonObject.string(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.boolean(key: String): Boolean =
    this[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false

private fun JsonObject.int(key: String): Int? =
    this[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull()

private fun JsonObject.double(key: String): Double? =
    this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()

private fun JsonObject.doublePath(path: String): Double? =
    path.split(".").fold(this as JsonElement?) { current, key ->
        (current as? JsonObject)?.get(key)
    }?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()

private fun JsonObject.array(key: String): List<JsonElement> =
    (this[key] as? JsonArray)?.toList().orEmpty()

private fun Double.round4(): Double = kotlin.math.round(this * 10000.0) / 10000.0

private fun Double.money(): String = String.format(java.util.Locale.US, "%.4f", this)
