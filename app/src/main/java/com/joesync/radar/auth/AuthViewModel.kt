package com.joesync.radar.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clerk.api.Clerk
import com.clerk.api.auth.types.VerificationType
import com.clerk.api.network.serialization.errorMessage
import com.clerk.api.network.serialization.flatMap
import com.clerk.api.network.serialization.onFailure
import com.clerk.api.network.serialization.onSuccess
import com.clerk.api.signin.verifyCode
import com.clerk.api.signup.sendCode
import com.clerk.api.signup.verifyCode as verifySignUpCode
import com.clerk.api.sso.OAuthProvider
import com.clerk.api.sso.OAuthResult
import com.clerk.api.signin.SignIn
import com.clerk.api.signup.SignUp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val initialized: Boolean = false,
    val submitting: Boolean = false,
    val signedIn: Boolean = false,
    val userId: String? = null,
    val verificationPending: Boolean = false,
    val isSignUp: Boolean = false,
    val passwordEnabled: Boolean = false,
    val googleEnabled: Boolean = false,
    val githubEnabled: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class AuthViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState = _uiState.asStateFlow()

    init {
        combine(Clerk.isInitialized, Clerk.userFlow) { initialized, user ->
            _uiState.update { current ->
                current.copy(
                    initialized = initialized,
                    signedIn = initialized && user != null,
                    userId = if (initialized) user?.id else null,
                    passwordEnabled = initialized && Clerk.passwordIsEnabled,
                    googleEnabled = initialized && Clerk.socialProviders.values.any {
                        it.strategy == "oauth_google" && it.enabled && it.authenticatable
                    },
                    githubEnabled = initialized && Clerk.socialProviders.values.any {
                        it.strategy == "oauth_github" && it.enabled && it.authenticatable
                    },
                    submitting = if (user != null) false else current.submitting
                )
            }
        }.launchIn(viewModelScope)
    }

    fun selectSignUp(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isSignUp = enabled,
                error = null,
                message = null,
                verificationPending = false
            )
        }
    }

    fun signInWithEmailCode(email: String) {
        if (!validateEmail(email)) return
        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }
            Clerk.auth.signInWithOtp {
                this.email = email.trim()
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        submitting = false,
                        verificationPending = true,
                        isSignUp = false,
                        message = "We sent a sign-in code to your email."
                    )
                }
            }.onFailure { failure ->
                _uiState.update {
                    it.copy(submitting = false, error = failure.errorMessage)
                }
            }
        }
    }

    fun signInWithPassword(email: String, password: String) {
        if (!validateEmail(email)) return
        if (password.isBlank()) {
            _uiState.update { it.copy(error = "Enter your password.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }
            Clerk.auth.signInWithPassword {
                identifier = email.trim()
                this.password = password
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        submitting = false,
                        message = "Password accepted. Signing you in…"
                    )
                }
            }.onFailure { failure ->
                _uiState.update {
                    it.copy(submitting = false, error = failure.errorMessage)
                }
            }
        }
    }

    fun signUp(email: String, password: String) {
        if (!validateEmail(email)) return
        if (password.length < 15) {
            _uiState.update { it.copy(error = "Use a password with at least 15 characters.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }
            Clerk.auth.signUp {
                this.email = email.trim()
                this.password = password
            }.flatMap { signUp ->
                signUp.sendCode { this.email = email.trim() }
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        submitting = false,
                        verificationPending = true,
                        isSignUp = true,
                        message = "We sent a verification code to your email."
                    )
                }
            }.onFailure { failure ->
                _uiState.update {
                    it.copy(submitting = false, error = failure.errorMessage)
                }
            }
        }
    }

    fun signInWithOAuth(provider: OAuthProvider) {
        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }
            Clerk.auth.signInWithOAuth(provider)
                .onSuccess { result ->
                    val complete = when (val outcome = result.outcome) {
                        is OAuthResult.Outcome.SignIn -> outcome.signIn.status == SignIn.Status.COMPLETE
                        is OAuthResult.Outcome.SignUp -> outcome.signUp.status == SignUp.Status.COMPLETE
                        OAuthResult.Outcome.Empty -> false
                    }
                    _uiState.update {
                        it.copy(
                            submitting = false,
                            message = if (complete) "Authentication completed." else null,
                            error = if (complete) null else "The provider sign-in needs another step. Try email sign-in or contact support."
                        )
                    }
                }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(submitting = false, error = failure.errorMessage)
                    }
                }
        }
    }

    fun verifyEmail(code: String) {
        if (code.trim().length < 4) {
            _uiState.update { it.copy(error = "Enter the verification code from your email.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null, message = null) }

            if (_uiState.value.isSignUp) {
                val pendingSignUp = Clerk.auth.currentSignUp
                if (pendingSignUp == null) {
                    _uiState.update {
                        it.copy(
                            submitting = false,
                            error = "Your sign-up session expired. Start again.",
                            verificationPending = false
                        )
                    }
                    return@launch
                }

                pendingSignUp.verifySignUpCode(code.trim(), VerificationType.EMAIL)
                    .onSuccess {
                        _uiState.update {
                            it.copy(
                                submitting = false,
                                signedIn = true,
                                verificationPending = false,
                                message = "Email verified. Welcome to JoeSync Radar."
                            )
                        }
                    }.onFailure { failure ->
                        _uiState.update {
                            it.copy(submitting = false, error = failure.errorMessage)
                        }
                    }
            } else {
                val pendingSignIn = Clerk.auth.currentSignIn
                if (pendingSignIn == null) {
                    _uiState.update {
                        it.copy(
                            submitting = false,
                            error = "Your sign-in session expired. Request a new code.",
                            verificationPending = false
                        )
                    }
                    return@launch
                }

                pendingSignIn.verifyCode(code.trim())
                    .onSuccess {
                        _uiState.update {
                            it.copy(
                                submitting = false,
                                signedIn = true,
                                verificationPending = false,
                                message = "You're signed in."
                            )
                        }
                    }.onFailure { failure ->
                        _uiState.update {
                            it.copy(submitting = false, error = failure.errorMessage)
                        }
                    }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null) }
            Clerk.auth.signOut()
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            submitting = false,
                            signedIn = false,
                            verificationPending = false,
                            message = "You've been signed out."
                        )
                    }
                }.onFailure { failure ->
                    _uiState.update {
                        it.copy(submitting = false, error = failure.errorMessage)
                    }
                }
        }
    }

    private fun validateEmail(email: String): Boolean {
        val message = if (!email.trim().matches(Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) {
            "Enter a valid email address."
        } else {
            null
        }
        _uiState.update { it.copy(error = message) }
        return message == null
    }
}
