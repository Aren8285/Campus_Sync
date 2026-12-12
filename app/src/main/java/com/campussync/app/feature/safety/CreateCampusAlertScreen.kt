package com.campussync.app.feature.safety

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.DropdownField
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.data.model.CampusAlertSeverity
import com.campussync.app.domain.repository.CampusAlertRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateCampusAlertUiState(
    val title: String = "",
    val body: String = "",
    val severity: CampusAlertSeverity = CampusAlertSeverity.Info,
    val expiryHours: Int = 0,
    val isSaving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false
)

@HiltViewModel
class CreateCampusAlertViewModel @Inject constructor(
    private val campusAlertRepository: CampusAlertRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateCampusAlertUiState())
    val uiState: StateFlow<CreateCampusAlertUiState> = _uiState.asStateFlow()

    fun onTitleChange(value: String) {
        if (value.length > MAX_TITLE) return
        _uiState.update { it.copy(title = value, error = null) }
    }

    fun onBodyChange(value: String) {
        if (value.length > MAX_BODY) return
        _uiState.update { it.copy(body = value, error = null) }
    }

    fun onSeverityChange(value: CampusAlertSeverity) {
        _uiState.update { it.copy(severity = value, error = null) }
    }

    fun onExpiryChange(hours: Int) {
        _uiState.update { it.copy(expiryHours = hours) }
    }

    fun save() {
        val state = _uiState.value
        if (state.isSaving) return

        val title = state.title.trim()
        val body = state.body.trim()

        val validationError = when {
            title.isEmpty() -> "Enter a title."
            body.isEmpty() -> "Write the alert."
            else -> null
        }

        if (validationError != null) {
            _uiState.update { it.copy(error = validationError) }
            return
        }

        val expiresAt = if (state.expiryHours > 0) {
            System.currentTimeMillis() + state.expiryHours * 60L * 60L * 1_000L
        } else {
            null
        }

        _uiState.update { it.copy(isSaving = true, error = null) }

        viewModelScope.launch {
            try {
                campusAlertRepository.create(
                    title = title,
                    body = body,
                    severity = state.severity,
                    expiresAt = expiresAt
                )
                _uiState.update { it.copy(isSaving = false, saved = true) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = error.message ?: "We couldn't post the alert."
                    )
                }
            }
        }
    }

    private companion object {
        const val MAX_TITLE = 100
        const val MAX_BODY = 500
    }
}

@Composable
fun CreateCampusAlertScreen(
    onBack: () -> Unit,
    onPosted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateCampusAlertViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.saved) {
        if (state.saved) onPosted()
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "Post campus alert", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Everyone in your college sees this. Only security and admins " +
                    "can post campus alerts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                label = { Text(text = "Title") },
                supportingText = {
                    Text(text = "${state.title.length}/100")
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = state.body,
                onValueChange = viewModel::onBodyChange,
                label = { Text(text = "Alert") },
                supportingText = {
                    Text(text = "${state.body.length}/500 • No personal details")
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4
            )

            DropdownField(
                label = "Severity",
                placeholder = "Choose severity",
                options = CampusAlertSeverity.entries,
                selected = state.severity,
                optionLabel = { it.label },
                onSelected = viewModel::onSeverityChange
            )

            Text(
                text = "Expires",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            androidx.compose.foundation.layout.Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EXPIRY_OPTIONS.forEach { option ->
                    FilterChip(
                        selected = state.expiryHours == option.hours,
                        onClick = { viewModel.onExpiryChange(option.hours) },
                        label = { Text(text = option.label) }
                    )
                }
            }

            state.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Button(
                onClick = viewModel::save,
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = if (state.isSaving) "Posting..." else "Post alert")
            }
        }
    }
}

private data class ExpiryOption(val hours: Int, val label: String)

private val EXPIRY_OPTIONS = listOf(
    ExpiryOption(0, "No expiry"),
    ExpiryOption(24, "24 hours"),
    ExpiryOption(168, "7 days")
)
