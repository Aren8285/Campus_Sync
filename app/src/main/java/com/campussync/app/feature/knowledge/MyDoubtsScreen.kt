package com.campussync.app.feature.knowledge

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.Doubt
import com.campussync.app.data.model.DoubtAnswer
import com.campussync.app.domain.repository.DoubtRepository
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MyDoubtsSection(val label: String) {
    Doubts("My doubts"),
    Answers("My answers")
}

data class MyDoubtsContent(
    val section: MyDoubtsSection,
    val doubts: List<Doubt>,
    val answers: List<DoubtAnswer>
)

@HiltViewModel
class MyDoubtsViewModel @Inject constructor(
    private val doubtRepository: DoubtRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<MyDoubtsContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<MyDoubtsContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var section = MyDoubtsSection.Doubts
    private var doubts = emptyList<Doubt>()
    private var answers = emptyList<DoubtAnswer>()
    private var blockedUids: Set<String> = emptySet()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                doubts = doubtRepository.getMyDoubts()
                answers = doubtRepository.getMyAnswers()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your doubts."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return

        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                doubts = doubtRepository.getMyDoubts()
                answers = doubtRepository.getMyAnswers()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh your doubts."
            }
        }
    }

    fun select(next: MyDoubtsSection) {
        if (next == section) return
        section = next
        // The first load publishes with whichever section is selected by then.
        if (_uiState.value is UiState.Success) publish()
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun publish() {
        _uiState.value = UiState.Success(
            MyDoubtsContent(
                section = section,
                doubts = doubts.filter { it.authorId !in blockedUids },
                answers = answers.filter { it.authorId !in blockedUids }
            )
        )
    }
}

@Composable
fun MyDoubtsScreen(
    onBack: () -> Unit,
    onOpenDoubt: (String) -> Unit,
    startOnAnswers: Boolean = false,
    modifier: Modifier = Modifier,
    viewModel: MyDoubtsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    LaunchedEffect(startOnAnswers) {
        if (startOnAnswers) viewModel.select(MyDoubtsSection.Answers)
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
            ScreenHeader(title = "My Learn", onBack = onBack)

            when (val mineState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading your doubts..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = mineState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "Nothing here yet."
                )

                is UiState.Success -> {
                    val content = mineState.data

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MyDoubtsSection.entries.forEach { entry ->
                            FilterChip(
                                selected = content.section == entry,
                                onClick = { viewModel.select(entry) },
                                label = { Text(text = entry.label) }
                            )
                        }
                    }

                    if (content.section == MyDoubtsSection.Doubts) {
                        if (content.doubts.isEmpty()) {
                            EmptyView(
                                modifier = Modifier.weight(1f),
                                message = "You haven't asked anything yet."
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(content.doubts, key = { it.id }) { doubt ->
                                    DoubtCard(
                                        doubt = doubt,
                                        onClick = { onOpenDoubt(doubt.id) }
                                    )
                                }
                            }
                        }
                    } else {
                        if (content.answers.isEmpty()) {
                            EmptyView(
                                modifier = Modifier.weight(1f),
                                message = "You haven't answered anything yet."
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(content.answers, key = { it.id }) { answer ->
                                    MyAnswerCard(
                                        answer = answer,
                                        onClick = { onOpenDoubt(answer.doubtId) }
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

@Composable
private fun MyAnswerCard(
    answer: DoubtAnswer,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = answer.body,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (answer.accepted) {
                    TagChip(text = "Accepted")
                }
                TagChip(text = "${answer.score} upvotes")
            }

            Text(
                text = "Answered ${formatRelativeTime(answer.createdAt)} · tap to open",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
