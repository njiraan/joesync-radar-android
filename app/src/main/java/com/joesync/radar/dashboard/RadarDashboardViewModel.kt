package com.joesync.radar.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Count
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RadarDashboardUiState(
    val isLoading: Boolean = false,
    val opportunities: Int = 0,
    val discoveries: Int = 0,
    val searchRuns: Int = 0,
    val error: String? = null
)

class RadarDashboardViewModel : ViewModel() {
    private var refreshJob: Job? = null
    private var sessionGeneration: Long = 0

    private val _uiState = MutableStateFlow(RadarDashboardUiState())
    val uiState = _uiState.asStateFlow()

    fun clearSession() {
        sessionGeneration += 1
        refreshJob?.cancel()
        refreshJob = null
        _uiState.value = RadarDashboardUiState()
    }

    fun refresh() {
        refreshJob?.cancel()
        val generation = sessionGeneration
        refreshJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val metrics = withContext(Dispatchers.IO) {
                    ensureWorkspaceReady()
                    coroutineScope {
                        listOf(
                            async { countRows("opportunities") },
                            async { countRows("raw_discoveries") },
                            async { countRows("search_runs") }
                        ).awaitAll()
                    }
                }
                if (generation != sessionGeneration) return@launch
                _uiState.value = RadarDashboardUiState(
                    isLoading = false,
                    opportunities = metrics[0],
                    discoveries = metrics[1],
                    searchRuns = metrics[2]
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = error.message?.take(240)
                        ?: "Unable to load your workspace data. Check your connection and try again."
                )
            }
        }
    }

    private suspend fun ensureWorkspaceReady() {
        // The function is idempotent: existing workspace members pass through,
        // while first-time Clerk users are provisioned before any RLS query.
        // The service-role key never leaves the Supabase environment.
        SupabaseClientProvider.client.functions.invoke("clerk-account-bootstrap")

        if (countRows("workspace_members") == 0) {
            throw IllegalStateException(
                "Your account does not have a workspace yet. Complete account setup and try again."
            )
        }
    }

    private suspend fun countRows(table: String): Int {
        val result = SupabaseClientProvider.client
            .from(table)
            .select {
                count(Count.EXACT)
            }
        return (result.countOrNull() ?: 0L).toInt()
    }
}
