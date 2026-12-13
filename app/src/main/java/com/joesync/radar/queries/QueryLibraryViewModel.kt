package com.joesync.radar.queries

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.from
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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

data class QueryCountry(val code: String, val name: String)

data class QuerySourceOption(
    val actorId: String,
    val name: String,
    val platform: String,
    val purpose: String,
    val countries: List<String>,
    val testStatus: String
)

data class SavedSearchQuery(
    val id: String,
    val name: String,
    val category: String,
    val platform: String,
    val searchPhrase: String,
    val keywords: List<String>,
    val countryCode: String,
    val countryName: String,
    val maxResults: Int,
    val priority: String,
    val isActive: Boolean,
    val approvalStatus: String,
    val actorId: String,
    val apifyActorId: String,
    val targetCountries: List<String>
)

data class NewSearchQuery(
    val name: String,
    val category: String,
    val platform: String,
    val searchPhrase: String,
    val keywords: String,
    val countryCode: String,
    val maxResults: Int,
    val priority: String
)

data class QueryLibraryUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val queries: List<SavedSearchQuery> = emptyList(),
    val countries: List<QueryCountry> = emptyList(),
    val sources: List<QuerySourceOption> = emptyList(),
    val error: String? = null,
    val message: String? = null
)

class QueryLibraryViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(QueryLibraryUiState())
    val uiState = _uiState.asStateFlow()
    private var workspaceId: String? = null
    private var loadJob: Job? = null
    private var sessionGeneration: Long = 0

    fun clearSession() {
        sessionGeneration += 1
        loadJob?.cancel()
        loadJob = null
        workspaceId = null
        _uiState.value = QueryLibraryUiState()
    }

    fun load() {
        loadJob?.cancel()
        val generation = sessionGeneration
        loadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, message = null)
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val memberships = SupabaseClientProvider.client
                        .from("workspace_members")
                        .select()
                        .decodeList<JsonObject>()
                    val id = memberships.firstOrNull()
                        ?.get("workspace_id")?.jsonPrimitive?.contentOrNull
                        ?: throw IllegalStateException("No workspace is linked to this account.")
                    val queryRows = SupabaseClientProvider.client
                        .from("search_queries")
                        .select {
                            filter { eq("workspace_id", id) }
                        }
                        .decodeList<JsonObject>()

                    val countryRows = SupabaseClientProvider.client
                        .from("market_countries")
                        .select {
                            filter { eq("is_enabled", true) }
                        }
                        .decodeList<JsonObject>()

                    val sourceRows = SupabaseClientProvider.client
                        .from("apify_actor_registry")
                        .select {
                            filter { eq("is_enabled", true) }
                        }
                        .decodeList<JsonObject>()

                    val countries = countryRows.mapNotNull { row ->
                        val code = row.value("code")
                        val name = row.value("name")
                        if (code.isBlank() || name.isBlank()) null else QueryCountry(code, name)
                    }.sortedBy { it.name }

                    val sources = sourceRows.mapNotNull { row ->
                        val actorId = row.value("apify_actor_id")
                        val testStatus = row.value("test_status")
                        if (
                            actorId.isBlank() ||
                            !row.value("config_validation_status").equals("Valid", ignoreCase = true) ||
                            !row.value("live_schema_status").equals("validated", ignoreCase = true)
                        ) {
                            null
                        } else {
                            QuerySourceOption(
                                actorId = actorId,
                                name = row.value("actor_name").ifBlank { actorId },
                                platform = row.value("platform"),
                                purpose = row.value("purpose"),
                                countries = row.arrayValue("supported_countries"),
                                testStatus = testStatus.ifBlank { "Not Tested" }
                            )
                        }
                    }.sortedBy { it.platform }

                    val countryNames = countries.associate { it.code to it.name }
                    val queries = queryRows.mapNotNull { row ->
                        val idValue = row.value("id")
                        if (idValue.isBlank()) null else SavedSearchQuery(
                            id = idValue,
                            name = row.value("query_name").ifBlank {
                                row.value("name").ifBlank { row.value("query_code") }
                            },
                            category = row.value("category"),
                            platform = row.value("platform"),
                            searchPhrase = row.value("search_phrase"),
                            keywords = row.arrayValue("keywords"),
                            countryCode = row.value("country_code"),
                            countryName = countryNames[row.value("country_code")]
                                ?: row.value("location"),
                            maxResults = row.value("max_results").toIntOrNull() ?: 25,
                            priority = row.value("priority").ifBlank { "medium" },
                            isActive = row.value("is_active").toBooleanStrictOrNull() ?: false,
                            approvalStatus = row.value("approval_status").ifBlank { "pending" },
                            actorId = row.value("actor_id"),
                            apifyActorId = row.value("apify_actor_id"),
                            targetCountries = row.arrayValue("target_countries")
                        )
                    }.sortedBy { it.name.lowercase() }

                    id to Triple(queries, countries, sources)
                }

                if (generation != sessionGeneration) return@launch
                workspaceId = loaded.first
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    queries = loaded.second.first,
                    countries = loaded.second.second,
                    sources = loaded.second.third,
                    error = null
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Unable to load your Query Library. Check your connection and workspace access, then refresh."
                )
            }
        }
    }

    fun create(query: NewSearchQuery) {
        val id = workspaceId
        if (id.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(error = "Workspace context is missing. Refresh the Query Library.")
            return
        }
        val cleanName = query.name.trim()
        val cleanPhrase = query.searchPhrase.trim()
        if (cleanName.isBlank() || cleanPhrase.isBlank() || query.category.isBlank() || query.countryCode.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Add a query name, category, search phrase and target country.")
            return
        }
        val country = _uiState.value.countries.firstOrNull { it.code == query.countryCode }
        if (country == null) {
            _uiState.value = _uiState.value.copy(error = "Select one of the enabled target countries.")
            return
        }

        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null, message = null)
            try {
                withContext(Dispatchers.IO) {
                    if (generation != sessionGeneration) return@withContext
                    val selectedSource = _uiState.value.sources.firstOrNull {
                        isJobCategory(query.category) &&
                            query.countryCode in it.countries &&
                            (it.actorId == query.platform || it.name == query.platform)
                    }
                    val platform = selectedSource?.platform ?: "Unassigned"
                    val keywords = query.keywords
                        .split(",", "\n", ";")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()

                    val payload = buildJsonObject {
                        put("query_code", JsonPrimitive("JSQ-${UUID.randomUUID().toString().take(8).uppercase()}"))
                        put("name", JsonPrimitive(cleanName))
                        put("query_name", JsonPrimitive(cleanName))
                        put("category", JsonPrimitive(query.category))
                        put("platform", JsonPrimitive(platform))
                        put("keywords", JsonArray(keywords.map(::JsonPrimitive)))
                        put("search_phrase", JsonPrimitive(cleanPhrase))
                        put("country_code", JsonPrimitive(country.code))
                        put("location", JsonPrimitive(country.name))
                        put("target_countries", JsonArray(listOf(JsonPrimitive(country.code))))
                        put("max_results", JsonPrimitive(query.maxResults.coerceIn(1, 2000)))
                        put("priority", JsonPrimitive(query.priority))
                        put("frequency", JsonPrimitive("manual"))
                        put("is_active", JsonPrimitive(false))
                        put("is_ai_suggested", JsonPrimitive(false))
                        put("approval_status", JsonPrimitive("pending"))
                        selectedSource?.let { source ->
                            put("apify_actor_id", JsonPrimitive(source.actorId))
                            put("actor_id", JsonPrimitive(source.actorId))
                        }
                        put("service_category", JsonPrimitive("Unassigned"))
                        put("notes", JsonPrimitive("Created in the JoeSync Radar Query Library. Manual review required; no search is started automatically."))
                    }

                    if (generation != sessionGeneration) return@withContext
                    // The database trigger assigns workspace_id from the verified Clerk identity.
                    // Do not accept or send a client-supplied tenant identifier on INSERT.
                    SupabaseClientProvider.client.from("search_queries").insert(payload)
                }
                if (generation != sessionGeneration) return@launch
                load()
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    message = "Query saved as an inactive draft. No search was started."
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = "The query could not be saved. Check the fields and workspace permissions, then try again."
                )
            }
        }
    }

    fun assignSource(queryId: String, actorId: String, countryCode: String) {
        val workspace = workspaceId
        val query = _uiState.value.queries.firstOrNull { it.id == queryId }
        val source = _uiState.value.sources.firstOrNull { it.actorId == actorId }
        val country = _uiState.value.countries.firstOrNull { it.code == countryCode }
        if (workspace.isNullOrBlank() || query == null || source == null || country == null) {
            _uiState.value = _uiState.value.copy(error = "Refresh the Query Library and choose a valid source and country.")
            return
        }
        if (!isJobCategory(query.category) || countryCode !in source.countries) {
            _uiState.value = _uiState.value.copy(error = "This source does not support the selected job-query country.")
            return
        }

        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null, message = null)
            try {
                withContext(Dispatchers.IO) {
                    if (generation != sessionGeneration) return@withContext
                    SupabaseClientProvider.client.from("search_queries").update({
                        set("platform", source.platform)
                        set("actor_id", source.actorId)
                        set("apify_actor_id", source.actorId)
                        set("country_code", country.code)
                        set("location", country.name)
                        set("target_countries", JsonArray(listOf(JsonPrimitive(country.code))))
                    }) {
                        filter {
                            eq("id", queryId)
                            eq("workspace_id", workspace)
                        }
                    }
                }
                if (generation != sessionGeneration) return@launch
                load()
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    message = "Source mapped to " + query.name + " for " + country.name + ". Actor status: " + source.testStatus + ". Paid execution still requires explicit approval."
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = "Unable to map this source. Confirm workspace permissions and refresh."
                )
            }
        }
    }

    private fun isJobCategory(category: String): Boolean {
        val value = category.trim().lowercase()
        return value.startsWith("job:") || value == "job opportunities" || value.endsWith(" jobs")
    }

    fun setActive(queryId: String, active: Boolean) {
        val id = workspaceId ?: return
        val generation = sessionGeneration
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (generation != sessionGeneration) return@withContext
                    SupabaseClientProvider.client.from("search_queries").update({
                        set("is_active", active)
                    }) {
                        filter {
                            eq("id", queryId)
                            eq("workspace_id", id)
                        }
                    }
                }
                if (generation != sessionGeneration) return@launch
                load()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    error = "Unable to update this query. Refresh and try again."
                )
            }
        }
    }

    fun delete(queryId: String) {
        val id = workspaceId ?: return
        val generation = sessionGeneration
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (generation != sessionGeneration) return@withContext
                    SupabaseClientProvider.client.from("search_queries").delete {
                        filter {
                            eq("id", queryId)
                            eq("workspace_id", id)
                        }
                    }
                }
                if (generation != sessionGeneration) return@launch
                load()
                _uiState.value = _uiState.value.copy(message = "Query deleted.")
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    error = "Unable to delete this query. Refresh and try again."
                )
            }
        }
    }

    private fun JsonObject.value(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun JsonObject.arrayValue(key: String): List<String> =
        (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
}
