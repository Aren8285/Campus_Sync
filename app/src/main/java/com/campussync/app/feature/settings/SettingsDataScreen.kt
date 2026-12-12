package com.campussync.app.feature.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.R
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DataUiState(
    val isExporting: Boolean = false,
    val isClearing: Boolean = false,
    val exportFile: File? = null,
    val message: String? = null
)

@HiltViewModel
class DataSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DataUiState())
    val uiState: StateFlow<DataUiState> = _uiState.asStateFlow()

    fun export() {
        if (_uiState.value.isExporting) return
        _uiState.update { it.copy(isExporting = true, message = null) }

        viewModelScope.launch {
            try {
                val file = settingsRepository.exportData()
                _uiState.update { it.copy(isExporting = false, exportFile = file) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        message = error.message ?: "We couldn't build your export."
                    )
                }
            }
        }
    }

    fun clearImageCache() {
        if (_uiState.value.isClearing) return
        _uiState.update { it.copy(isClearing = true, message = null) }

        viewModelScope.launch {
            try {
                settingsRepository.clearImageCache()
                _uiState.update {
                    it.copy(isClearing = false, message = "Image cache cleared.")
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isClearing = false,
                        message = error.message ?: "We couldn't clear the cache."
                    )
                }
            }
        }
    }

    fun onFileShared() = _uiState.update { it.copy(exportFile = null) }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}

@Composable
fun DataSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DataSettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val shareTitle = stringResource(R.string.settings_data_share_title)

    LaunchedEffect(state.exportFile, shareTitle) {
        val file = state.exportFile ?: return@LaunchedEffect
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
        if (uri != null) {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(
                    Intent.createChooser(
                        share,
                        shareTitle
                    )
                )
            }
        }
        viewModel.onFileShared()
    }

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
            ScreenHeader(title = stringResource(R.string.settings_data), onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_data_export_note),
                    style = MaterialTheme.typography.bodyMedium
                )

                Button(
                    onClick = viewModel::export,
                    enabled = !state.isExporting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (state.isExporting) {
                            stringResource(R.string.settings_data_exporting)
                        } else {
                            stringResource(R.string.settings_data_export)
                        }
                    )
                }

                SettingsDivider()

                Text(
                    text = stringResource(R.string.settings_data_cache_note),
                    style = MaterialTheme.typography.bodyMedium
                )

                OutlinedButton(
                    onClick = viewModel::clearImageCache,
                    enabled = !state.isClearing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (state.isClearing) {
                            stringResource(R.string.settings_data_clearing)
                        } else {
                            stringResource(R.string.settings_data_clear_cache)
                        }
                    )
                }
            }
        }
    }
}
