package com.campussync.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.R
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.domain.repository.AccountRepository
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.CollegeRepository
import com.campussync.app.domain.repository.DeleteStep
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountContent(
    val email: String,
    val verified: Boolean,
    val collegeName: String,
    val role: String
)

data class AccountUiState(
    val content: UiState<AccountContent> = UiState.Loading,
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val collegeRepository: CollegeRepository,
    private val accountRepository: AccountRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        val account = authRepository.currentUser()
        if (account == null) {
            _uiState.update {
                it.copy(content = UiState.Error("You're signed out. Please log in again."))
            }
            return
        }

        _uiState.update { it.copy(content = UiState.Loading) }

        viewModelScope.launch {
            try {
                val profile = userRepository.getUser(account.uid)
                val college = profile?.collegeId
                    ?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { collegeRepository.getCollege(it) }.getOrNull() }

                _uiState.update {
                    it.copy(
                        content = UiState.Success(
                            AccountContent(
                                email = account.email.orEmpty(),
                                verified = account.isEmailVerified,
                                collegeName = college?.name ?: profile?.collegeId.orEmpty(),
                                role = profile?.role.orEmpty()
                            )
                        )
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        content = UiState.Error(
                            error.message ?: "We couldn't load your account."
                        )
                    )
                }
            }
        }
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, message = null) }

        viewModelScope.launch {
            try {
                accountRepository.changePassword(currentPassword, newPassword)
                _uiState.update { it.copy(isBusy = false, message = "Password updated.") }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        message = error.message ?: "We couldn't update your password."
                    )
                }
            }
        }
    }

    fun resendVerification() {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, message = null) }

        viewModelScope.launch {
            try {
                authRepository.sendVerification()
                _uiState.update {
                    it.copy(isBusy = false, message = "Verification email sent.")
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        message = error.message ?: "We couldn't send the email."
                    )
                }
            }
        }
    }

    fun refreshVerification() {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, message = null) }

        viewModelScope.launch {
            try {
                val account = authRepository.reloadUser()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        message = if (account?.isEmailVerified == true) {
                            "Email verified."
                        } else {
                            "This email is still not verified."
                        }
                    )
                }
                load()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        message = error.message ?: "We couldn't check your email."
                    )
                }
            }
        }
    }

    fun logout() {
        authRepository.logout()
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

@Composable
fun AccountScreen(
    onBack: () -> Unit,
    onDeleteAccount: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var passwordDialogOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = stringResource(R.string.settings_account), onBack = onBack)

            when (val contentState = state.content) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = stringResource(R.string.settings_account_loading)
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = contentState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Text(text = "")

                is UiState.Success -> {
                    val content = contentState.data

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        LabeledValue(
                            label = stringResource(R.string.settings_account_email),
                            value = content.email
                        )
                        LabeledValue(
                            label = stringResource(R.string.settings_account_college),
                            value = content.collegeName
                        )

                        Text(
                            text = stringResource(R.string.settings_account_email_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            text = if (content.verified) {
                                stringResource(R.string.settings_account_verified)
                            } else {
                                stringResource(R.string.settings_account_unverified)
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )

                        if (!content.verified) {
                            OutlinedButton(
                                onClick = viewModel::refreshVerification,
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = stringResource(R.string.settings_account_check_verification))
                            }
                            OutlinedButton(
                                onClick = viewModel::resendVerification,
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = stringResource(R.string.settings_account_resend))
                            }
                        }

                        Button(
                            onClick = { passwordDialogOpen = true },
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = stringResource(R.string.settings_account_change_password))
                        }

                        OutlinedButton(
                            onClick = viewModel::logout,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = stringResource(R.string.settings_account_logout))
                        }

                        SettingsDivider()

                        Text(
                            text = stringResource(R.string.settings_account_danger),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        OutlinedButton(
                            onClick = onDeleteAccount,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.settings_account_delete),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    if (passwordDialogOpen) {
        ChangePasswordDialog(
            busy = state.isBusy,
            onDismiss = { passwordDialogOpen = false },
            onSubmit = { current, new ->
                viewModel.changePassword(current, new)
                passwordDialogOpen = false
            }
        )
    }
}

