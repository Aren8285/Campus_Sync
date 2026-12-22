package com.campussync.app.feature.feed

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import com.campussync.app.core.ui.components.ProfileAvatar
import com.campussync.app.data.model.UserProfile
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.InitialsAvatar
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.RemoteImage
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.Story
import com.campussync.app.data.model.StoryType

@Composable
fun StoryViewerScreen(
    onClose: () -> Unit,
    viewModel: StoryViewerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    when (val viewerState = state) {
        UiState.Loading -> LoadingView(message = "Loading story...")

        is UiState.Error -> ErrorView(
            message = viewerState.message,
            onRetry = viewModel::load
        )

        UiState.Empty -> EmptyView(
            message = "This story has expired or is no longer available."
        )

        is UiState.Success -> StoryViewer(
            content = viewerState.data,
            onSeen = viewModel::markSeen,
            getViewers = viewModel::getViewers,
            onClose = onClose
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoryViewer(
    content: StoryViewerContent,
    onSeen: (String) -> Unit,
    getViewers: suspend (Story, String) -> List<UserProfile>,
    onClose: () -> Unit
) {
    val stories = content.stories
    if (stories.isEmpty()) return

    var selectedId by remember { mutableStateOf(stories.first().id) }
    var showViewers by remember { mutableStateOf(false) }
    val index = stories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val current = stories[index]
    val progress = remember(current.id) { Animatable(0f) }
    val latestStories by rememberUpdatedState(stories)
    val close by rememberUpdatedState(onClose)

    fun move(offset: Int) {
        val sequence = latestStories
        val currentIndex = sequence.indexOfFirst { it.id == current.id }
        val next = sequence.getOrNull(currentIndex + offset)
        if (next != null) selectedId = next.id
        else if (offset > 0) close()
    }

    LaunchedEffect(current.id) {
        if (content.currentUid !in current.seenBy) onSeen(current.id)
    }

    LaunchedEffect(current.id, showViewers) {
        if (!showViewers) {
            val remaining = ((1f - progress.value) * STORY_DURATION_MS).toInt()
            progress.animateTo(1f, tween(remaining, easing = LinearEasing))
            move(1)
        }
    }

    val navigateStory by rememberUpdatedState<(Int) -> Unit> { move(it) }
    val authorStories = stories.filter { it.authorId == current.authorId }
    val authorIndex = authorStories.indexOfFirst { it.id == current.id }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) {
                var distance = 0f
                detectHorizontalDragGestures(
                    onDragStart = { distance = 0f },
                    onDragEnd = {
                        if (distance < -48.dp.toPx()) navigateStory(1)
                        if (distance > 48.dp.toPx()) navigateStory(-1)
                    }
                ) { change, delta ->
                    change.consume()
                    distance += delta
                }
            }
    ) {
        when {
            current.type == StoryType.Image && current.imageUrl.isNotBlank() -> {
                RemoteImage(
                    url = current.imageUrl,
                    contentDescription = "Story image",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                if (current.text.isNotBlank()) {
                    Text(
                        text = current.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 72.dp)
                            .padding(horizontal = 24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = current.text,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp)
                )
            }
        }

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable {
                        move(-1)
                    }
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable {
                        move(1)
                    }
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                authorStories.forEachIndexed { itemIndex, _ ->
                    val fraction = when {
                        itemIndex < authorIndex -> 1f
                        itemIndex == authorIndex -> progress.value
                        else -> 0f
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InitialsAvatar(name = current.authorName, size = 34.dp)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp)
                ) {
                    Text(
                        text = current.authorName.ifBlank { "Student" },
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = formatRelativeTime(current.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close story"
                    )
                }
            }
        }

        if (current.authorId == content.currentUid) {
            TextButton(
                onClick = { showViewers = true },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), RoundedCornerShape(50))
            ) {
                Text("Viewers (${current.seenBy.distinct().count { it != content.currentUid }})")
            }
        }
    }

    if (showViewers && current.authorId == content.currentUid) {
        ModalBottomSheet(onDismissRequest = { showViewers = false }) {
            var retry by remember { mutableIntStateOf(0) }
            val viewers by produceState<UiState<List<UserProfile>>>(UiState.Loading, current.id, current.seenBy, retry) {
                value = UiState.Loading
                value = try {
                    UiState.Success(getViewers(current, content.collegeId))
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    UiState.Error(error.message ?: "Couldn't load viewers.")
                }
            }
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Story viewers", style = MaterialTheme.typography.titleLarge)
                when (val result = viewers) {
                    UiState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
                    UiState.Empty -> Text("No views yet.")
                    is UiState.Error -> {
                        Text(result.message)
                        TextButton(onClick = { retry++ }) { Text("Retry") }
                    }
                    is UiState.Success -> {
                        if (result.data.isEmpty()) Text("No viewers to show yet.", Modifier.padding(top = 16.dp))
                        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.5f)) {
                            items(result.data, key = { it.uid }) { viewer ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ProfileAvatar(viewer.name, viewer.avatarUrl, size = 40.dp)
                                    Column {
                                        Text(viewer.name.ifBlank { "Student" })
                                        Text("@${viewer.username}", style = MaterialTheme.typography.bodySmall)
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

private const val STORY_DURATION_MS = 5_000
