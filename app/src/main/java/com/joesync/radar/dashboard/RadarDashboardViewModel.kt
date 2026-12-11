package com.joesync.radar.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.data.SupabaseClientProvider
import io.github.jan.supabase.postgrest.query.Count
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

data class RadarDashboardUiState(
    val isLoading: Boolean = false,
    val opportunities: Int = 0,
    val discoveries: Int = 0,
    val searchRuns: Int = 0,
    val error: String? = null
)

class RadarDashboardViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(RadarDashboardUiState())
    val uiState = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val metrics = withContext(Dispatchers.IO) {
                    coroutineScope {
                        listOf(
                            async { countRows("opportunities") },
                            async { countRows("raw_discoveries") },
                            async { countRows("search_runs") }
                        ).awaitAll()
                    }
                }
                _uiState.value = RadarDashboardUiState(
                    isLoading = false,
                    opportunities = metrics[0],
                    discoveries = metrics[1],
                    searchRuns = metrics[2]
                )
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = error.message?.take(240)
                        ?: "Unable to load your workspace data. Check your connection and try again."
                )
            }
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
