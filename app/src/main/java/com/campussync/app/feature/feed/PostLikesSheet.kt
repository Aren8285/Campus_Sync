package com.campussync.app.feature.feed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.ProfileAvatar
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.FeedRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

data class PostLikesState(
    val people: List<UserProfile> = emptyList(), val loading: Boolean = true,
    val loadingMore: Boolean = false, val hasMore: Boolean = false, val error: String? = null,
    val hasMyLike: Boolean = false, val changingLike: Boolean = false
)

@HiltViewModel
class PostLikesViewModel @Inject constructor(
    private val auth: AuthRepository, private val feed: FeedRepository, private val users: UserRepository, private val safety: SafetyRepository
) : ViewModel() {
    private val _state = MutableStateFlow(PostLikesState())
    val state = _state.asStateFlow()
    private var observeJob: Job? = null
    private var peopleJob: Job? = null
    private var ids = emptyList<String>()
    private var collegeId = ""
    private var blocked = emptySet<String>()
    private var count = 30
    private val cache = mutableMapOf<String, UserProfile?>()

    fun close() { observeJob?.cancel(); peopleJob?.cancel() }

    fun load(postId: String) {
        observeJob?.cancel(); peopleJob?.cancel()
        count = 30; cache.clear(); _state.value = PostLikesState()
        observeJob = viewModelScope.launch {
            try {
                blocked = safety.getBlockedUids().toSet()
                feed.observePost(postId).distinctUntilChangedBy { it?.likedBy to it?.collegeId }.collect { post ->
                    if (post == null) {
                        peopleJob?.cancel()
                        _state.value = PostLikesState(loading = false, error = "This post is no longer available.")
                    } else {
                        _state.value = _state.value.copy(hasMyLike = auth.currentUser()?.uid?.let { it in post.likedBy } == true)
                        ids = post.likedBy.distinct().asReversed().filter { it !in blocked }
                        collegeId = post.collegeId
                        fetch()
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, loadingMore = false, error = e.message ?: "Couldn't load likes.")
            }
        }
    }

    fun removeMyLike(postId: String, onRemoved: () -> Unit) {
        if (!_state.value.hasMyLike || _state.value.changingLike) return
        _state.value = _state.value.copy(changingLike = true, error = null)
        viewModelScope.launch {
            try {
                feed.setLiked(postId, liked = false)
                onRemoved()
            }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(error = e.message ?: "Couldn't remove your like.")
            } finally { _state.value = _state.value.copy(changingLike = false) }
        }
    }

    fun loadMore() {
        if (_state.value.loading || _state.value.loadingMore || !_state.value.hasMore) return
        count += 30; fetch()
    }

    private fun fetch() {
        peopleJob?.cancel()
        val requested = ids.take(count)
        _state.value = _state.value.copy(loading = _state.value.people.isEmpty(), loadingMore = _state.value.people.isNotEmpty(), error = null)
        peopleJob = viewModelScope.launch {
            try {
                requested.filter { !cache.containsKey(it) }.chunked(30).forEach { batch ->
                    val found = users.getUsers(batch, collegeId).associateBy { it.uid }
                    batch.forEach { cache[it] = found[it] }
                }
                _state.value = _state.value.copy(people = requested.mapNotNull { cache[it] }, loading = false, loadingMore = false, hasMore = ids.size > count, error = null)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, loadingMore = false, error = e.message ?: "Couldn't load likes.")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostLikesSheet(postId: String, onDismiss: () -> Unit, onOpenProfile: (String) -> Unit, onLikeRemoved: (String) -> Unit = {}) {
    val viewModel: PostLikesViewModel = hiltViewModel(key = "post-likes-$postId")
    val state by viewModel.state.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    LaunchedEffect(postId) { viewModel.load(postId) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Likes", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                if (state.hasMyLike) TextButton(enabled = !state.changingLike, onClick = { viewModel.removeMyLike(postId) { onLikeRemoved(postId) } }) {
                    Text(if (state.changingLike) "Removing…" else "Remove my like")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { viewModel.load(postId) }) { Text("Retry") }
            }
            if (!state.loading && state.error == null && state.people.isEmpty()) Text("No likes to show yet.")
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(state.people, key = { it.uid }) { person ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onDismiss(); onOpenProfile(person.uid) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileAvatar(person.name, person.avatarUrl, size = 44.dp)
                        Column {
                            Text(person.name.ifBlank { "Student" }, style = MaterialTheme.typography.titleSmall)
                            Text("@${person.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (state.hasMore) item {
                    TextButton(onClick = viewModel::loadMore, enabled = !state.loadingMore) {
                        Text(if (state.loadingMore) "Loading…" else "Load more people")
                    }
                }
            }
        }
    }
}
