package com.campussync.app.feature.safety

import android.text.format.DateUtils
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.campussync.app.data.model.CampusAlert
import com.campussync.app.data.model.CampusAlertSeverity
import com.campussync.app.data.model.SosAlert
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.CampusAlertCursor
import com.campussync.app.domain.repository.CampusAlertRepository
import com.campussync.app.domain.repository.CollegeRepository
import com.campussync.app.domain.repository.SosRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the hub needs beyond the two lists. */
data class SafetyHub(
    val isModerator: Boolean = false,
    val collegeSecurityPhone: String = "",
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = ""
)

data class SafetyUiState(
    val hub: UiState<SafetyHub> = UiState.Loading,
    val campusAlerts: UiState<List<CampusAlert>> = UiState.Loading,
    val hasMoreAlerts: Boolean = false,
    val isLoadingMoreAlerts: Boolean = false,
    val activeAlerts: UiState<List<SosAlert>> = UiState.Loading,
    val busyAlertId: String? = null,
    val actionError: String? = null
)

@HiltViewModel
class SafetyViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val collegeRepository: CollegeRepository,
    private val campusAlertRepository: CampusAlertRepository,
    private val sosRepository: SosRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SafetyUiState())
    val uiState: StateFlow<SafetyUiState> = _uiState.asStateFlow()

    private var alertCursor: CampusAlertCursor? = null
    private var observingAlerts = false

    init {
        load()
    }

    fun load() {
        val uid = authRepository.currentUser()?.uid
        if (uid == null) {
            _uiState.update {
                it.copy(hub = UiState.Error("You're signed out. Please log in again."))
            }
            return
        }

        _uiState.update {
            it.copy(hub = UiState.Loading, activeAlerts = UiState.Loading, actionError = null)
        }

        viewModelScope.launch {
            try {
                val profile = userRepository.getUser(uid)
                if (profile == null) {
                    _uiState.update { it.copy(hub = UiState.Empty) }
                    return@launch
                }

                val college = try {
                    collegeRepository.getCollege(profile.collegeId)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    null
                }

                _uiState.update {
                    it.copy(
                        hub = UiState.Success(
                            SafetyHub(
                                isModerator = profile.isModerator,
                                collegeSecurityPhone = college?.securityPhone.orEmpty(),
                                emergencyContactName = profile.emergencyContactName,
                                emergencyContactPhone = profile.emergencyContactPhone
                            )
                        )
                    )
                }

                loadCampusAlerts()

                if (profile.isModerator && !observingAlerts) {
                    observingAlerts = true
                    observeAlerts()
                } else if (!profile.isModerator) {
                    _uiState.update { it.copy(activeAlerts = UiState.Success(emptyList())) }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        hub = UiState.Error(
                            error.message ?: "We couldn't load the safety hub."
                        )
                    )
                }
            }
        }
    }

    fun retry() = load()

    fun loadMoreAlerts() {
        val cursor = alertCursor ?: return
        if (_uiState.value.isLoadingMoreAlerts) return

        _uiState.update { it.copy(isLoadingMoreAlerts = true) }

        viewModelScope.launch {
            try {
                val page = campusAlertRepository.getAlerts(cursor)
                alertCursor = page.next
                _uiState.update { state ->
                    val existing = (state.campusAlerts as? UiState.Success)?.data.orEmpty()
                    state.copy(
                        campusAlerts = UiState.Success(existing + page.alerts),
                        hasMoreAlerts = page.next != null,
                        isLoadingMoreAlerts = false
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isLoadingMoreAlerts = false,
                        actionError = error.message ?: "We couldn't load more campus alerts."
                    )
                }
            }
        }
    }

    fun acknowledge(alertId: String) = act(alertId) { sosRepository.acknowledge(alertId) }

    fun resolve(alertId: String) = act(alertId) { sosRepository.resolve(alertId) }

    fun clearActionError() {
        _uiState.update { it.copy(actionError = null) }
    }

    private fun act(alertId: String, block: suspend () -> Unit) {
        if (_uiState.value.busyAlertId != null) return

        _uiState.update { it.copy(busyAlertId = alertId, actionError = null) }

        viewModelScope.launch {
            try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        actionError = error.message ?: "That action didn't go through."
                    )
                }
            } finally {
                _uiState.update { it.copy(busyAlertId = null) }
            }
        }
    }

    private suspend fun loadCampusAlerts() {
        _uiState.update { it.copy(campusAlerts = UiState.Loading) }
        try {
            val page = campusAlertRepository.getAlerts(null)
            alertCursor = page.next
            _uiState.update {
                it.copy(
                    campusAlerts = if (page.alerts.isEmpty()) {
                        UiState.Empty
                    } else {
                        UiState.Success(page.alerts)
                    },
                    hasMoreAlerts = page.next != null
                )
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            _uiState.update {
                it.copy(
                    campusAlerts = UiState.Error(
                        error.message ?: "We couldn't load campus alerts."
                    )
                )
            }
        }
    }

    private fun observeAlerts() {
        viewModelScope.launch {
            sosRepository.observeOpenAlerts()
                .catch { error ->
                    observingAlerts = false
                    _uiState.update {
                        it.copy(
                            activeAlerts = UiState.Error(
                                error.message ?: "We couldn't load SOS alerts."
                            )
                        )
                    }
                }
                .collect { alerts ->
                    _uiState.update { state ->
                        state.copy(
                            activeAlerts = if (alerts.isEmpty()) {
                                UiState.Empty
                            } else {
                                UiState.Success(alerts)
                            }
                        )
                    }
                }
        }
    }
}

