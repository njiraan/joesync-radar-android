package com.joesync.radar.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clerk.api.Clerk
import com.clerk.api.auth.types.VerificationType
import com.clerk.api.network.serialization.errorMessage
import com.clerk.api.network.serialization.flatMap
import com.clerk.api.network.serialization.onFailure
import com.clerk.api.network.serialization.onSuccess
import com.clerk.api.signup.sendCode
import com.clerk.api.signup.verifyCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val initialized: Boolean = false,
    val submitting: Boolean = false,
    val signedIn: Boolean = false,
    val verificationPending: Boolean = false,
    val isSignUp: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class AuthViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState = _uiState.asStateFlow()

    init {
        combine(Clerk.isInitialized, Clerk.userFlow) { initialized, user ->
            _uiState.update {
                it.copy(
                    initialized = initialized,
                    signedIn = initialized && user != null,
                    submitting = if (user != null) false else it.submitting
                )
            }
        }.launchIn(viewModelScope)
    }

    fun selectSignUp(enabled: Boolean) {
        _uiState.update { it.copy(isSignUp = enabled, error = null, message = null, verificationPending = false) }
    }

    fun signIn(email: String, password: String) {
        if (!validate(email, password)) return
        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }
            Clerk.auth.signInWithPassword {
                identifier = email.trim()
                this.password = password
            }.onSuccess {
                _uiState.update { it.copy(submitting = false, signedIn = true, message = "You're signed in.") }
            }.onFailure { failure ->
                _uiState.update {
                    it.copy(submitting = false, error = failure.errorMessage.ifBlank { "Sign-in failed. Check your details and try again.") }
                }
            }
        }
    }

    fun signUp(email: String, password: String) {
        if (!validate(email, password)) return
        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }
            Clerk.auth.signUp {
                this.email = email.trim()
                this.password = password
            }.flatMap { signUp ->
                signUp.sendCode { this.email = email.trim() }
            }.onSuccess {
                _uiState.update {
                    it.copy(submitting = false, verificationPending = true, message = "We sent a verification code to your email.")
                }
            }.onFailure { failure ->
                _uiState.update {
                    it.copy(submitting = false, error = failure.errorMessage.ifBlank { "We couldn't create your account. Please try again.") }
                }
            }
        }
    }

    fun verifyEmail(code: String) {
        if (code.trim().length < 4) {
            _uiState.update { it.copy(error = "Enter the verification code from your email.") }
            return
        }
        val pendingSignUp = Clerk.auth.currentSignUp
        if (pendingSignUp == null) {
            _uiState.update { it.copy(error = "Your sign-up session expired. Please start again.", verificationPending = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }
            pendingSignUp.verifyCode(code.trim(), VerificationType.EMAIL)
                .onSuccess {
                    _uiState.update { it.copy(submitting = false, signedIn = true, verificationPending = false, message = "Email verified. Welcome to JoeSync Radar.") }
                }.onFailure { failure ->
                    _uiState.update {
                        it.copy(submitting = false, error = failure.errorMessage.ifBlank { "That code couldn't be verified. Check it and try again.") }
                    }
                }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null) }
            Clerk.auth.signOut()
                .onSuccess { _uiState.update { AuthUiState(initialized = true) } }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(submitting = false, error = failure.errorMessage.ifBlank { "Sign-out failed. Please try again.") }
                    }
                }
        }
    }

    private fun validate(email: String, password: String): Boolean {
        val message = when {
            !email.trim().matches(Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) -> "Enter a valid email address."
            password.length < 8 -> "Your password must contain at least 8 characters."
            else -> null
        }
        _uiState.update { it.copy(error = message) }
        return message == null
    }
}
