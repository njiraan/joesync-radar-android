package com.joesync.radar.providers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProviderSettingsUiState(
    val isLoading: Boolean = false,
    val isWorking: Boolean = false,
    val providers: List<ProviderCredential> = emptyList(),
    val supportedProviders: List<ProviderOption> = listOf(
        ProviderOption("groq", "Groq"),
        ProviderOption("gemini", "Google Gemini"),
        ProviderOption("openrouter", "OpenRouter"),
        ProviderOption("ollama_cloud", "Ollama Cloud")
    ),
    val message: String? = null,
    val error: String? = null
)

class ProviderSettingsViewModel(
    private val repository: ProviderSettingsRepository = ProviderSettingsRepository()
) : ViewModel() {
    private val _uiState = MutableStateFlow(ProviderSettingsUiState())
    val uiState = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var actionJob: Job? = null

    fun clearSession() {
        loadJob?.cancel()
        actionJob?.cancel()
        loadJob = null
        actionJob = null
        _uiState.value = ProviderSettingsUiState()
    }

    fun load(preserveMessage: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, message = if (preserveMessage) _uiState.value.message else null)
            try {
                val snapshot = withContext(Dispatchers.IO) { repository.load() }
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    providers = snapshot.providers,
                    supportedProviders = snapshot.supportedProviders.ifEmpty { _uiState.value.supportedProviders }
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = error.message?.take(240) ?: "Unable to load provider settings."
                )
            }
        }
    }

    fun test(providerId: String, apiKey: String) = perform("Testing provider key…") {
        repository.test(providerId, apiKey)
    }

    fun save(providerId: String, apiKey: String, displayName: String) = perform("Saving encrypted provider key…") {
        repository.save(providerId, apiKey, displayName)
    }

    fun disable(providerId: String) = perform("Disabling provider…") {
        repository.disable(providerId)
        "Provider disabled. Its encrypted key remains stored."
    }

    private fun perform(progress: String, action: suspend () -> String) {
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isWorking = true, message = progress, error = null)
            try {
                val message = withContext(Dispatchers.IO) { action() }
                _uiState.value = _uiState.value.copy(isWorking = false, message = message)
                load(preserveMessage = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isWorking = false,
                    message = null,
                    error = error.message?.take(240) ?: "Provider settings request failed."
                )
            }
        }
    }
}
