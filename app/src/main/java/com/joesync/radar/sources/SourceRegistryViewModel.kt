package com.joesync.radar.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.functions.functions
import io.ktor.client.call.body
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

data class RadarSource(
    val id: String,
    val name: String,
    val actorId: String,
    val platform: String,
    val purpose: String,
    val countries: List<String>,
    val configurationStatus: String,
    val testStatus: String,
    val enabled: Boolean,
    val maxItemsPerRun: Int,
    val pricingModel: String,
    val maxRunCostUsd: String?,
    val manualCostApprovalRequired: Boolean
)

data class SourceRegistryUiState(
    val isLoading: Boolean = false,
    val sources: List<RadarSource> = emptyList(),
    val error: String? = null,
    val isInspecting: Boolean = false,
    val inspectionSummary: String? = null,
    val inspectionError: String? = null
)

class SourceRegistryViewModel : ViewModel() {
    private var loadJob: Job? = null
    private var sessionGeneration: Long = 0

    private val _uiState = MutableStateFlow(SourceRegistryUiState())
    val uiState = _uiState.asStateFlow()

    fun clearSession() {
        sessionGeneration += 1
        loadJob?.cancel()
        loadJob = null
        _uiState.value = SourceRegistryUiState()
    }


    fun inspectLiveSchemas() {
        if (_uiState.value.isInspecting) return
        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isInspecting = true,
                inspectionError = null,
                inspectionSummary = null
            )
            try {
                val response = withContext(Dispatchers.IO) {
                    SupabaseClientProvider.client.functions.invoke(
                        function = "job-execution",
                        body = buildJsonObject { put("mode", "inspect_registry") }
                    ).body<JsonObject>()
                }
                if (generation != sessionGeneration) return@launch
                val total = (response["source_count"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
                val ready = (response["sources_ready_for_approval"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
                val blocked = (response["sources_blocked"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
                _uiState.value = _uiState.value.copy(
                    isInspecting = false,
                    inspectionSummary = "Live schema inspection finished: $total sources checked, $ready ready for a future approval, $blocked blocked. No actor runs were started and no paid searches were submitted."
                )
                load()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isInspecting = false,
                    inspectionError = inspectionFailureMessage(error)
                )
            }
        }
    }

    fun load() {
        loadJob?.cancel()
        val generation = sessionGeneration
        loadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val sources = withContext(Dispatchers.IO) {
                    SupabaseClientProvider.client
                        .from("apify_actor_registry")
                        .select()
                        .decodeList<JsonObject>()
                        .mapNotNull { it.toRadarSource() }
                        .sortedWith(compareBy<RadarSource>({ it.platform }, { it.name }))
                }
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    sources = sources,
                    error = null
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Unable to load discovery sources. Check your connection and refresh. If this continues, sign in again."
                )
            }
        }
    }
}

private fun JsonObject.toRadarSource(): RadarSource? {
    fun text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    fun flag(key: String): Boolean = text(key).toBooleanStrictOrNull() ?: false
    fun number(key: String): Int = text(key).toIntOrNull() ?: 0

    val sourceId = text("id")
    val actorId = text("apify_actor_id")
    if (sourceId.isBlank() || actorId.isBlank()) return null

    val countries = (this["supported_countries"] as? JsonArray)
        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
        .orEmpty()

    return RadarSource(
        id = sourceId,
        name = text("actor_name").ifBlank { actorId },
        actorId = actorId,
        platform = text("platform"),
        purpose = text("purpose"),
        countries = countries,
        configurationStatus = text("config_validation_status").ifBlank { "Unknown" },
        testStatus = text("test_status").ifBlank { "Not tested" },
        enabled = flag("is_enabled"),
        maxItemsPerRun = number("max_items_per_run"),
        pricingModel = text("pricing_model").ifBlank { "Not specified" },
        maxRunCostUsd = text("max_run_cost_usd").ifBlank { null },
        manualCostApprovalRequired = flag("require_manual_cost_approval")
    )
}


private fun inspectionFailureMessage(error: Exception): String {
    val raw = error.message.orEmpty()
        .replace(Regex("(?i)Bearer\\s+[^\\s\\"}]+"), "Bearer [redacted]")
        .take(1200)
    val serverMessage = Regex("\\\"error\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"")
        .find(raw)?.groupValues?.getOrNull(1)
    val serverCode = Regex("\\\"code\\\"\\s*:\\s*\\\"([A-Z0-9_]+)\\\"")
        .find(raw)?.groupValues?.getOrNull(1)
    val detail = serverMessage ?: serverCode ?: raw.takeIf { it.isNotBlank() } ?: "Unknown request error"
    return "Live schema inspection failed: $detail. No actor runs were started."
}
