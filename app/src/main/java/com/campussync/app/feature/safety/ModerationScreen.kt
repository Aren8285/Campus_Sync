package com.campussync.app.feature.safety

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.ModerationReport
import com.campussync.app.data.model.ReportStatus
import com.campussync.app.data.model.SosAlert
import com.campussync.app.data.model.SosStatus
import com.campussync.app.domain.repository.ModerationCursor
import com.campussync.app.domain.repository.ModerationRepository
import com.campussync.app.domain.repository.SosCursor
import com.campussync.app.domain.repository.SosRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModerationUiState(
    val reports: UiState<List<ModerationReport>> = UiState.Loading,
    val hasMoreReports: Boolean = false,
    val isLoadingMoreReports: Boolean = false,
    val history: UiState<List<SosAlert>> = UiState.Loading,
    val hasMoreHistory: Boolean = false,
    val isLoadingMoreHistory: Boolean = false,
    val busyReportId: String? = null,
    val error: String? = null
)

@HiltViewModel
class ModerationViewModel @Inject constructor(
    private val moderationRepository: ModerationRepository,
    private val sosRepository: SosRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ModerationUiState())
    val uiState: StateFlow<ModerationUiState> = _uiState.asStateFlow()

    private var reportCursor: ModerationCursor? = null
    private var historyCursor: SosCursor? = null

    init {
        loadReports()
        loadHistory()
    }

    fun loadReports() {
        _uiState.update { it.copy(reports = UiState.Loading, error = null) }

        viewModelScope.launch {
            try {
                val page = moderationRepository.getReports(null)
                reportCursor = page.next
                _uiState.update {
                    it.copy(
                        reports = if (page.reports.isEmpty()) {
                            UiState.Empty
                        } else {
                            UiState.Success(page.reports)
                        },
                        hasMoreReports = page.next != null
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        reports = UiState.Error(
                            error.message ?: "We couldn't load reports."
                        )
                    )
                }
            }
        }
    }

    fun loadMoreReports() {
        val cursor = reportCursor ?: return
        if (_uiState.value.isLoadingMoreReports) return

        _uiState.update { it.copy(isLoadingMoreReports = true) }

        viewModelScope.launch {
            try {
                val page = moderationRepository.getReports(cursor)
                reportCursor = page.next
                _uiState.update { state ->
                    val existing = (state.reports as? UiState.Success)?.data.orEmpty()
                    state.copy(
                        reports = UiState.Success(existing + page.reports),
                        hasMoreReports = page.next != null,
                        isLoadingMoreReports = false
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isLoadingMoreReports = false,
                        error = error.message ?: "We couldn't load more reports."
                    )
                }
            }
        }
    }

    fun loadHistory() {
        _uiState.update { it.copy(history = UiState.Loading) }

        viewModelScope.launch {
            try {
                val page = sosRepository.getHistory(null)
                historyCursor = page.next
                _uiState.update {
                    it.copy(
                        history = if (page.alerts.isEmpty()) {
                            UiState.Empty
                        } else {
                            UiState.Success(page.alerts)
                        },
                        hasMoreHistory = page.next != null
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        history = UiState.Error(
                            error.message ?: "We couldn't load SOS history."
                        )
                    )
                }
            }
        }
    }

    fun loadMoreHistory() {
        val cursor = historyCursor ?: return
        if (_uiState.value.isLoadingMoreHistory) return

        _uiState.update { it.copy(isLoadingMoreHistory = true) }

        viewModelScope.launch {
            try {
                val page = sosRepository.getHistory(cursor)
                historyCursor = page.next
                _uiState.update { state ->
                    val existing = (state.history as? UiState.Success)?.data.orEmpty()
                    state.copy(
                        history = UiState.Success(existing + page.alerts),
                        hasMoreHistory = page.next != null,
                        isLoadingMoreHistory = false
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isLoadingMoreHistory = false,
                        error = error.message ?: "We couldn't load more SOS history."
                    )
                }
            }
        }
    }

    fun updateReport(reportId: String, status: ReportStatus, note: String) {
        if (_uiState.value.busyReportId != null) return

        _uiState.update { it.copy(busyReportId = reportId, error = null) }

        viewModelScope.launch {
            try {
                moderationRepository.updateReport(reportId, status, note)
                _uiState.update { it.copy(busyReportId = null) }
                loadReports()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        busyReportId = null,
                        error = error.message ?: "We couldn't update this report."
                    )
                }
            }
        }
    }
}

