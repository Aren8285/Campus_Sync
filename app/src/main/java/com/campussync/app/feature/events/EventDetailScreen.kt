package com.campussync.app.feature.events

import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.Icons
import com.campussync.app.core.sharing.SharedContent
import com.campussync.app.core.sharing.ShareSheet
import com.campussync.app.core.ui.components.BusyButtonContent
import com.campussync.app.core.ui.components.AnimatedUiState
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.notifications.EventReminderScheduler
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.RemoteImage
import com.campussync.app.core.ui.components.ReportDialog
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.EventRegistration
import com.campussync.app.data.model.EventVisibility
import com.campussync.app.data.model.ReportReason
import com.campussync.app.data.model.ReportTarget
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class EventDetailContent(
    val event: CampusEvent,
    val profile: UserProfile,
    val isRegistered: Boolean,
    val registrationLoaded: Boolean,
    val registrations: List<EventRegistration>
) {
    val isHost: Boolean get() = event.isHost(profile.uid)
    val canManage: Boolean get() = event.canManage(profile)
}

@HiltViewModel
class EventDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val eventRepository: EventRepository,
    private val safetyRepository: SafetyRepository,
    private val reminders: EventReminderScheduler
) : ViewModel() {

    private val eventId: String =
        savedStateHandle.get<String>(Routes.EventIdArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<EventDetailContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<EventDetailContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private var profile: UserProfile? = null
    private var event: CampusEvent? = null
    private var isRegistered = false
    private var registrations = emptyList<EventRegistration>()
    private var registrationLoaded = false
    private var loadJob: Job? = null
    private var eventJob: Job? = null
    private var registrationJob: Job? = null
    private var registrationsJob: Job? = null

    init {
        load()
    }

    fun load() {
        if (eventId.isBlank()) {
            _uiState.value = UiState.Error("This event link is invalid.")
            return
        }

        loadJob?.cancel()
        eventJob?.cancel()
        registrationJob?.cancel()
        registrationsJob?.cancel()
        registrationsJob = null
        event = null
        isRegistered = false
        registrationLoaded = false
        registrations = emptyList()
        _uiState.value = UiState.Loading

        loadJob = viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loaded = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening events.")
                profile = loaded
                startObserving()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this event."
                )
            }
        }
    }

    fun register() = changeRegistration(join = true)

    fun unregister() = changeRegistration(join = false)

    fun setRegistrationOpen(open: Boolean) {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                eventRepository.setRegistrationOpen(eventId, open)
                _message.value = if (open) "Registration is open." else "Registration is closed."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't change registration."
            } finally {
                _busy.value = false
            }
        }
    }

    fun deleteEvent() {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                eventRepository.deleteEvent(eventId)
                reminders.cancel(eventId)
                _deleted.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't delete this event."
            } finally {
                _busy.value = false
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

    fun report(reason: ReportReason, details: String) {
        val hostId = event?.hostId.orEmpty()
        if (hostId.isBlank()) return

        viewModelScope.launch {
            try {
                safetyRepository.report(
                    target = ReportTarget.Event,
                    targetId = eventId,
                    reportedUserId = hostId,
                    reason = reason,
                    details = details
                )
                _message.value = "Thanks. Your report was sent."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't send your report."
            }
        }
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun changeRegistration(join: Boolean) {
        if (_busy.value) return
        val currentProfile = profile ?: return

        _busy.value = true

        viewModelScope.launch {
            try {
                if (join) {
                    eventRepository.register(eventId, currentProfile)
                    // Local reminders, so registration works without a server.
                    event?.let(reminders::schedule)
                } else {
                    eventRepository.unregister(eventId)
                    reminders.cancel(eventId)
                }
                isRegistered = join
                registrationLoaded = true
                publish()
                _message.value = if (join) "You're registered. Your ticket is ready." else "Registration cancelled."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your registration."
            } finally {
                _busy.value = false
            }
        }
    }

    private fun startObserving() {
        eventJob = viewModelScope.launch {
            try {
                eventRepository.observeEvent(eventId).collect { value ->
                    if (value == null) {
                        _uiState.value = UiState.Error("This event is no longer available.")
                    } else {
                        event = value
                        if (value.isHost(profile?.uid.orEmpty())) {
                            observeRegistrations()
                        }
                        publish()
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this event."
                )
            }
        }

        registrationJob = viewModelScope.launch {
            try {
                eventRepository.observeMyRegistration(eventId).collect { value ->
                    isRegistered = value
                    registrationLoaded = true
                    publish()
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(error.message ?: "We couldn't load your registration.")
            }
        }
    }

    private fun observeRegistrations() {
        if (registrationsJob != null) return

        registrationsJob = viewModelScope.launch {
            try {
                eventRepository.observeRegistrations(eventId).collect { value ->
                    registrations = value
                    publish()
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load the registered students."
            }
        }
    }

    private fun publish() {
        val currentProfile = profile ?: return
        val currentEvent = event ?: return

        _uiState.value = UiState.Success(
            EventDetailContent(
                event = currentEvent,
                profile = currentProfile,
                isRegistered = isRegistered,
                registrationLoaded = registrationLoaded,
                registrations = registrations
            )
        )
    }
}

@Composable
fun EventDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenTicket: (String) -> Unit,
    onOpenScanner: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EventDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var reportOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    val shareEvent = (state as? UiState.Success)?.data?.event
    if (shareOpen && shareEvent != null) ShareSheet(SharedContent.from(shareEvent), onDismiss = { shareOpen = false })
    val context = LocalContext.current

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(deleted) {
        if (deleted) onBack()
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
            ScreenHeader(
                title = (state as? UiState.Success)?.data?.event?.title.orEmpty()
                    .ifBlank { "Event" },
                onBack = onBack,
                actions = {
                    IconButton(onClick = { shareOpen = true }, enabled = shareEvent != null) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Share event")
                    }
                }
            )

            AnimatedUiState(state, modifier = Modifier.weight(1f)) { animatedState ->
                when (val detailState = animatedState) {
                    UiState.Loading -> LoadingView(
                        modifier = Modifier.fillMaxSize(),
                        message = "Loading this event..."
                    )

                    is UiState.Error -> ErrorView(
                        modifier = Modifier.fillMaxSize(),
                        message = detailState.message,
                        onRetry = viewModel::load
                    )

                    UiState.Empty -> Unit

                    is UiState.Success -> {
                        val content = detailState.data
                        val event = content.event

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (event.bannerUrl.isNotBlank()) {
                                item(key = "banner") {
                                    RemoteImage(
                                        url = event.bannerUrl,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(200.dp)
                                            .clip(MaterialTheme.shapes.medium)
                                    )
                                }
                            }

                            item(key = "title") {
                                Text(
                                    text = event.title.ifBlank { "Untitled event" },
                                    style = MaterialTheme.typography.headlineSmall
                                )
                            }

                            item(key = "chips") {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TagChip(text = event.category.label)
                                    if (event.visibility == EventVisibility.Public) {
                                        TagChip(text = "All colleges")
                                    }
                                    if (!event.registrationOpen) {
                                        TagChip(text = "Registration closed")
                                    }
                                }
                            }

                            item(key = "countdown") {
                                EventCountdown(startsAt = event.startsAt, endsAt = event.endsAt)
                            }

                            item(key = "when") {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = formatEventRange(event.startsAt, event.endsAt),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    if (event.venue.isNotBlank()) {
                                        Text(
                                            text = event.venue,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "Hosted by ${event.hostName.ifBlank { "Student" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (event.visibility == EventVisibility.Public &&
                                        event.collegeName.isNotBlank()
                                    ) {
                                        Text(
                                            text = event.collegeName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (event.description.isNotBlank()) {
                                item(key = "description") {
                                    Text(
                                        text = event.description,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }

                            item(key = "divider") {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }

                            item(key = "registration") {
                                RegistrationBlock(
                                    content = content,
                                    busy = busy,
                                    onRegister = viewModel::register,
                                    onUnregister = viewModel::unregister
                                )
                            }

                            if (!content.isHost && content.isRegistered) {
                                item(key = "ticket") {
                                    OutlinedButton(
                                        onClick = { onOpenTicket(event.id) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(text = "My ticket")
                                    }
                                }
                            }

                            if (!event.hasEnded()) {
                                item(key = "calendar") {
                                    OutlinedButton(
                                        onClick = {
                                            val opened = runCatching {
                                                context.startActivity(calendarIntent(event))
                                            }.isSuccess

                                            if (!opened) {
                                                viewModel.showMessage(
                                                    "No calendar app is available on this device."
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(text = "Add to calendar")
                                    }
                                }
                            }

                            if (content.canManage) {
                                item(key = "host-actions") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = if (content.isHost) "Host controls" else "Admin controls",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { onEdit(event.id) },
                                                enabled = !busy
                                            ) {
                                                Text(text = "Edit")
                                            }
                                            if (content.isHost) OutlinedButton(
                                                onClick = {
                                                    viewModel.setRegistrationOpen(!event.registrationOpen)
                                                },
                                                enabled = !busy
                                            ) {
                                                Text(
                                                    text = if (event.registrationOpen) {
                                                        "Close registration"
                                                    } else {
                                                        "Open registration"
                                                    }
                                                )
                                            }
                                        }
                                        if (content.isHost) OutlinedButton(
                                            onClick = { onOpenScanner(event.id) },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(text = "Scan tickets")
                                        }
                                        TextButton(
                                            onClick = { confirmDelete = true },
                                            enabled = !busy
                                        ) {
                                            Text(text = "Delete event")
                                        }
                                    }
                                }

                                if (content.registrations.isNotEmpty()) {
                                    item(key = "registrations-title") {
                                        Column {
                                            Text(
                                                text = "Registered students",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = "${content.registrations.count { it.checkedIn }} / " +
                                                    "${event.registeredCount} checked in",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    items(content.registrations, key = { it.uid }) { student ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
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
                                                    onClick = {
                                                        viewModel.setCheckedIn(
                                                            uid = student.uid,
                                                            checkedIn = false
                                                        )
                                                    },
                                                    enabled = !busy
                                                ) {
                                                    Text(text = "Undo")
                                                }
                                            } else {
                                                OutlinedButton(
                                                    onClick = {
                                                        viewModel.setCheckedIn(
                                                            uid = student.uid,
                                                            checkedIn = true
                                                        )
                                                    },
                                                    enabled = !busy
                                                ) {
                                                    Text(text = "Check in")
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                item(key = "report") {
                                    TextButton(onClick = { reportOpen = true }) {
                                        Text(text = "Report event")
                                    }
                                }
                            }
                        }
                    }
                }

            }
        }
    }

    if (reportOpen) {
        ReportDialog(
            title = "Report event",
            onDismiss = { reportOpen = false },
            onSubmit = { reason, details ->
                viewModel.report(reason, details)
                reportOpen = false
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(text = "Delete this event?") },
            text = { Text(text = "The event and its details will be removed for everyone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteEvent()
                    }
                ) {
                    Text(text = "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }
}

@Composable
private fun RegistrationBlock(
    content: EventDetailContent,
    busy: Boolean,
    onRegister: () -> Unit,
    onUnregister: () -> Unit
) {
    val event = content.event

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = goingLabel(event),
            style = MaterialTheme.typography.titleSmall
        )

        when {
            content.isHost -> Text(
                text = if (event.registrationOpen) {
                    "Registration is open."
                } else {
                    "Registration is closed."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            event.hasEnded() -> Text(
                text = "This event has ended.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            !content.registrationLoaded -> BusyButtonContent(true, "Checking registration…")

            content.isRegistered -> Button(
                onClick = onUnregister,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                BusyButtonContent(busy, if (busy) "Cancelling…" else "Unregister")
            }

            !event.registrationOpen -> Text(
                text = "Registration is closed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            event.isFull -> Text(
                text = "This event is full.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            else -> Button(
                onClick = onRegister,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                BusyButtonContent(busy, if (busy) "Registering…" else "Register")
            }
        }
    }
}

/** Counts down to the start, then says "Live now" until the end time. */
@Composable
fun EventCountdown(
    startsAt: Long,
    endsAt: Long,
    modifier: Modifier = Modifier
) {
    var now by remember(startsAt, endsAt) { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(startsAt, endsAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val label = when {
        startsAt <= 0L -> "Date to be announced"
        now < startsAt -> "Starts in ${formatEventCountdown(startsAt - now)}"
        endsAt > 0L && now > endsAt -> "Ended"
        else -> "Live now"
    }

    Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
    )
}

private fun calendarIntent(event: CampusEvent): Intent =
    Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.startsAt)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endsAt)
        putExtra(CalendarContract.Events.TITLE, event.title)
        putExtra(CalendarContract.Events.EVENT_LOCATION, event.venue)
        putExtra(CalendarContract.Events.DESCRIPTION, event.description)
    }
