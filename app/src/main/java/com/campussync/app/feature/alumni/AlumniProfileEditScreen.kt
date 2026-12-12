package com.campussync.app.feature.alumni

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.ProfileTextParser
import com.campussync.app.data.model.AlumniDraft
import com.campussync.app.domain.repository.AlumniRepository
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AlumniEditUiState(
    val load: UiState<String> = UiState.Loading,
    val company: String = "",
    val jobTitle: String = "",
    val industry: String = "",
    val location: String = "",
    val expertiseText: String = "",
    val bio: String = "",
    val linkedinUrl: String = "",
    val openToMentor: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false
)

@HiltViewModel
class AlumniProfileEditViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val alumniRepository: AlumniRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AlumniEditUiState())
    val uiState: StateFlow<AlumniEditUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        val uid = authRepository.currentUser()?.uid
        if (uid == null) {
            _uiState.update { it.copy(load = UiState.Error("You're signed out.")) }
            return
        }

        _uiState.update { it.copy(load = UiState.Loading, error = null) }

        viewModelScope.launch {
            try {
                val user = userRepository.getUser(uid)
                if (user == null) {
                    _uiState.update { it.copy(load = UiState.Empty) }
                    return@launch
                }

                val existing = alumniRepository.getMyProfile()
                _uiState.update {
                    it.copy(
                        load = UiState.Success(user.role),
                        company = existing?.company.orEmpty(),
                        jobTitle = existing?.jobTitle.orEmpty(),
                        industry = existing?.industry.orEmpty(),
                        location = existing?.location.orEmpty(),
                        expertiseText = existing?.expertise.orEmpty().joinToString(", "),
                        bio = existing?.bio.orEmpty(),
                        linkedinUrl = existing?.linkedinUrl.orEmpty(),
                        openToMentor = existing?.openToMentor ?: false
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        load = UiState.Error(
                            error.message ?: "We couldn't load your alumni profile."
                        )
                    )
                }
            }
        }
    }

    fun onCompanyChange(value: String) {
        if (value.length > 80) return
        _uiState.update { it.copy(company = value, error = null) }
    }

    fun onJobTitleChange(value: String) {
        if (value.length > 80) return
        _uiState.update { it.copy(jobTitle = value, error = null) }
    }

    fun onIndustryChange(value: String) {
        if (value.length > 60) return
        _uiState.update { it.copy(industry = value, error = null) }
    }

    fun onLocationChange(value: String) {
        if (value.length > 80) return
        _uiState.update { it.copy(location = value, error = null) }
    }

    fun onExpertiseChange(value: String) {
        _uiState.update { it.copy(expertiseText = value, error = null) }
    }

    fun onBioChange(value: String) {
        if (value.length > 500) return
        _uiState.update { it.copy(bio = value, error = null) }
    }

    fun onLinkedinChange(value: String) {
        if (value.length > 200) return
        _uiState.update { it.copy(linkedinUrl = value, error = null) }
    }

    fun onOpenToMentorChange(value: Boolean) {
        _uiState.update { it.copy(openToMentor = value, error = null) }
    }

    fun save() {
        val state = _uiState.value
        if (state.isSaving) return

        _uiState.update { it.copy(isSaving = true, error = null) }

        viewModelScope.launch {
            try {
                alumniRepository.saveProfile(
                    AlumniDraft(
                        company = state.company,
                        jobTitle = state.jobTitle,
                        industry = state.industry,
                        location = state.location,
                        expertise = ProfileTextParser.parseSkills(state.expertiseText),
                        bio = state.bio,
                        linkedinUrl = state.linkedinUrl,
                        openToMentor = state.openToMentor
                    )
                )
                _uiState.update { it.copy(isSaving = false, saved = true) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = error.message ?: "We couldn't save your alumni profile."
                    )
                }
            }
        }
    }
}

@Composable
fun AlumniProfileEditScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlumniProfileEditViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "My alumni profile", onBack = onBack)

        when (val loadState = state.load) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Loading your alumni profile..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = loadState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "Your profile isn't set up yet."
            )

            is UiState.Success -> {
                if (loadState.data != "alumni") {
                    EmptyView(
                        modifier = Modifier.weight(1f),
                        message = "Alumni profiles open after graduation. Your account " +
                            "becomes alumni automatically after your graduation month."
                    )
                    return@Column
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Everyone in your college can see this profile. Your name, " +
                            "username, department, and graduation year come from your " +
                            "student profile and can't be changed here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = state.company,
                        onValueChange = viewModel::onCompanyChange,
                        label = { Text(text = "Company or organisation") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = state.jobTitle,
                        onValueChange = viewModel::onJobTitleChange,
                        label = { Text(text = "Job title") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = state.industry,
                        onValueChange = viewModel::onIndustryChange,
                        label = { Text(text = "Industry") },
                        supportingText = { Text(text = "Used for the directory filter.") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = state.location,
                        onValueChange = viewModel::onLocationChange,
                        label = { Text(text = "Location") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = state.expertiseText,
                        onValueChange = viewModel::onExpertiseChange,
                        label = { Text(text = "Expertise") },
                        supportingText = {
                            Text(text = "Separate up to eight areas with commas.")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = state.bio,
                        onValueChange = viewModel::onBioChange,
                        label = { Text(text = "Bio") },
                        supportingText = { Text(text = "${state.bio.length}/500") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )

                    OutlinedTextField(
                        value = state.linkedinUrl,
                        onValueChange = viewModel::onLinkedinChange,
                        label = { Text(text = "LinkedIn link (optional)") },
                        supportingText = { Text(text = "Must start with https://") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Open to mentorship requests",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = state.openToMentor,
                            onCheckedChange = viewModel::onOpenToMentorChange
                        )
                    }

                    state.error?.let { error ->
                        Text(
                            text = error,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Button(
                        onClick = viewModel::save,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = if (state.isSaving) "Saving..." else "Save profile")
                    }
                }
            }
        }
    }
}
