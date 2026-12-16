package com.joesync.radar.profile

import android.content.Context
import android.net.Uri
import com.joesync.radar.cv.CandidateImageKind
import com.joesync.radar.cv.CvAssetRepository

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CandidateProfileUiState(
    val loading: Boolean = false,
    val saving: Boolean = false,
    val resettingLearning: Boolean = false,
    val snapshot: ProfileSnapshot = ProfileSnapshot(),
    val error: String? = null,
    val message: String? = null
)

class CandidateProfileViewModel : ViewModel() {
    private val repository = CandidateProfileRepository()
    private val _uiState = MutableStateFlow(CandidateProfileUiState())
    val uiState = _uiState.asStateFlow()
    private var request: Job? = null
    private var generation = 0L

    fun clearSession() {
        generation++
        request?.cancel()
        request = null
        _uiState.value = CandidateProfileUiState()
    }

    fun load() {
        request?.cancel()
        val current = generation
        request = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(loading = true, error = null, message = null)
            try {
                val data = withContext(Dispatchers.IO) { repository.load() }
                if (current == generation) _uiState.value = CandidateProfileUiState(snapshot = data)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (current == generation) _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = "Could not load your profile. Check your connection and signed-in workspace, then retry."
                )
            }
        }
    }

    fun updateProfile(profile: CandidateProfile) {
        _uiState.value = _uiState.value.copy(snapshot = _uiState.value.snapshot.copy(profile = profile), error = null, message = null)
    }

    fun updatePreferences(preferences: JobPreferences) {
        _uiState.value = _uiState.value.copy(snapshot = _uiState.value.snapshot.copy(explicit = preferences), error = null, message = null)
    }

    fun save() {
        val snapshot = _uiState.value.snapshot
        val validation = validate(snapshot)
        if (validation != null) {
            _uiState.value = _uiState.value.copy(error = validation)
            return
        }
        val current = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(saving = true, error = null, message = null)
            try {
                withContext(Dispatchers.IO) { repository.save(snapshot) }
                if (current == generation) _uiState.value = _uiState.value.copy(saving = false, message = "Profile and explicit job preferences saved.")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (current == generation) _uiState.value = _uiState.value.copy(saving = false, error = "Your profile could not be saved. Check required fields and try again.")
            }
        }
    }

    fun uploadProfileImage(context: Context, uri: Uri) =
        uploadImage(context, uri, CandidateImageKind.PROFILE_AVATAR)

    fun uploadCvPortrait(context: Context, uri: Uri) =
        uploadImage(context, uri, CandidateImageKind.CV_PORTRAIT)

    private fun uploadImage(context: Context, uri: Uri, kind: CandidateImageKind) {
        val current = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(saving = true, error = null, message = null)
            try {
                val uploaded = withContext(Dispatchers.IO) {
                    CvAssetRepository().uploadCandidateImage(context, uri, kind)
                }
                if (current == generation) {
                    val profile = _uiState.value.snapshot.profile
                    val updated = when (kind) {
                        CandidateImageKind.PROFILE_AVATAR -> profile.copy(avatarStoragePath = uploaded.storagePath)
                        CandidateImageKind.CV_PORTRAIT -> profile.copy(cvPhotoStoragePath = uploaded.storagePath)
                    }
                    _uiState.value = _uiState.value.copy(
                        saving = false,
                        snapshot = _uiState.value.snapshot.copy(profile = updated),
                        message = if (kind == CandidateImageKind.PROFILE_AVATAR)
                            "Profile photo uploaded to private storage."
                        else "CV portrait uploaded to private storage."
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (current == generation) _uiState.value = _uiState.value.copy(
                    saving = false,
                    error = error.message ?: "The selected image could not be uploaded."
                )
            }
        }
    }

    fun resetLearnedPreferences() {
        val current = generation
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(resettingLearning = true, error = null, message = null)
            try {
                withContext(Dispatchers.IO) { repository.resetLearnedPreferences() }
                if (current == generation) {
                    _uiState.value = _uiState.value.copy(
                        resettingLearning = false,
                        snapshot = _uiState.value.snapshot.copy(learnedPreferences = emptyMap(), lastLearnedAt = null),
                        message = "Learned preferences reset. Your explicit preferences were kept."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (current == generation) _uiState.value = _uiState.value.copy(resettingLearning = false, error = "Learned preferences could not be reset. Try again.")
            }
        }
    }

    private fun validate(snapshot: ProfileSnapshot): String? =
        CandidateProfileValidator.validate(snapshot)
}
