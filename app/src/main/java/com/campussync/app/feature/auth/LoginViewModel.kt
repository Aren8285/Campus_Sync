package com.campussync.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.CollegeRepository
import com.campussync.app.core.util.EmailDomainValidator
import com.campussync.app.data.model.AppException
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val collegeRepository: CollegeRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onEmailChange(value: String) {
        _uiState.update { it.copy(email = value, error = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    fun login() {
        val state = _uiState.value
        if (state.isLoading) return

        val validationError = when {
            !state.email.trim().contains("@") -> "Enter a valid email address."
            state.password.isBlank() -> "Enter your password."
            else -> null
        }

        if (validationError != null) {
            _uiState.update { it.copy(error = validationError) }
            return
        }

        signIn { authRepository.login(state.email.trim(), state.password) }
    }

    fun loginWithGoogle(email: String, idToken: String) {
        signIn {
            if (EmailDomainValidator.academicDomainOf(email) == null &&
                collegeRepository.getColleges().none { EmailDomainValidator.hasValidDomain(email, it.emailDomains) }
            ) {
                throw AppException("Choose your college Google account. This email domain isn't registered to a campus.")
            }
            authRepository.loginWithGoogle(idToken)
        }
    }

    fun showGoogleError(message: String) {
        _uiState.update { it.copy(error = message) }
    }

    private fun signIn(action: suspend () -> Unit) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }

        viewModelScope.launch {
            try {
                action()
                _uiState.update { it.copy(isLoading = false) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "We couldn't sign you in. Please try again."
                    )
                }
            }
        }
    }
}
