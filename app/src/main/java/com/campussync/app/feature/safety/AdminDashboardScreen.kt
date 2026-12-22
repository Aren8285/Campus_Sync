package com.campussync.app.feature.safety

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalUriHandler
import com.google.firebase.FirebaseApp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.data.repository.AdminDashboardRepository
import com.campussync.app.data.repository.DashboardRow
import com.campussync.app.domain.repository.AuthRepository
import java.util.Date
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class DashboardSection(
    val label: String, val collection: String, val titleKey: String, val detailKey: String,
    val route: ((String) -> String)? = null
) {
    ActiveEvents("Active events", "events", "title", "venue", Routes::eventDetail),
    Events("All events", "events", "title", "venue", Routes::eventDetail),
    Notices("Notices", "notices", "title", "body"),
    People("People", "users", "name", "username", Routes::publicProfile),
    Posts("Feed posts", "posts", "authorName", "text", Routes::postDetail),
    Listings("Marketplace", "listings", "title", "status", Routes::listingDetail),
    Resources("Resources", "resources", "title", "subject", Routes::resourceDetail),
    Doubts("Doubts", "doubts", "title", "subject", Routes::doubtDetail),
    Boards("Message boards", "boards", "name", "description", Routes::boardThreads),
    Stories("Stories", "stories", "authorName", "text");

    val canDeleteContent: Boolean
        get() = this != People && this != Boards
}

internal data class DashboardState(
    val verified: Boolean = false,
    val rows: List<DashboardRow> = emptyList(),
    val loading: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val counts: Map<DashboardSection, Long?> = emptyMap(),
    val deleting: Boolean = false,
    val deleteError: String? = null,
    val section: DashboardSection? = null,
    val accountManagerUid: String? = null,
    val demoting: Boolean = false,
    val demotionError: String? = null
)

private val analytics = listOf(
    DashboardSection.ActiveEvents, DashboardSection.People,
    DashboardSection.Posts, DashboardSection.Notices
)

