package com.joesync.radar.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.joesync.radar.chat.JobOpportunityRepository
import com.joesync.radar.chat.SavedJobOpportunity
import com.joesync.radar.chat.isValidSavedJobStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SavedJobsUiState(
    val jobs: List<SavedJobOpportunity> = emptyList(),
    val isLoading: Boolean = false,
    val busySavedJobIds: Set<String> = emptySet(),
    val error: String? = null
)

class SavedJobsViewModel : ViewModel() {
    private val repository = JobOpportunityRepository()
    private val _uiState = MutableStateFlow(SavedJobsUiState())
    val uiState = _uiState.asStateFlow()
    private var sessionGeneration = 0L

    fun clearSession() {
        sessionGeneration += 1
        _uiState.value = SavedJobsUiState()
    }

    fun load() {
        if (_uiState.value.isLoading) return
        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val jobs = withContext(Dispatchers.IO) { repository.loadSavedOpportunities() }
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(jobs = jobs, isLoading = false)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Saved jobs could not be loaded. Check your connection and signed-in workspace, then retry."
                )
            }
        }
    }

    fun updateStage(savedJob: SavedJobOpportunity, stage: String) {
        if (!isValidSavedJobStage(stage) || savedJob.savedJobId in _uiState.value.busySavedJobIds) return
        val generation = sessionGeneration
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                busySavedJobIds = _uiState.value.busySavedJobIds + savedJob.savedJobId,
                error = null
            )
            try {
                val opportunity = savedJob.opportunity
                withContext(Dispatchers.IO) {
                    repository.updateStage(
                        savedJob.savedJobId,
                        opportunity.workspaceId,
                        opportunity.userId,
                        stage
                    )
                }
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    jobs = _uiState.value.jobs.map {
                        if (it.savedJobId == savedJob.savedJobId) it.copy(stage = stage) else it
                    },
                    busySavedJobIds = _uiState.value.busySavedJobIds - savedJob.savedJobId
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (generation != sessionGeneration) return@launch
                _uiState.value = _uiState.value.copy(
                    busySavedJobIds = _uiState.value.busySavedJobIds - savedJob.savedJobId,
                    error = "The application stage could not be updated. Your previous stage has been kept."
                )
            }
        }
    }
}
