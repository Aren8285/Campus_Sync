package com.campussync.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.campussync.app.data.local.AppSettingsStore
import com.campussync.app.data.model.MessagePrivacy
import com.campussync.app.data.model.UserPreferences
import com.campussync.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class PrivacyViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val appSettings: AppSettingsStore
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<UserPreferences>>(UiState.Loading)
    val uiState: StateFlow<UiState<UserPreferences>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                _uiState.value = UiState.Success(
                    settingsRepository.getPreferences() ?: UserPreferences()
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your privacy settings."
                )
            }
        }
    }

    fun setMessagePrivacy(value: MessagePrivacy) = update { it.copy(messagePrivacy = value) }

    fun setShowTyping(value: Boolean) = update { it.copy(showTyping = value) }

    fun setGhostDefault(value: Boolean) = update { it.copy(ghostDefault = value) }

    fun clearMessage() {
        _message.value = null
    }

    private fun update(transform: (UserPreferences) -> UserPreferences) {
        val current = (_uiState.value as? UiState.Success)?.data ?: return
        val next = transform(current)
        _uiState.value = UiState.Success(next)

        // Typing and Ghost Mode are needed synchronously by the chat and board
        // composers, so the local copy moves immediately.
        viewModelScope.launch {
            appSettings.applyRemotePrivacy(
                showTyping = next.showTyping,
                ghostDefault = next.ghostDefault
            )
        }

        viewModelScope.launch {
            try {
                settingsRepository.savePreferences(next)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save that choice."
            }
        }
    }
}

@Composable
fun PrivacyScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PrivacyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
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
            ScreenHeader(title = stringResource(R.string.settings_privacy), onBack = onBack)

            when (val contentState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = stringResource(R.string.settings_privacy_loading)
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = contentState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Text(text = "")

                is UiState.Success -> {
                    val preferences = contentState.data

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_privacy_messages),
                            style = MaterialTheme.typography.titleSmall
                        )

                        MessagePrivacy.entries.forEach { option ->
                            PrivacyRadio(
                                label = if (option == MessagePrivacy.Everyone) {
                                    stringResource(R.string.settings_privacy_everyone)
                                } else {
                                    stringResource(R.string.settings_privacy_followers)
                                },
                                selected = preferences.messagePrivacy == option,
                                onSelect = { viewModel.setMessagePrivacy(option) }
                            )
                        }

                        Text(
                            text = stringResource(R.string.settings_privacy_rules_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SettingsDivider()

                        Text(
                            text = stringResource(R.string.settings_privacy_profile),
                            style = MaterialTheme.typography.titleSmall
                        )
                        PrivacyRadio(
                            label = stringResource(R.string.settings_privacy_college_only),
                            selected = true,
                            onSelect = { }
                        )
                        Text(
                            text = stringResource(R.string.settings_privacy_college_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SettingsDivider()

                        ToggleRow(
                            title = stringResource(R.string.settings_privacy_typing),
                            note = stringResource(R.string.settings_privacy_typing_note),
                            checked = preferences.showTyping,
                            onCheckedChange = viewModel::setShowTyping
                        )
                        ToggleRow(
                            title = stringResource(R.string.settings_privacy_ghost),
                            note = stringResource(R.string.settings_privacy_ghost_note),
                            checked = preferences.ghostDefault,
                            onCheckedChange = viewModel::setGhostDefault
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyRadio(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
