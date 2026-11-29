package com.campussync.app.feature.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.karma.KarmaFlair
import com.campussync.app.core.karma.KarmaLevel
import com.campussync.app.core.karma.karmaLevelFor
import com.campussync.app.core.karma.karmaLevelProgress
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.KarmaEntry
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.KarmaRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MyKarmaContent(
    val karma: Long,
    val level: KarmaLevel,
    val progress: Float?,
    val nextLevelAt: Long?,
    val entries: List<KarmaEntry>
)

@HiltViewModel
class MyKarmaViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val karmaRepository: KarmaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<MyKarmaContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<MyKarmaContent>> = _uiState.asStateFlow()

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val profile = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile first.")

                _uiState.value = UiState.Success(
                    MyKarmaContent(
                        karma = profile.karma,
                        level = karmaLevelFor(profile.karma),
                        progress = karmaLevelProgress(profile.karma),
                        nextLevelAt = karmaLevelFor(profile.karma).nextLevelAt,
                        entries = karmaRepository.getMyEntries()
                    )
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your karma."
                )
            }
        }
    }
}

@Composable
fun MyKarmaScreen(
    onBack: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenFlair: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyKarmaViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val formatter = rememberDayFormatter()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "My karma", onBack = onBack)

            when (val karmaState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading your karma..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = karmaState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "No karma yet."
                )

                is UiState.Success -> {
                    val content = karmaState.data

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = content.karma.toString(),
                            style = MaterialTheme.typography.displaySmall
                        )
                        Text(
                            text = content.level.title,
                            style = MaterialTheme.typography.titleMedium
                        )

                        if (content.progress != null && content.nextLevelAt != null) {
                            LinearProgressIndicator(
                                progress = { content.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "${
                                    (content.nextLevelAt - content.karma).coerceAtLeast(0)
                                } karma to the next level",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "Top level reached.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenLeaderboard) {
                                Text(text = "Leaderboard")
                            }
                            OutlinedButton(onClick = onOpenFlair) {
                                Text(text = "Profile flair")
                            }
                        }
                    }

                    if (content.entries.isEmpty()) {
                        EmptyView(
                            modifier = Modifier.weight(1f),
                            message = "Accepted answers, upvotes and reviews show up here."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "title") {
                                Text(
                                    text = "Last 30 awards",
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            itemsIndexed(
                                content.entries,
                                key = { _, entry -> entry.id }
                            ) { _, entry ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.reason?.label ?: "Karma",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            entry.createdAt?.let { time ->
                                                Text(
                                                    text = formatter.format(Date(time)),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme
                                                        .onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = "+${entry.delta}",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@HiltViewModel
class KarmaLeaderboardViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val karmaRepository: KarmaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<List<UserProfile>>>(UiState.Loading)
    val uiState: StateFlow<UiState<List<UserProfile>>> = _uiState.asStateFlow()

    private val _myUid = MutableStateFlow("")
    val myUid: StateFlow<String> = _myUid.asStateFlow()

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                _myUid.value = authRepository.currentUser()?.uid.orEmpty()
                val students = karmaRepository.getLeaderboard()
                _uiState.value = if (students.isEmpty()) {
                    UiState.Empty
                } else {
                    UiState.Success(students)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the leaderboard."
                )
            }
        }
    }
}

@Composable
fun KarmaLeaderboardScreen(
    onBack: () -> Unit,
    onOpenStudent: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: KarmaLeaderboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val myUid by viewModel.myUid.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "Karma leaderboard", onBack = onBack)

            when (val leaderboardState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading the leaderboard..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = leaderboardState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "No karma in your college yet."
                )

                is UiState.Success -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "note") {
                        Text(
                            text = "Top 20 students in your college by karma.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    itemsIndexed(
                        leaderboardState.data,
                        key = { _, student -> student.uid }
                    ) { index, student ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenStudent(student.uid) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = student.name.ifBlank { "Student" },
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        if (student.uid == myUid) {
                                            TagChip(text = "You")
                                        }
                                    }
                                    Text(
                                        text = "@${student.username.ifBlank { "student" }} · " +
                                            karmaLevelFor(student.karma).title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = student.karma.toString(),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

data class FlairContent(
    val karma: Long,
    val flair: KarmaFlair?
)

@HiltViewModel
class FlairPickerViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val karmaRepository: KarmaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<FlairContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<FlairContent>> = _uiState.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                _uiState.value = UiState.Success(fetch())
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your flair."
                )
            }
        }
    }

    fun select(flair: KarmaFlair?) {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                karmaRepository.setFlair(flair)
                _uiState.value = UiState.Success(fetch())
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your flair."
            } finally {
                _busy.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private suspend fun fetch(): FlairContent {
        val account = authRepository.currentUser()
            ?: throw AppException("You're signed out. Please log in again.")
        val profile = userRepository.getUser(account.uid)
            ?: throw AppException("Finish your profile first.")

        return FlairContent(
            karma = profile.karma,
            flair = KarmaFlair.fromWire(profile.flair)
        )
    }
}

@Composable
fun FlairPickerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FlairPickerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "Profile flair", onBack = onBack)

            when (val flairState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading flairs..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = flairState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "No flairs available."
                )

                is UiState.Success -> {
                    val content = flairState.data

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "note") {
                            Text(
                                text = "Flairs are unlocks. They never spend karma.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        items(KarmaFlair.entries.size) { index ->
                            val flair = KarmaFlair.entries[index]
                            val unlocked = content.karma >= flair.minKarma
                            val selected = content.flair == flair

                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        TagChip(text = flair.label)
                                        Text(
                                            text = "Unlocks at ${flair.minKarma} karma",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme
                                                .onSurfaceVariant
                                        )
                                    }

                                    when {
                                        selected -> OutlinedButton(
                                            onClick = { viewModel.select(null) },
                                            enabled = !busy
                                        ) {
                                            Text(text = "Remove")
                                        }

                                        unlocked -> Button(
                                            onClick = { viewModel.select(flair) },
                                            enabled = !busy
                                        ) {
                                            Text(text = "Use")
                                        }

                                        else -> Text(
                                            text = "Locked",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme
                                                .onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "12 Mar" style dates; the ledger is read-only history. */
@Composable
internal fun rememberDayFormatter(): SimpleDateFormat =
    androidx.compose.runtime.remember {
        SimpleDateFormat("d MMM", Locale.US)
    }