@Composable
private fun LabeledValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value.ifBlank { "—" },
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
private fun ChangePasswordDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit
) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val mismatch = confirm.isNotEmpty() && new != confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.settings_account_change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text(text = stringResource(R.string.settings_account_current)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = new,
                    onValueChange = { new = it },
                    label = { Text(text = stringResource(R.string.settings_account_new)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(text = stringResource(R.string.settings_account_confirm)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    isError = mismatch,
                    supportingText = {
                        Text(text = stringResource(R.string.settings_account_min_password))
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(current, new) },
                enabled = !busy && current.isNotBlank() && new.length >= 8 && new == confirm
            ) {
                Text(text = stringResource(R.string.settings_account_update_password))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.common_cancel))
            }
        }
    )
}

// ------------------------------------------------------------ delete account

data class DeleteAccountUiState(
    val password: String = "",
    val confirmation: String = "",
    val deleteContent: Boolean = false,
    val isDeleting: Boolean = false,
    val step: DeleteStep? = null,
    val error: String? = null,
    val deleted: Boolean = false,
    val partialFailure: Boolean = false
)

@HiltViewModel
class DeleteAccountViewModel @Inject constructor(
    private val accountRepository: AccountRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeleteAccountUiState())
    val uiState: StateFlow<DeleteAccountUiState> = _uiState.asStateFlow()

    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value) }

    fun onConfirmationChange(value: String) = _uiState.update { it.copy(confirmation = value) }

    fun onDeleteContentChange(value: Boolean) = _uiState.update { it.copy(deleteContent = value) }

    fun delete() {
        val state = _uiState.value
        if (state.isDeleting) return
        if (state.confirmation.trim() != "DELETE") {
            _uiState.update { it.copy(error = "Type DELETE to confirm.") }
            return
        }
        if (state.password.isBlank()) {
            _uiState.update { it.copy(error = "Enter your password.") }
            return
        }

        _uiState.update { it.copy(isDeleting = true, error = null, step = null) }

        viewModelScope.launch {
            try {
                val result = accountRepository.deleteAccount(
                    password = state.password,
                    deleteOwnContent = state.deleteContent,
                    onStep = { step -> _uiState.update { it.copy(step = step) } }
                )
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        deleted = result.deleted,
                        partialFailure = result.failedSteps.isNotEmpty()
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        error = if (error is AppException) {
                            error.message
                        } else {
                            error.message ?: "We couldn't delete your account."
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun DeleteAccountScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DeleteAccountViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_delete_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_delete_warning),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.settings_delete_remaining),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_delete_content),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.settings_delete_content_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.deleteContent,
                    onCheckedChange = viewModel::onDeleteContentChange,
                    enabled = !state.isDeleting
                )
            }

            OutlinedTextField(
                value = state.confirmation,
                onValueChange = viewModel::onConfirmationChange,
                label = { Text(text = stringResource(R.string.settings_delete_confirm_label)) },
                singleLine = true,
                enabled = !state.isDeleting,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = state.password,
                onValueChange = viewModel::onPasswordChange,
                label = { Text(text = stringResource(R.string.settings_delete_password)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !state.isDeleting,
                modifier = Modifier.fillMaxWidth()
            )

            state.step?.let { step ->
                Text(
                    text = stepLabel(step),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            state.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (state.deleted) {
                Text(
                    text = if (state.partialFailure) {
                        stringResource(R.string.settings_delete_partial)
                    } else {
                        stringResource(R.string.settings_delete_done)
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Button(
                    onClick = viewModel::delete,
                    enabled = !state.isDeleting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (state.isDeleting) {
                            stringResource(R.string.settings_delete_deleting)
                        } else {
                            stringResource(R.string.settings_delete_button)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun stepLabel(step: DeleteStep): String = when (step) {
    DeleteStep.Devices -> stringResource(R.string.settings_delete_step_devices)
    DeleteStep.Bookmarks -> stringResource(R.string.settings_delete_step_saved)
    DeleteStep.Wishlist -> stringResource(R.string.settings_delete_step_saved)
    DeleteStep.Preferences -> stringResource(R.string.settings_delete_step_settings)
    DeleteStep.TutorProfile -> stringResource(R.string.settings_delete_step_tutor)
    DeleteStep.AlumniProfile -> stringResource(R.string.settings_delete_step_alumni)
    DeleteStep.Follows -> stringResource(R.string.settings_delete_step_social)
    DeleteStep.Blocks -> stringResource(R.string.settings_delete_step_social)
    DeleteStep.Username -> stringResource(R.string.settings_delete_step_username)
    DeleteStep.Content -> stringResource(R.string.settings_delete_step_content)
    DeleteStep.Profile -> stringResource(R.string.settings_delete_step_profile)
    DeleteStep.Account -> stringResource(R.string.settings_delete_step_account)
}