@HiltViewModel
internal class AdminDashboardViewModel @Inject constructor(
    private val dashboard: AdminDashboardRepository,
    private val auth: AuthRepository,
    private val users: UserRepository
) : ViewModel() {
    private val _state = MutableStateFlow(DashboardState(loading = true))
    val state = _state.asStateFlow()
    private var cursor: AdminDashboardRepository.Cursor? = null
    private var request: Job? = null
    private var activeSince = Date()

    fun load(section: DashboardSection?, append: Boolean = false) {
        request?.cancel()
        if (!append) {
            cursor = null
            activeSince = Date()
        }
        _state.value = if (append) _state.value.copy(loading = true, error = null)
            else DashboardState(loading = true, section = section)
        request = viewModelScope.launch {
            try {
                val profile = auth.currentUser()?.uid?.let { users.getUser(it) }
                if (profile?.role != "admin" || profile.collegeId.isBlank()) {
                    _state.value = DashboardState(error = "This dashboard is available to campus admins.", section = section)
                    return@launch
                }
                if (section == null) {
                    _state.value = DashboardState(verified = true, loading = true)
                    val counts = coroutineScope {
                        analytics.map { category ->
                            async {
                                val total = try {
                                    dashboard.count(category.collection, profile.collegeId, activeSince.takeIf { category == DashboardSection.ActiveEvents })
                                } catch (error: Exception) {
                                    if (error is CancellationException) throw error
                                    null
                                }
                                category to total
                            }
                        }.awaitAll().toMap()
                    }
                    _state.value = DashboardState(verified = true, counts = counts)
                    return@launch
                }
                val page = dashboard.page(
                    collection = section.collection,
                    collegeId = profile.collegeId,
                    titleKey = section.titleKey,
                    detailKey = section.detailKey,
                    activeSince = activeSince.takeIf { section == DashboardSection.ActiveEvents },
                    cursor = cursor
                )
                val accountManagerUid = if (section == DashboardSection.People) {
                    dashboard.accountManager(profile.collegeId)?.takeIf { it == profile.uid }
                } else null
                cursor = page.next
                _state.value = DashboardState(
                    verified = true, rows = _state.value.rows + page.rows, hasMore = page.next != null,
                    section = section, accountManagerUid = accountManagerUid
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.value = _state.value.copy(loading = false, error = "Couldn't load the dashboard. Try again.")
            }
        }
    }

    fun clearDemotionError() {
        _state.value = _state.value.copy(demotionError = null)
    }

    fun removeAdminPrivileges(row: DashboardRow, onRemoved: () -> Unit) {
        val state = _state.value
        val manager = state.accountManagerUid ?: return
        if (state.section != DashboardSection.People || state.loading || state.demoting ||
            row.id == manager || row.role != "admin") return
        _state.value = state.copy(demoting = true, demotionError = null)
        viewModelScope.launch {
            try {
                dashboard.removeAdminPrivileges(row.id)
                _state.value = _state.value.copy(rows = _state.value.rows.map {
                    if (it.id == row.id) it.copy(role = "student") else it
                })
                onRemoved()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.value = _state.value.copy(
                    demotionError = "Couldn't remove admin privileges. Refresh the People list and try again."
                )
            } finally {
                _state.value = _state.value.copy(demoting = false)
            }
        }
    }

    fun deleteContent(section: DashboardSection, row: DashboardRow, onDeleted: () -> Unit) {
        if (!section.canDeleteContent || _state.value.deleting || _state.value.section != section) return
        _state.value = _state.value.copy(deleting = true, deleteError = null)
        viewModelScope.launch {
            try {
                dashboard.deleteContent(section.collection, row.id)
                _state.value = _state.value.copy(rows = _state.value.rows.filterNot { it.id == row.id })
                onDeleted()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.value = _state.value.copy(deleteError = "Couldn't delete this item. Try again.")
            } finally {
                _state.value = _state.value.copy(deleting = false)
            }
        }
    }

}

@Composable
internal fun AdminDashboardScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: AdminDashboardViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf<DashboardSection?>(null) }
    var record by remember { mutableStateOf<DashboardRow?>(null) }
    var pendingDelete by remember { mutableStateOf<DashboardRow?>(null) }
    var studentAccount by remember { mutableStateOf<DashboardRow?>(null) }
    var pendingDemotion by remember { mutableStateOf<DashboardRow?>(null) }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(section) { viewModel.load(section) }
    androidx.activity.compose.BackHandler(section != null) { section = null }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = section?.label ?: "Admin dashboard",
            onBack = { if (section == null) onBack() else section = null }
        )
        when {
            state.section != section || (!state.verified && state.loading) -> LoadingView(message = "Loading dashboard…")
            !state.verified -> ErrorView(message = state.error.orEmpty(), onRetry = { viewModel.load(section) })
            section == null -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        analytics.chunked(2).forEach { categories ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                categories.forEach { category ->
                                    Card(onClick = { section = category }, modifier = Modifier.weight(1f)) {
                                        Column(Modifier.padding(16.dp)) {
                                            val count = state.counts[category]
                                            Text(
                                                count?.toString() ?: if (state.loading) "…" else "Unavailable",
                                                style = if (count != null) MaterialTheme.typography.headlineMedium
                                                    else MaterialTheme.typography.titleMedium
                                            )
                                            Text(category.label, style = MaterialTheme.typography.titleSmall)
                                        }
                                    }
                                }
                            }
                        }
                        if (state.counts.values.any { it == null }) {
                            TextButton(onClick = { viewModel.load(null) }) { Text("Retry counts") }
                        }
                    }
                }
                items(DashboardSection.entries.filterNot { it in analytics }) { category ->
                    OutlinedButton(onClick = { section = category }, modifier = Modifier.fillMaxWidth()) {
                        Text(category.label)
                    }
                }
                item {
                    OutlinedButton(onClick = { onOpen(Routes.Moderation) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Moderation")
                    }
                }
            }
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.rows, key = { it.id }) { row ->
                    Card(onClick = {
                        val route = section?.route?.invoke(row.id)
                        if (route == null) record = row else onOpen(route)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(row.title, style = MaterialTheme.typography.titleMedium)
                            if (row.detail.isNotBlank()) Text(row.detail, maxLines = 3)
                            if (row.role == "student") {
                                TextButton(onClick = { studentAccount = row }) { Text("Delete student account") }
                            } else if (row.role == "admin") {
                                Text(if (row.id == state.accountManagerUid) "Account manager" else "Admin")
                                if (state.accountManagerUid != null && row.id != state.accountManagerUid) {
                                    TextButton(
                                        enabled = !state.loading && !state.demoting,
                                        onClick = {
                                            viewModel.clearDemotionError()
                                            pendingDemotion = row
                                        }
                                    ) { Text("Remove admin privileges") }
                                }
                            } else if (section?.canDeleteContent == true) {
                                TextButton(onClick = { pendingDelete = row }) {
                                    Text("Delete", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                item {
                    when {
                        state.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        state.error != null -> TextButton(onClick = { viewModel.load(section, state.rows.isNotEmpty()) }) {
                            Text("Couldn't load records. Retry")
                        }
                        state.hasMore -> TextButton(onClick = { viewModel.load(section, append = true) }) { Text("Load more") }
                        state.rows.isEmpty() -> Text("No records yet.")
                    }
                }
            }
        }
    }
    val currentSection = section
    if (currentSection != null) pendingDelete?.let { row ->
        AlertDialog(
            onDismissRequest = { if (!state.deleting) pendingDelete = null },
            title = { Text("Delete this item?") },
            text = { Text(state.deleteError ?: "“${row.title}” will be removed from the campus.") },
            confirmButton = {
                TextButton(
                    enabled = !state.deleting,
                    onClick = { viewModel.deleteContent(currentSection, row) { pendingDelete = null } }
                ) { Text(if (state.deleting) "Deleting…" else "Delete") }
            },
            dismissButton = { TextButton(enabled = !state.deleting, onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    pendingDemotion?.let { row ->
        AlertDialog(
            onDismissRequest = { if (!state.demoting) pendingDemotion = null },
            title = { Text("Remove admin privileges?") },
            text = {
                Text(state.demotionError ?: "${row.title} will become a student. You can then open the account deletion action from their row.")
            },
            confirmButton = {
                TextButton(
                    enabled = !state.demoting,
                    onClick = { viewModel.removeAdminPrivileges(row) { pendingDemotion = null } }
                ) { Text(if (state.demoting) "Removing…" else "Remove privileges") }
            },
            dismissButton = {
                TextButton(enabled = !state.demoting, onClick = { pendingDemotion = null }) { Text("Cancel") }
            }
        )
    }

    studentAccount?.let { row ->
        val project = FirebaseApp.getInstance().options.projectId
        AlertDialog(
            onDismissRequest = { studentAccount = null },
            title = { Text("Delete ${row.title}’s account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("In Firebase Authentication, search for this UID, then use the account menu to delete it. This removes the sign-in account. Campus content is managed separately.")
                    SelectionContainer { Text(row.id) }
                }
            },
            confirmButton = {
                TextButton(enabled = !project.isNullOrBlank(), onClick = {
                    uriHandler.openUri("https://console.firebase.google.com/project/$project/authentication/users")
                }) { Text("Open Firebase Authentication") }
            },
            dismissButton = { TextButton(onClick = { studentAccount = null }) { Text("Close") } }
        )
    }

    record?.let { row ->
        AlertDialog(
            onDismissRequest = { record = null },
            title = { Text(row.title) },
            text = { Text(row.detail) },
            confirmButton = { TextButton(onClick = { record = null }) { Text("Close") } }
        )
    }
}
