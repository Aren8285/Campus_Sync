package com.campussync.app.feature.knowledge

import com.campussync.app.core.ui.components.rememberImagePreparation
import com.campussync.app.core.ui.components.ImageAttachmentField
import com.campussync.app.core.util.isCampusImage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.DropdownField
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.DoubtDraft
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.DoubtRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class AskDoubtViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val doubtRepository: DoubtRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<UserProfile>>(UiState.Loading)
    val uiState: StateFlow<UiState<UserProfile>> = _uiState.asStateFlow()

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    private val _body = MutableStateFlow("")
    val body: StateFlow<String> = _body.asStateFlow()

    private val _subject = MutableStateFlow("")
    val subject: StateFlow<String> = _subject.asStateFlow()

    private val _department = MutableStateFlow("")
    val department: StateFlow<String> = _department.asStateFlow()

    private val _semester = MutableStateFlow(1)
    val semester: StateFlow<Int> = _semester.asStateFlow()

    private val _imageOne = MutableStateFlow("")
    val imageOne: StateFlow<String> = _imageOne.asStateFlow()

    private val _imageTwo = MutableStateFlow("")
    val imageTwo: StateFlow<String> = _imageTwo.asStateFlow()

    private val _imageThree = MutableStateFlow("")
    val imageThree: StateFlow<String> = _imageThree.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _posted = MutableStateFlow(false)
    val posted: StateFlow<Boolean> = _posted.asStateFlow()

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
                    ?: throw AppException("Finish your profile before asking a doubt.")
                profile = loaded
                _uiState.value = UiState.Success(loaded)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't prepare this form."
                )
            }
        }
    }

    fun onTitleChange(value: String) {
        if (value.length > DoubtRepository.MAX_TITLE) return
        _title.value = value
    }

    fun onBodyChange(value: String) {
        if (value.length > DoubtRepository.MAX_BODY) return
        _body.value = value
    }

    fun onSubjectChange(value: String) {
        if (value.length > DoubtRepository.MAX_SUBJECT) return
        _subject.value = value
    }

    fun onDepartmentChange(value: String) {
        if (value.length > DoubtRepository.MAX_DEPARTMENT) return
        _department.value = value
    }

    fun setSemester(value: Int) {
        _semester.value = value
    }

    fun onImageOneChange(value: String) {
        if (value.length > DoubtRepository.MAX_IMAGE_LINK && !isCampusImage(value)) return
        _imageOne.value = value
    }

    fun onImageTwoChange(value: String) {
        if (value.length > DoubtRepository.MAX_IMAGE_LINK && !isCampusImage(value)) return
        _imageTwo.value = value
    }

    fun onImageThreeChange(value: String) {
        if (value.length > DoubtRepository.MAX_IMAGE_LINK && !isCampusImage(value)) return
        _imageThree.value = value
    }

    fun submit() {
        if (_isSubmitting.value) return
        val currentProfile = profile ?: return

        _isSubmitting.value = true

        viewModelScope.launch {
            try {
                doubtRepository.createDoubt(
                    author = currentProfile,
                    draft = DoubtDraft(
                        title = _title.value,
                        body = _body.value,
                        subject = _subject.value,
                        department = _department.value,
                        semester = _semester.value,
                        imageUrls = listOf(_imageOne.value, _imageTwo.value, _imageThree.value)
                    )
                )
                _posted.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't post this doubt."
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}

@Composable
fun AskDoubtScreen(
    onBack: () -> Unit,
    onPosted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AskDoubtViewModel = hiltViewModel()
) {
    val imagePreparation = rememberImagePreparation()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val body by viewModel.body.collectAsStateWithLifecycle()
    val subject by viewModel.subject.collectAsStateWithLifecycle()
    val department by viewModel.department.collectAsStateWithLifecycle()
    val semester by viewModel.semester.collectAsStateWithLifecycle()
    val imageOne by viewModel.imageOne.collectAsStateWithLifecycle()
    val imageTwo by viewModel.imageTwo.collectAsStateWithLifecycle()
    val imageThree by viewModel.imageThree.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val posted by viewModel.posted.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(posted) {
        if (posted) onPosted()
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
            ScreenHeader(title = "Ask a doubt", onBack = onBack)

            when (val formState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Preparing the form..."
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
                        supportingText = { Text(text = "${title.length}/120") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = body,
                        onValueChange = viewModel::onBodyChange,
                        label = { Text(text = "What do you need help with?") },
                        supportingText = { Text(text = "${body.length}/1500") },
                        minLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = subject,
                        onValueChange = viewModel::onSubjectChange,
                        label = { Text(text = "Subject") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = department,
                        onValueChange = viewModel::onDepartmentChange,
                        label = { Text(text = "Department (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DropdownField(
                        label = "Semester",
                        placeholder = "Pick a semester",
                        options = DoubtRepository.SEMESTER_OPTIONS,
                        selected = semester,
                        optionLabel = { "Semester $it" },
                        onSelected = viewModel::setSemester
                    )

                    Text(
                        text = "Photos (optional)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ImageAttachmentField(
                        value = imageOne,
                        onValueChange = viewModel::onImageOneChange,
                        label = "Photo 1",
                        preparationState = imagePreparation,
                        enabled = !isSubmitting && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )

                    ImageAttachmentField(
                        value = imageTwo,
                        onValueChange = viewModel::onImageTwoChange,
                        label = "Photo 2",
                        preparationState = imagePreparation,
                        enabled = !isSubmitting && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )

                    ImageAttachmentField(
                        value = imageThree,
                        onValueChange = viewModel::onImageThreeChange,
                        label = "Photo 3",
                        preparationState = imagePreparation,
                        enabled = !isSubmitting && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Choose photos from your phone or use HTTPS image links.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = viewModel::submit,
                        enabled = title.isNotBlank() &&
                            body.isNotBlank() &&
                            subject.isNotBlank() &&
                            !isSubmitting && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(text = "Post doubt")
                        }
                    }
                }
            }
        }
    }
}
