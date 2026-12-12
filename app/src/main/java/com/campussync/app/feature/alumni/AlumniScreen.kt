package com.campussync.app.feature.alumni

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AlumniProfile
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AlumniCursor
import com.campussync.app.domain.repository.AlumniRepository
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class AlumniSection(val label: String) {
    Directory("Directory"),
    Mentorship("Mentorship"),
    Career("Career"),
    Jobs("Jobs")
}

data class AlumniHub(
    val role: String = "student",
    val name: String = ""
) {
    val isAlumni: Boolean get() = role == "alumni"
    val canPostJobs: Boolean get() = role in listOf("alumni", "faculty", "admin")
}

@HiltViewModel
class AlumniHubViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<AlumniHub>>(UiState.Loading)
    val uiState: StateFlow<UiState<AlumniHub>> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        val uid = authRepository.currentUser()?.uid
        if (uid == null) {
            _uiState.value = UiState.Error("You're signed out. Please log in again.")
            return
        }

        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val profile: UserProfile? = userRepository.getUser(uid)
                _uiState.value = if (profile == null) {
                    UiState.Empty
                } else {
                    UiState.Success(AlumniHub(role = profile.role, name = profile.name))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the alumni area."
                )
            }
        }
    }
}

@Composable
fun AlumniScreen(
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenMyProfile: () -> Unit,
    onOpenMyMentorship: () -> Unit,
    onCreateCareerPost: () -> Unit,
    onOpenCareerPost: (String) -> Unit,
    onCreateJobPost: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlumniHubViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(AlumniSection.Directory) }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "Alumni", onBack = onBack)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlumniSection.entries.forEach { entry ->
                FilterChip(
                    selected = section == entry,
                    onClick = { section = entry },
                    label = { Text(text = entry.label) }
                )
            }
        }

        when (val hubState = state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Opening the alumni area..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = hubState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "Your profile isn't set up yet."
            )

            is UiState.Success -> Column(modifier = Modifier.weight(1f)) {
                if (hubState.data.isAlumni) {
                    OutlinedButton(
                        onClick = onOpenMyProfile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(text = "Edit my alumni profile")
                    }
                }

                when (section) {
                    AlumniSection.Directory -> AlumniDirectorySection(
                        modifier = Modifier.weight(1f),
                        onOpenProfile = onOpenProfile
                    )

                    AlumniSection.Mentorship -> MentorshipSection(
                        modifier = Modifier.weight(1f),
                        onOpenMyMentorship = onOpenMyMentorship
                    )

                    AlumniSection.Career -> CareerSection(
                        modifier = Modifier.weight(1f),
                        isAlumni = hubState.data.isAlumni,
                        onCreate = onCreateCareerPost,
                        onOpenPost = onOpenCareerPost
                    )

                    AlumniSection.Jobs -> JobsSection(
                        modifier = Modifier.weight(1f),
                        canPost = hubState.data.canPostJobs,
                        onCreate = onCreateJobPost
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Directory

data class AlumniDirectoryContent(
    val profiles: List<AlumniProfile>,
    val industry: String,
    val mentorOnly: Boolean,
    val hasMore: Boolean,
    val isLoadingMore: Boolean
)

@HiltViewModel
class AlumniDirectoryViewModel @Inject constructor(
    private val alumniRepository: AlumniRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<AlumniDirectoryContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<AlumniDirectoryContent>> = _uiState.asStateFlow()

    private var cursor: AlumniCursor? = null
    private var industry = ""
    private var mentorOnly = false

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val page = alumniRepository.getDirectory(
                    industry = industry.takeIf { it.isNotBlank() },
                    mentorOnly = mentorOnly,
                    cursor = null
                )
                cursor = page.next
                _uiState.value = if (page.profiles.isEmpty()) {
                    UiState.Empty
                } else {
                    UiState.Success(
                        AlumniDirectoryContent(
                            profiles = page.profiles,
                            industry = industry,
                            mentorOnly = mentorOnly,
                            hasMore = page.next != null,
                            isLoadingMore = false
                        )
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the alumni directory."
                )
            }
        }
    }

    fun setIndustry(value: String) {
        industry = value.trim().lowercase()
        mentorOnly = false
        load()
    }

    fun setMentorOnly(value: Boolean) {
        mentorOnly = value
        if (value) industry = ""
        load()
    }

    fun clearFilters() {
        industry = ""
        mentorOnly = false
        load()
    }

    fun loadMore() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (content.isLoadingMore || !content.hasMore) return
        val next = cursor ?: return

        _uiState.value = UiState.Success(content.copy(isLoadingMore = true))

        viewModelScope.launch {
            try {
                val page = alumniRepository.getDirectory(
                    industry = industry.takeIf { it.isNotBlank() },
                    mentorOnly = mentorOnly,
                    cursor = next
                )
                cursor = page.next
                _uiState.value = UiState.Success(
                    content.copy(
                        profiles = content.profiles + page.profiles,
                        hasMore = page.next != null,
                        isLoadingMore = false
                    )
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Success(content.copy(isLoadingMore = false))
            }
        }
    }
}

@Composable
private fun AlumniDirectorySection(
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlumniDirectoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var industryText by rememberSaveable { mutableStateOf("") }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = industryText,
                onValueChange = { if (it.length <= 60) industryText = it },
                label = { Text(text = "Industry") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            TextButton(onClick = { viewModel.setIndustry(industryText) }) {
                Text(text = "Apply")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = (state as? UiState.Success)?.data?.mentorOnly == true,
                onClick = { viewModel.setMentorOnly(true) },
                label = { Text(text = "Open to mentor") }
            )
            TextButton(onClick = {
                industryText = ""
                viewModel.clearFilters()
            }) {
                Text(text = "Clear")
            }
        }

        when (val directoryState = state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Loading alumni..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = directoryState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "No alumni match this filter yet."
            )

            is UiState.Success -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(directoryState.data.profiles, key = { it.uid }) { profile ->
                    AlumniCard(profile = profile, onClick = { onOpenProfile(profile.uid) })
                }

                if (directoryState.data.hasMore) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (directoryState.data.isLoadingMore) {
                                CircularProgressIndicator()
                            } else {
                                OutlinedButton(onClick = viewModel::loadMore) {
                                    Text(text = "Load more")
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
private fun AlumniCard(profile: AlumniProfile, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = profile.name.ifBlank { "Alumnus" },
                style = MaterialTheme.typography.titleMedium
            )

            val position = listOf(profile.jobTitle, profile.company)
                .filter { it.isNotBlank() }
                .joinToString(separator = " at ")
            if (position.isNotBlank()) {
                Text(
                    text = position,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val details = listOf(profile.industry, profile.location)
                .filter { it.isNotBlank() }
                .joinToString(separator = " • ")
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (profile.openToMentor) TagChip(text = "Open to mentor")
                if (profile.graduationYear > 0) TagChip(text = "Class of ${profile.graduationYear}")
            }
        }
    }
}

// --------------------------------------------------------------- Mentorship

@Composable
private fun MentorshipSection(
    onOpenMyMentorship: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Mentorship",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Ask an alumnus who is open to mentoring for advice. A student can " +
                "have two pending requests at a time; the app checks that limit because " +
                "rules cannot count documents.",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "Your requests and the requests you receive are in one place.",
            style = MaterialTheme.typography.bodyMedium
        )
        Button(
            onClick = onOpenMyMentorship,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "My mentorship")
        }
    }
}
