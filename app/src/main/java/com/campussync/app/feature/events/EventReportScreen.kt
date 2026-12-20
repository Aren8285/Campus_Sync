package com.campussync.app.feature.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.AnimatedUiState
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.EventRegistration
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class EventReportContent(
    val event: CampusEvent,
    val registrations: List<EventRegistration>
) {
    val registered: Long get() = event.registeredCount

    val checkedIn: Long get() = registrations.count { it.checkedIn }.toLong()

    val noShows: Long get() = (registered - checkedIn).coerceAtLeast(0L)

    /** Whole-number attendance rate; 0 when nobody registered. */
    val attendancePercent: Int
        get() = if (registered > 0L) ((checkedIn * 100L) / registered).toInt() else 0
}

@HiltViewModel
class EventReportViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val eventRepository: EventRepository
) : ViewModel() {

    private val eventId: String =
        savedStateHandle.get<String>(Routes.EventIdArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<EventReportContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<EventReportContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var profile: UserProfile? = null
    private var event: CampusEvent? = null
    private var registrations = emptyList<EventRegistration>()
    private var observeJob: Job? = null

    init {
        load()
    }

    fun load() {
        observeJob?.cancel()

        if (eventId.isBlank()) {
            _uiState.value = UiState.Error("This event link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        observeJob = viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loadedProfile = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening reports.")
                val loadedEvent = eventRepository.getEvent(eventId)
                    ?: throw AppException("This event is no longer available.")
                if (!loadedEvent.isHost(loadedProfile.uid)) {
                    throw AppException("Only the event host can see this report.")
                }

                profile = loadedProfile
                event = loadedEvent

                combine(
                    eventRepository.observeEvent(eventId),
                    eventRepository.observeRegistrations(eventId)
                ) { currentEvent, currentRegistrations ->
                    currentEvent to currentRegistrations
                }.collect { (currentEvent, currentRegistrations) ->
                    if (currentEvent == null) {
                        _uiState.value = UiState.Error("This event is no longer available.")
                    } else {
                        event = currentEvent
                        registrations = currentRegistrations
                        publish()
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this report."
                )
            }
        }
    }

    /** Host only. Rules reject this for every other account. */
    fun setCheckedIn(uid: String, checkedIn: Boolean) {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                eventRepository.setCheckedIn(eventId, uid, checkedIn)
                _message.value = if (checkedIn) "Checked in." else "Check-in undone."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update this check-in."
            } finally {
                _busy.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun publish() {
        val currentEvent = event ?: return
        if (profile == null) return

        _uiState.value = UiState.Success(
            EventReportContent(
                event = currentEvent,
                registrations = registrations
            )
        )
    }
}

@Composable
fun EventReportScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EventReportViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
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
            ScreenHeader(title = "Event report", onBack = onBack)

            AnimatedUiState(state, modifier = Modifier.weight(1f)) { animatedState ->
                when (val reportState = animatedState) {
                    UiState.Loading -> LoadingView(
                        modifier = Modifier.fillMaxSize(),
                        message = "Building the report..."
                    )

                    is UiState.Error -> ErrorView(
                        modifier = Modifier.fillMaxSize(),
                        message = reportState.message,
                        onRetry = viewModel::load
                    )

                    UiState.Empty -> EmptyView(
                        modifier = Modifier.fillMaxSize(),
                        message = "No attendance data yet."
                    )

                    is UiState.Success -> ReportBody(
                        content = reportState.data,
                        busy = busy,
                        onSetCheckedIn = viewModel::setCheckedIn,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportBody(
    content: EventReportContent,
    busy: Boolean,
    onSetCheckedIn: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val event = content.event

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "event-title") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = event.title.ifBlank { "Untitled event" },
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = formatEventRange(event.startsAt, event.endsAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (event.venue.isNotBlank()) {
                    Text(
                        text = event.venue,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "stats-1") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    label = "Registered",
                    value = content.registered.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Showed up",
                    value = content.checkedIn.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "stats-2") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    label = "No-shows",
                    value = content.noShows.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Attendance",
                    value = "${content.attendancePercent}%",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (event.capacity > 0L) {
            item(key = "capacity") {
                Text(
                    text = "${content.registered} of ${event.capacity} seats filled",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "attendees-title") {
            Text(
                text = "Attendees",
                style = MaterialTheme.typography.titleSmall
            )
        }

        if (content.registrations.isEmpty()) {
            item(key = "no-attendees") {
                Text(
                    text = "No one has registered yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(content.registrations, key = { it.uid }) { student ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = student.name.ifBlank { "Student" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "@${student.username}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (student.checkedIn) {
                    TagChip(text = "Checked in")
                    TextButton(
                        onClick = { onSetCheckedIn(student.uid, false) },
                        enabled = !busy
                    ) {
                        Text(text = "Undo")
                    }
                } else {
                    OutlinedButton(
                        onClick = { onSetCheckedIn(student.uid, true) },
                        enabled = !busy
                    ) {
                        Text(text = "Check in")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}
