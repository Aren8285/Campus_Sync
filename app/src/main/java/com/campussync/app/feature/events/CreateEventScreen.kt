package com.campussync.app.feature.events

import com.campussync.app.core.ui.components.rememberImagePreparation
import com.campussync.app.core.ui.components.ImageAttachmentField
import com.campussync.app.core.util.isCampusImage
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.DropdownField
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.EventCategory
import com.campussync.app.data.model.EventDraft
import com.campussync.app.data.model.EventVisibility
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Calendar
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CreateEventContent(val isEditing: Boolean)

@HiltViewModel
class CreateEventViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val eventRepository: EventRepository
) : ViewModel() {

    private val editingId: String? = savedStateHandle.get<String>(Routes.EventIdArg)

    private val _uiState = MutableStateFlow<UiState<CreateEventContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<CreateEventContent>> = _uiState.asStateFlow()

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    private val _description = MutableStateFlow("")
    val description: StateFlow<String> = _description.asStateFlow()

    private val _category = MutableStateFlow(EventCategory.Tech)
    val category: StateFlow<EventCategory> = _category.asStateFlow()

    private val _bannerUrl = MutableStateFlow("")
    val bannerUrl: StateFlow<String> = _bannerUrl.asStateFlow()

    private val _venue = MutableStateFlow("")
    val venue: StateFlow<String> = _venue.asStateFlow()

    private val _capacity = MutableStateFlow("")
    val capacity: StateFlow<String> = _capacity.asStateFlow()

    private val _visibility = MutableStateFlow(EventVisibility.College)
    val visibility: StateFlow<EventVisibility> = _visibility.asStateFlow()

    private val _startsAt = MutableStateFlow(defaultStart())
    val startsAt: StateFlow<Long> = _startsAt.asStateFlow()

    private val _endsAt = MutableStateFlow(defaultStart() + 2 * 60 * 60 * 1000L)
    val endsAt: StateFlow<Long> = _endsAt.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

    private var profile: UserProfile? = null

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loaded = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before hosting an event.")
                profile = loaded

                val editing = editingId
                if (editing != null) {
                    val event = eventRepository.getEvent(editing)
                        ?: throw AppException("This event is no longer available.")
                    if (!event.canManage(loaded)) {
                        throw AppException("Only the event host or its campus admins can edit this event.")
                    }
                    prefill(event)
                }

                _uiState.value = UiState.Success(
                    CreateEventContent(isEditing = editing != null)
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't prepare this form."
                )
            }
        }
    }

    fun onTitleChange(value: String) {
        if (value.length > MAX_TITLE_LENGTH) return
        _title.value = value
    }

    fun onDescriptionChange(value: String) {
        if (value.length > MAX_DESCRIPTION_LENGTH) return
        _description.value = value
    }

    fun onBannerUrlChange(value: String) {
        if (value.length > MAX_LINK_LENGTH && !isCampusImage(value)) return
        _bannerUrl.value = value
    }

    fun onVenueChange(value: String) {
        if (value.length > MAX_VENUE_LENGTH) return
        _venue.value = value
    }

    fun onCapacityChange(value: String) {
        if (value.length > 5) return
        if (value.any { !it.isDigit() }) return
        _capacity.value = value
    }

    fun setCategory(value: EventCategory) {
        _category.value = value
    }

    fun setVisibility(value: EventVisibility) {
        _visibility.value = value
    }

    fun setStartDate(utcMidnight: Long) {
        _startsAt.value = replaceEventDate(_startsAt.value, utcMidnight)
    }

    fun setStartTime(hour: Int, minute: Int) {
        _startsAt.value = replaceEventTime(_startsAt.value, hour, minute)
    }

    fun setEndDate(utcMidnight: Long) {
        _endsAt.value = replaceEventDate(_endsAt.value, utcMidnight)
    }

    fun setEndTime(hour: Int, minute: Int) {
        _endsAt.value = replaceEventTime(_endsAt.value, hour, minute)
    }

    fun submit() {
        if (_isSubmitting.value) return
        val currentProfile = profile ?: return

        val draft = EventDraft(
            title = _title.value,
            description = _description.value,
            category = _category.value,
            bannerUrl = _bannerUrl.value,
            venue = _venue.value,
            startsAt = _startsAt.value,
            endsAt = _endsAt.value,
            capacity = _capacity.value.toLongOrNull() ?: 0L,
            visibility = _visibility.value
        )

        if (draft.title.isBlank()) {
            _message.value = "Give your event a title."
            return
        }
        if (draft.venue.isBlank()) {
            _message.value = "Add a venue."
            return
        }
        if (draft.endsAt <= draft.startsAt) {
            _message.value = "The end time must be after the start time."
            return
        }

        _isSubmitting.value = true

        viewModelScope.launch {
            try {
                val editing = editingId
                if (editing == null) {
                    eventRepository.createEvent(currentProfile, draft)
                } else {
                    eventRepository.updateEvent(editing, draft)
                }
                _saved.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your event."
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun prefill(event: CampusEvent) {
        _title.value = event.title
        _description.value = event.description
        _category.value = event.category
        _bannerUrl.value = event.bannerUrl
        _venue.value = event.venue
        _capacity.value = if (event.capacity > 0L) event.capacity.toString() else ""
        _visibility.value = event.visibility
        _startsAt.value = event.startsAt
        _endsAt.value = event.endsAt
    }

    private companion object {
        const val MAX_TITLE_LENGTH = 100
        const val MAX_DESCRIPTION_LENGTH = 2000
        const val MAX_VENUE_LENGTH = 200
        const val MAX_LINK_LENGTH = 500
    }
}

/** The next round hour tomorrow, so a new form starts with a sensible time. */
private fun defaultStart(): Long =
    Calendar.getInstance().apply {
        timeInMillis = System.currentTimeMillis()
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 18)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

@Composable
fun CreateEventScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateEventViewModel = hiltViewModel()
) {
    val imagePreparation = rememberImagePreparation()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val description by viewModel.description.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    val bannerUrl by viewModel.bannerUrl.collectAsStateWithLifecycle()
    val venue by viewModel.venue.collectAsStateWithLifecycle()
    val capacity by viewModel.capacity.collectAsStateWithLifecycle()
    val visibility by viewModel.visibility.collectAsStateWithLifecycle()
    val startsAt by viewModel.startsAt.collectAsStateWithLifecycle()
    val endsAt by viewModel.endsAt.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(saved) {
        if (saved) onSaved()
    }

    val isEditing = (state as? UiState.Success)?.data?.isEditing == true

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
                title = if (isEditing) "Edit event" else "Host an event",
                onBack = onBack
            )

            when (val formState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Preparing the event form..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = formState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = viewModel::onTitleChange,
                        label = { Text(text = "Title") },
                        supportingText = { Text(text = "${title.length}/100") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = viewModel::onDescriptionChange,
                        label = { Text(text = "Description") },
                        supportingText = { Text(text = "${description.length}/2000") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DropdownField(
                        label = "Category",
                        placeholder = "Pick a category",
                        options = EventCategory.entries,
                        selected = category,
                        optionLabel = { it.label },
                        onSelected = viewModel::setCategory
                    )

                    OutlinedTextField(
                        value = venue,
                        onValueChange = viewModel::onVenueChange,
                        label = { Text(text = "Venue") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    ImageAttachmentField(
                        value = bannerUrl,
                        onValueChange = viewModel::onBannerUrlChange,
                        label = "Banner photo (optional)",
                        preparationState = imagePreparation,
                        enabled = !isSubmitting && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DateTimeField(
                        label = "Starts",
                        value = startsAt,
                        onPickDate = viewModel::setStartDate,
                        onPickTime = viewModel::setStartTime
                    )

                    DateTimeField(
                        label = "Ends",
                        value = endsAt,
                        onPickDate = viewModel::setEndDate,
                        onPickTime = viewModel::setEndTime
                    )

                    OutlinedTextField(
                        value = capacity,
                        onValueChange = viewModel::onCapacityChange,
                        label = { Text(text = "Capacity (0 = unlimited)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DropdownField(
                        label = "Who can see it",
                        placeholder = "Pick visibility",
                        options = EventVisibility.entries,
                        selected = visibility,
                        optionLabel = { it.label },
                        onSelected = viewModel::setVisibility
                    )

                    Button(
                        onClick = viewModel::submit,
                        enabled = title.isNotBlank() && venue.isNotBlank() && !isSubmitting && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(text = if (isEditing) "Save changes" else "Publish event")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DateTimeField(
    label: String,
    value: Long,
    onPickDate: (Long) -> Unit,
    onPickTime: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showDatePicker by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = { showDatePicker = true }) {
                Text(text = formatEventDate(value))
            }

            OutlinedButton(
                onClick = {
                    val calendar = Calendar.getInstance().apply { timeInMillis = value }
                    TimePickerDialog(
                        context,
                        { _, hour, minute -> onPickTime(hour, minute) },
                        calendar.get(Calendar.HOUR_OF_DAY),
                        calendar.get(Calendar.MINUTE),
                        false
                    ).show()
                }
            ) {
                Text(text = formatEventTime(value))
            }
        }
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = toUtcMidnight(value)
        )

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        dateState.selectedDateMillis?.let(onPickDate)
                        showDatePicker = false
                    }
                ) {
                    Text(text = "OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(text = "Cancel")
                }
            }
        ) {
            DatePicker(state = dateState)
        }
    }
}
