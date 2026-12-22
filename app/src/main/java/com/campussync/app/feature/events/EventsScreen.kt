package com.campussync.app.feature.events

import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.IconButton
import com.campussync.app.core.sharing.SharedContent
import com.campussync.app.core.sharing.ShareSheet
import com.campussync.app.core.ui.components.AnimatedUiState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.RemoteImage
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.EventCategory
import com.campussync.app.data.model.EventVisibility
import com.campussync.app.data.model.Notice
import com.campussync.app.data.model.UserProfile
import com.campussync.app.data.model.canManageNotices
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.EventCursor
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.EventScope
import com.campussync.app.domain.repository.NoticeCursor
import com.campussync.app.domain.repository.NoticeRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The four lists on the Events tab. */
enum class EventsSection(val label: String) {
    Notices("Notices"),
    MyCollege("My College"),
    Discover("Discover"),
    Going("Going"),
    Report("Report")
}

data class EventsContent(
    val profile: UserProfile,
    val section: EventsSection,
    val notices: List<Notice>,
    val noticesHasMore: Boolean,
    val events: List<CampusEvent>,
    val eventsHasMore: Boolean,
    val category: EventCategory?,
    val going: List<CampusEvent>,
    val hostedEvents: List<CampusEvent>,
    val isLoadingMore: Boolean
) {
    val canPostNotices: Boolean get() = profile.canManageNotices()
}