@Composable
fun SafetyScreen(
    onBack: () -> Unit,
    onOpenSos: () -> Unit,
    onOpenModeration: () -> Unit,
    onCreateCampusAlert: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SafetyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "Safety", onBack = onBack)

        when (val hubState = state.hub) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Loading safety tools..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = hubState.message,
                onRetry = viewModel::retry
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "Your profile isn't set up yet."
            )

            is UiState.Success -> {
                val hub = hubState.data
                val activeCount = (state.activeAlerts as? UiState.Success)?.data
                    ?.count { it.status == com.campussync.app.data.model.SosStatus.Active }
                    ?: 0

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SafetyDisclaimer()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = onOpenSos,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(text = "Open Campus SOS")
                        }

                        if (hub.isModerator) {
                            OutlinedButton(
                                onClick = onOpenModeration,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = "Moderation")
                            }
                        }
                    }

                    if (hub.isModerator && activeCount > 0) {
                        Text(
                            text = "$activeCount active SOS alert${if (activeCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    EmergencyNumbersCard(
                        securityPhone = hub.collegeSecurityPhone,
                        emergencyContactName = hub.emergencyContactName,
                        emergencyContactPhone = hub.emergencyContactPhone
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Campus alerts",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (hub.isModerator) {
                            TextButton(onClick = onCreateCampusAlert) {
                                Text(text = "Post alert")
                            }
                        }
                    }

                    when (val alertsState = state.campusAlerts) {
                        UiState.Loading -> LoadingView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp),
                            message = "Loading campus alerts..."
                        )

                        is UiState.Error -> ErrorView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            message = alertsState.message,
                            onRetry = viewModel::retry
                        )

                        UiState.Empty -> Text(
                            text = "No campus alerts right now.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        is UiState.Success -> Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            alertsState.data.forEach { alert ->
                                CampusAlertCard(alert = alert)
                            }

                            if (state.hasMoreAlerts) {
                                if (state.isLoadingMoreAlerts) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = viewModel::loadMoreAlerts,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(text = "Load more")
                                    }
                                }
                            }
                        }
                    }

                    if (hub.isModerator) {
                        HorizontalDivider()
                        Text(
                            text = "Active SOS alerts",
                            style = MaterialTheme.typography.titleMedium
                        )

                        when (val activeState = state.activeAlerts) {
                            UiState.Loading -> LoadingView(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                message = "Listening for SOS alerts..."
                            )

                            is UiState.Error -> ErrorView(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                message = activeState.message,
                                onRetry = viewModel::retry
                            )

                            UiState.Empty -> Text(
                                text = "No open SOS alerts.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            is UiState.Success -> Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                activeState.data.forEach { alert ->
                                    SosAlertCard(
                                        alert = alert,
                                        busy = state.busyAlertId == alert.id,
                                        onAcknowledge = { viewModel.acknowledge(alert.id) },
                                        onResolve = { viewModel.resolve(alert.id) }
                                    )
                                }
                            }
                        }
                    }

                    state.actionError?.let { error ->
                        Text(
                            text = error,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmergencyNumbersCard(
    securityPhone: String,
    emergencyContactName: String,
    emergencyContactPhone: String
) {
    val context = LocalContext.current

    val numbers = buildList {
        add("Emergency" to "112")
        add("Police" to "100")
        add("Ambulance" to "108")
        add("Women helpline" to "1091")
        if (securityPhone.isNotBlank()) add("Campus security" to securityPhone)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Emergency numbers",
                style = MaterialTheme.typography.titleMedium
            )

            numbers.forEach { (label, number) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(text = label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = number,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { dialNumber(context, number) }) {
                        Text(text = "Call")
                    }
                }
            }

            if (emergencyContactPhone.isNotBlank()) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = emergencyContactName.ifBlank { "Your emergency contact" },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = emergencyContactPhone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { dialNumber(context, emergencyContactPhone) }) {
                        Text(text = "Call")
                    }
                }
            }

            Text(
                text = "Your college can add its own security number in the Firebase console.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CampusAlertCard(alert: CampusAlert) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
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
                    text = if (alert.severity == CampusAlertSeverity.Urgent) {
                        "URGENT"
                    } else {
                        alert.severity.label.uppercase()
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (alert.severity == CampusAlertSeverity.Urgent) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Normal
                    }
                )
                alert.createdAt?.let { createdAt ->
                    Text(
                        text = DateUtils.getRelativeTimeSpanString(createdAt).toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = alert.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (alert.severity == CampusAlertSeverity.Urgent) {
                    FontWeight.Bold
                } else {
                    FontWeight.Normal
                }
            )

            Text(text = alert.body, style = MaterialTheme.typography.bodyMedium)

            Text(
                text = "By ${alert.authorName.ifBlank { "college security" }}" +
                    if (alert.authorBadge.isNotBlank()) " • ${alert.authorBadge}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SosAlertCard(
    alert: SosAlert,
    busy: Boolean,
    onAcknowledge: () -> Unit,
    onResolve: () -> Unit
) {
    val context = LocalContext.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            if (alert.status == com.campussync.app.data.model.SosStatus.Active) 2.dp else 1.dp,
            MaterialTheme.colorScheme.primary
        )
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
                    text = alert.userName.ifBlank { "Student" },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = alert.status.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = if (alert.username.isBlank()) "@unknown" else "@${alert.username}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            alert.createdAt?.let { createdAt ->
                Text(
                    text = "Sent " +
                        DateUtils.getRelativeTimeSpanString(createdAt).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = alert.locationNote.ifBlank { "No location note." },
                style = MaterialTheme.typography.bodyMedium
            )

            if (alert.phone.isNotBlank()) {
                Text(
                    text = "Phone: ${alert.phone}",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alert.hasLocation) {
                    OutlinedButton(onClick = { openAlertInMaps(context, alert) }) {
                        Text(text = "Open in Maps")
                    }
                }

                Button(
                    onClick = onAcknowledge,
                    enabled = !busy && alert.status == com.campussync.app.data.model.SosStatus.Active
                ) {
                    Text(text = if (busy) "Saving..." else "Acknowledge")
                }

                OutlinedButton(
                    onClick = onResolve,
                    enabled = !busy &&
                        alert.status == com.campussync.app.data.model.SosStatus.Acknowledged
                ) {
                    Text(text = "Resolve")
                }
            }
        }
    }
}
