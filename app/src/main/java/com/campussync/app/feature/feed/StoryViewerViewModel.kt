package com.campussync.app.feature.feed

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.Story
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.StoryRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class StoryViewerContent(
    val stories: List<Story>,
    val currentUid: String,
    val collegeId: String
)

@HiltViewModel
class StoryViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val safetyRepository: SafetyRepository,
    private val storyRepository: StoryRepository
) : ViewModel() {

    private val authorId: String =
        savedStateHandle.get<String>(Routes.StoryUidArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<StoryViewerContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<StoryViewerContent>> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        if (authorId.isBlank()) {
            _uiState.value = UiState.Error("This story link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        loadJob = viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val profile = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before viewing stories.")

                val blocked = safetyRepository.getBlockedUids().toSet()
                var playlist: List<String>? = null
                storyRepository.observeActiveStories(profile.collegeId).collect { active ->
                    val available = active.filter { it.authorId !in blocked }
                    if (playlist == null && available.any { it.authorId == authorId }) {
                        val groups = available.groupBy { it.authorId }.entries.sortedWith(
                            compareByDescending<Map.Entry<String, List<Story>>> { it.key == profile.uid }
                                .thenByDescending { group -> group.value.maxOf { it.createdAt ?: 0L } }
                        )
                        val start = groups.indexOfFirst { it.key == authorId }
                        playlist = (groups.drop(start) + groups.take(start)).flatMap { group ->
                            group.value.sortedBy { it.createdAt ?: 0L }.map { it.id }
                        }
                    }
                    val byId = available.associateBy { it.id }
                    val stories = playlist.orEmpty().mapNotNull(byId::get)
                    _uiState.value = if (stories.isEmpty()) UiState.Empty
                    else UiState.Success(StoryViewerContent(stories, account.uid, profile.collegeId))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this story."
                )
            }
        }
    }

    suspend fun getViewers(story: Story, collegeId: String): List<UserProfile> {
        val uid = authRepository.currentUser()?.uid
        if (uid == null || uid != story.authorId) return emptyList()
        val blocked = safetyRepository.getBlockedUids().toSet()
        return story.seenBy.asReversed().distinct()
            .filter { it != uid && it !in blocked }
            .chunked(30).flatMap { userRepository.getUsers(it, collegeId) }
    }

    fun markSeen(storyId: String) {
        viewModelScope.launch {
            try {
                storyRepository.markSeen(storyId)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                // Seen state is best effort; the viewer keeps working.
            }
        }
    }
}