@HiltViewModel
class EventsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val eventRepository: EventRepository,
    private val noticeRepository: NoticeRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<EventsContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<EventsContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var profile: UserProfile? = null
    private var section = EventsSection.Notices
    private var category: EventCategory? = null
    private var notices = emptyList<Notice>()
    private var events = emptyList<CampusEvent>()
    private var going = emptyList<CampusEvent>()
    private var hostedEvents = emptyList<CampusEvent>()
    private var noticesCursor: NoticeCursor? = null
    private var eventsCursor: EventCursor? = null
    private var noticesHasMore = false
    private var eventsHasMore = false
    private var isLoadingMore = false
    private var loadJob: Job? = null
    private var refreshJob: Job? = null
    private var pageJob: Job? = null
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        refreshJob?.cancel()
        pageJob?.cancel()
        isLoadingMore = false
        _isRefreshing.value = false
        _uiState.value = UiState.Loading

        loadJob = viewModelScope.launch {
            try {
                val loaded = profile ?: loadProfile()
                profile = loaded
                loadSection(loaded)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the events."
                )
            }
        }
    }

    fun refresh() {
        if (_isRefreshing.value || _uiState.value !is UiState.Success) return
        val currentProfile = profile ?: return
        pageJob?.cancel()
        _isRefreshing.value = true

        refreshJob = viewModelScope.launch {
            try {
                loadSection(currentProfile)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh the events."
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun selectSection(next: EventsSection) {
        if (next == section) return
        section = next
        load()
    }

    fun selectCategory(next: EventCategory?) {
        if (next == category) return
        category = next
        load()
    }

    fun loadMore() {
        val currentProfile = profile ?: return
        if (isLoadingMore || _isRefreshing.value || _uiState.value !is UiState.Success) return

        isLoadingMore = true
        publish(currentProfile)

        pageJob = viewModelScope.launch {
            try {
                when (section) {
                    EventsSection.Notices -> {
                        val cursor = noticesCursor ?: return@launch
                        val page = noticeRepository.getNotices(currentProfile.collegeId, cursor)
                        notices = notices + page.notices
                        noticesCursor = page.nextCursor
                        noticesHasMore = page.nextCursor != null
                    }

                    EventsSection.MyCollege, EventsSection.Discover -> {
                        val cursor = eventsCursor ?: return@launch
                        val page = eventRepository.getEvents(scopeOf(section), category, cursor)
                        events = events + page.events
                        eventsCursor = page.nextCursor
                        eventsHasMore = page.nextCursor != null
                    }

                    EventsSection.Going -> Unit
                    EventsSection.Report -> Unit
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load more."
            } finally {
                isLoadingMore = false
                if (isActive) publish(currentProfile)
            }
        }
    }

    fun setPinned(notice: Notice, pinned: Boolean) {
        viewModelScope.launch {
            try {
                noticeRepository.setPinned(notice.id, pinned)
                refresh()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update the notice."
            }
        }
    }

    fun deleteNotice(notice: Notice) {
        viewModelScope.launch {
            try {
                noticeRepository.deleteNotice(notice.id)
                notices = notices.filterNot { it.id == notice.id }
                profile?.let { publish(it) }
                _message.value = "The notice was deleted."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't delete this notice."
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private suspend fun loadProfile(): UserProfile {
        val account = authRepository.currentUser()
            ?: throw AppException("You're signed out. Please log in again.")
        return userRepository.getUser(account.uid)
            ?: throw AppException("Finish your profile before opening events.")
    }

    private suspend fun loadSection(currentProfile: UserProfile) {
        when (section) {
            EventsSection.Notices -> {
                val page = noticeRepository.getNotices(currentProfile.collegeId, cursor = null)
                notices = page.notices
                noticesCursor = page.nextCursor
                noticesHasMore = page.nextCursor != null
            }

            EventsSection.MyCollege, EventsSection.Discover -> {
                val page = eventRepository.getEvents(scopeOf(section), category, cursor = null)
                events = page.events
                eventsCursor = page.nextCursor
                eventsHasMore = page.nextCursor != null
            }

            EventsSection.Going -> going = eventRepository.getMyEvents()
            EventsSection.Report -> hostedEvents = eventRepository.getHostedEvents()
        }

        isLoadingMore = false
        publish(currentProfile)
    }

    private fun scopeOf(current: EventsSection): EventScope =
        if (current == EventsSection.Discover) EventScope.Discover else EventScope.MyCollege

    private fun publish(currentProfile: UserProfile) {
        _uiState.value = UiState.Success(
            EventsContent(
                profile = currentProfile,
                section = section,
                notices = notices,
                noticesHasMore = noticesHasMore,
                events = events,
                eventsHasMore = eventsHasMore,
                category = category,
                going = going,
                hostedEvents = hostedEvents,
                isLoadingMore = isLoadingMore
            )
        )
    }
}

@Composable
fun EventsScreen(
    onCreateEvent: () -> Unit,
    onCreateNotice: () -> Unit,
    onOpenEvent: (String) -> Unit,
    onOpenReport: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EventsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var hasLoadedOnce by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        if (hasLoadedOnce) {
            viewModel.refresh()
        } else {
            hasLoadedOnce = true
        }
        onPauseOrDispose { }
    }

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
            ScreenHeader(title = "Events")

            if (isRefreshing) androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            AnimatedUiState(state, modifier = Modifier.weight(1f)) { animatedState ->
                when (val eventState = animatedState) {
                    UiState.Loading -> LoadingView(
                        modifier = Modifier.fillMaxSize(),
                        message = "Loading campus events..."
                    )

                    is UiState.Error -> ErrorView(
                        modifier = Modifier.fillMaxSize(),
                        message = eventState.message,
                        onRetry = viewModel::load
                    )

                    UiState.Empty -> EmptyView(
                        modifier = Modifier.fillMaxSize(),
                        message = "No campus events yet."
                    )

                    is UiState.Success -> EventsBody(
                        content = eventState.data,
                        onSelectSection = viewModel::selectSection,
                        onSelectCategory = viewModel::selectCategory,
                        onLoadMore = viewModel::loadMore,
                        onOpenEvent = onOpenEvent,
                        onOpenReport = onOpenReport,
                        onCreateEvent = onCreateEvent,
                        onCreateNotice = onCreateNotice,
                        onSetPinned = viewModel::setPinned,
                        onDeleteNotice = viewModel::deleteNotice,
                        modifier = Modifier.fillMaxSize()
                    )
                }

            }
        }
    }
}

@Composable
private fun EventsBody(
    content: EventsContent,
    onSelectSection: (EventsSection) -> Unit,
    onSelectCategory: (EventCategory?) -> Unit,
    onLoadMore: () -> Unit,
    onOpenEvent: (String) -> Unit,
    onOpenReport: (String) -> Unit,
    onCreateEvent: () -> Unit,
    onCreateNotice: () -> Unit,
    onSetPinned: (Notice, Boolean) -> Unit,
    onDeleteNotice: (Notice) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EventsSection.entries.forEach { entry ->
                FilterChip(
                    selected = content.section == entry,
                    onClick = { onSelectSection(entry) },
                    label = { Text(text = entry.label) }
                )
            }
        }

        when (content.section) {
            EventsSection.Notices -> NoticesList(
                content = content,
                onCreateNotice = onCreateNotice,
                onLoadMore = onLoadMore,
                onSetPinned = onSetPinned,
                onDeleteNotice = onDeleteNotice
            )

            EventsSection.MyCollege, EventsSection.Discover -> EventsList(
                content = content,
                onSelectCategory = onSelectCategory,
                onLoadMore = onLoadMore,
                onOpenEvent = onOpenEvent,
                onCreateEvent = onCreateEvent
            )

            EventsSection.Going -> GoingList(
                going = content.going,
                onOpenEvent = onOpenEvent
            )

            EventsSection.Report -> HostedEventsList(
                hostedEvents = content.hostedEvents,
                onOpenReport = onOpenReport
            )
        }
    }
}

@Composable
private fun ColumnScope.NoticesList(
    content: EventsContent,
    onCreateNotice: () -> Unit,
    onLoadMore: () -> Unit,
    onSetPinned: (Notice, Boolean) -> Unit,
    onDeleteNotice: (Notice) -> Unit
) {
    if (content.canPostNotices) {
        OutlinedButton(
            onClick = onCreateNotice,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Text(text = "New notice")
        }
    }

    if (content.notices.isEmpty()) {
        EmptyView(
            modifier = Modifier.weight(1f),
            message = "No notices yet. Admins, faculty, and student council can post here."
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(content.notices, key = { it.id }) { notice ->
            NoticeRow(
                notice = notice,
                canManage = content.canPostNotices &&
                    (notice.authorId == content.profile.uid ||
                        content.profile.role == "admin"),
                canPin = content.canPostNotices,
                onSetPinned = onSetPinned,
                onDelete = onDeleteNotice
            )
        }

        if (content.noticesHasMore) {
            item(key = "notices-load-more") {
                LoadMoreRow(isLoading = content.isLoadingMore, onLoadMore = onLoadMore)
            }
        }
    }
}

@Composable
private fun ColumnScope.EventsList(
    content: EventsContent,
    onSelectCategory: (EventCategory?) -> Unit,
    onLoadMore: () -> Unit,
    onOpenEvent: (String) -> Unit,
    onCreateEvent: () -> Unit
) {
    Button(
        onClick = onCreateEvent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Text(text = "Host an event")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = content.category == null,
            onClick = { onSelectCategory(null) },
            label = { Text(text = "All") }
        )
        EventCategory.entries.forEach { category ->
            FilterChip(
                selected = content.category == category,
                onClick = { onSelectCategory(category) },
                label = { Text(text = category.label) }
            )
        }
    }

    if (content.events.isEmpty()) {
        EmptyView(
            modifier = Modifier.weight(1f),
            message = "No upcoming events here yet."
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(content.events, key = { it.id }) { event ->
            EventCard(event = event, onClick = { onOpenEvent(event.id) })
        }

        if (content.eventsHasMore) {
            item(key = "events-load-more") {
                LoadMoreRow(isLoading = content.isLoadingMore, onLoadMore = onLoadMore)
            }
        }
    }
}

@Composable
private fun ColumnScope.GoingList(
    going: List<CampusEvent>,
    onOpenEvent: (String) -> Unit
) {
    if (going.isEmpty()) {
        EmptyView(
            modifier = Modifier.weight(1f),
            message = "You haven't registered for any upcoming events."
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(going, key = { it.id }) { event ->
            EventCard(event = event, onClick = { onOpenEvent(event.id) })
        }
    }
}

/** Organizer report list: every event the caller hosts, newest first. */
@Composable
private fun ColumnScope.HostedEventsList(
    hostedEvents: List<CampusEvent>,
    onOpenReport: (String) -> Unit
) {
    if (hostedEvents.isEmpty()) {
        EmptyView(
            modifier = Modifier.weight(1f),
            message = "You haven't hosted any events yet. Host one to see attendance here."
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(hostedEvents, key = { it.id }) { event ->
            EventCard(event = event, onClick = { onOpenReport(event.id) })
        }
    }
}

@Composable
private fun LoadMoreRow(isLoading: Boolean, onLoadMore: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            OutlinedButton(onClick = onLoadMore) {
                Text(text = "Load more")
            }
        }
    }
}

@Composable
private fun NoticeRow(
    notice: Notice,
    canManage: Boolean,
    canPin: Boolean,
    onSetPinned: (Notice, Boolean) -> Unit,
    onDelete: (Notice) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (notice.pinned) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = "Pinned",
                        modifier = Modifier
                            .size(18.dp)
                            .padding(end = 4.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = notice.title.ifBlank { "Untitled notice" },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
            }

            if (notice.body.isNotBlank()) {
                Text(
                    text = notice.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = "${notice.authorName.ifBlank { "Student" }} · " +
                    formatRelativeTime(notice.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (canManage || canPin) {
                Row {
                    if (canPin) {
                        TextButton(onClick = { onSetPinned(notice, !notice.pinned) }) {
                            Text(text = if (notice.pinned) "Unpin" else "Pin")
                        }
                    }
                    if (canManage) {
                        TextButton(onClick = { onDelete(notice) }) {
                            Text(text = "Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventCard(
    event: CampusEvent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var shareOpen by remember { mutableStateOf(false) }
    if (shareOpen) ShareSheet(SharedContent.from(event), onDismiss = { shareOpen = false })

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (event.bannerUrl.isNotBlank()) {
                RemoteImage(
                    url = event.bannerUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = event.title.ifBlank { "Untitled event" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { shareOpen = true }) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Share event")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TagChip(text = event.category.label)
                    if (event.visibility == EventVisibility.Public) {
                        TagChip(text = "All colleges")
                    }
                }

                Text(
                    text = formatEventRange(event.startsAt, event.endsAt),
                    style = MaterialTheme.typography.labelMedium
                )

                if (event.venue.isNotBlank()) {
                    Text(
                        text = event.venue,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = goingLabel(event),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** "12 going", or "12 of 50 going" when the host set a capacity. */
fun goingLabel(event: CampusEvent): String =
    if (event.capacity > 0L) {
        "${event.registeredCount} of ${event.capacity} going"
    } else {
        "${event.registeredCount} going"
    }