@Composable
fun ModerationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ModerationViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pendingReport by remember { mutableStateOf<ModerationReport?>(null) }
    var pendingStatus by remember { mutableStateOf(ReportStatus.Reviewed) }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "Moderation", onBack = onBack)

        PrimaryTabRow(selectedTabIndex = tab) {
            MODERATION_TABS.forEachIndexed { index, label ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(text = label) }
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            when (tab) {
                0 -> ReportsTab(
                    state = state,
                    onReviewed = { report -> pendingReport = report; pendingStatus = ReportStatus.Reviewed },
                    onDismissed = { report -> pendingReport = report; pendingStatus = ReportStatus.Dismissed },
                    onLoadMore = viewModel::loadMoreReports,
                    onRetry = viewModel::loadReports
                )

                1 -> GhostReportsTab()

                else -> SosHistoryTab(
                    state = state,
                    onLoadMore = viewModel::loadMoreHistory,
                    onRetry = viewModel::loadHistory
                )
            }
        }
    }

    val report = pendingReport
    if (report != null) {
        ResolutionDialog(
            report = report,
            status = pendingStatus,
            onDismiss = { pendingReport = null },
            onSubmit = { note ->
                viewModel.updateReport(report.id, pendingStatus, note)
                pendingReport = null
            }
        )
    }
}

@Composable
private fun ReportsTab(
    state: ModerationUiState,
    onReviewed: (ModerationReport) -> Unit,
    onDismissed: (ModerationReport) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit
) {
    when (val reportsState = state.reports) {
        UiState.Loading -> LoadingView(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            message = "Loading reports..."
        )

        is UiState.Error -> ErrorView(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            message = reportsState.message,
            onRetry = onRetry
        )

        UiState.Empty -> EmptyView(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            message = "No reports for your college. Old reports without a college can't be listed."
        )

        is UiState.Success -> {
            reportsState.data.forEach { report ->
                ReportCard(
                    report = report,
                    busy = state.busyReportId == report.id,
                    onReviewed = { onReviewed(report) },
                    onDismissed = { onDismissed(report) }
                )
            }

            if (state.hasMoreReports) {
                if (state.isLoadingMoreReports) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    OutlinedButton(
                        onClick = onLoadMore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Load more")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportCard(
    report: ModerationReport,
    busy: Boolean,
    onReviewed: () -> Unit,
    onDismissed: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${report.targetLabel}: ${report.targetId}",
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = report.status.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = report.reasonLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = report.details.ifBlank { "No details were given." },
                style = MaterialTheme.typography.bodyMedium
            )

            report.createdAt?.let { createdAt ->
                Text(
                    text = DateUtils.getRelativeTimeSpanString(createdAt).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (report.resolutionNote.isNotBlank()) {
                Text(
                    text = "Note: ${report.resolutionNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (report.status == ReportStatus.Open) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onReviewed, enabled = !busy) {
                        Text(text = "Reviewed")
                    }
                    OutlinedButton(onClick = onDismissed, enabled = !busy) {
                        Text(text = "Dismiss")
                    }
                }
            }
        }
    }
}

@Composable
private fun GhostReportsTab() {
    Text(
        text = "Ghost reports",
        style = MaterialTheme.typography.titleMedium
    )
    Text(
        text = "Anonymous board items that collect three or more reports are handled " +
            "inside the board where they were posted. Open the board, open the thread, " +
            "and use its moderator tools to hide or delete the item.",
        style = MaterialTheme.typography.bodyMedium
    )
    Text(
        text = "There is no separate ghost report queue here, so nothing is duplicated.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SosHistoryTab(
    state: ModerationUiState,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit
) {
    when (val historyState = state.history) {
        UiState.Loading -> LoadingView(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            message = "Loading SOS history..."
        )

        is UiState.Error -> ErrorView(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            message = historyState.message,
            onRetry = onRetry
        )

        UiState.Empty -> EmptyView(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            message = "No resolved or cancelled alerts yet."
        )

        is UiState.Success -> {
            historyState.data.forEach { alert ->
                HistoryCard(alert = alert)
            }

            if (state.hasMoreHistory) {
                if (state.isLoadingMoreHistory) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    OutlinedButton(
                        onClick = onLoadMore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Load more")
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(alert: SosAlert) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = alert.userName.ifBlank { "Student" },
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = alert.status.label,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            alert.updatedAt?.let { updatedAt ->
                Text(
                    text = DateUtils.getRelativeTimeSpanString(updatedAt).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = alert.locationNote.ifBlank { "No location note." },
                style = MaterialTheme.typography.bodyMedium
            )

            if (alert.status == SosStatus.Resolved && alert.acknowledgedByName.isNotBlank()) {
                Text(
                    text = "Resolved by ${alert.acknowledgedByName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ResolutionDialog(
    report: ModerationReport,
    status: ReportStatus,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Mark report ${status.label.lowercase()}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${report.targetLabel}: ${report.targetId}",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 200) note = it },
                    label = { Text(text = "Resolution note (optional)") },
                    supportingText = { Text(text = "${note.length}/200") },
                    minLines = 2
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(note) }) {
                Text(text = "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        }
    )
}

private val MODERATION_TABS = listOf("Reports", "Ghost reports", "SOS history")
