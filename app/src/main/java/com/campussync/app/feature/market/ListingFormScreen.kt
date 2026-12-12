package com.campussync.app.feature.market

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.DropdownField
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.DealType
import com.campussync.app.data.model.ListingCategory
import com.campussync.app.data.model.ListingCondition
import com.campussync.app.data.model.ListingDraft
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.MarketRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ListingFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val marketRepository: MarketRepository
) : ViewModel() {

    private val listingId: String =
        savedStateHandle.get<String>(Routes.ListingIdArg).orEmpty()

    val isEditing: Boolean = listingId.isNotBlank()

    private val _uiState = MutableStateFlow<UiState<UserProfile>>(UiState.Loading)
    val uiState: StateFlow<UiState<UserProfile>> = _uiState.asStateFlow()

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    private val _description = MutableStateFlow("")
    val description: StateFlow<String> = _description.asStateFlow()

    private val _category = MutableStateFlow(ListingCategory.Books)
    val category: StateFlow<ListingCategory> = _category.asStateFlow()

    private val _dealType = MutableStateFlow(DealType.Sell)
    val dealType: StateFlow<DealType> = _dealType.asStateFlow()

    private val _price = MutableStateFlow("")
    val price: StateFlow<String> = _price.asStateFlow()

    private val _condition = MutableStateFlow(ListingCondition.Good)
    val condition: StateFlow<ListingCondition> = _condition.asStateFlow()

    private val _pickup = MutableStateFlow("")
    val pickup: StateFlow<String> = _pickup.asStateFlow()

    private val _imageOne = MutableStateFlow("")
    val imageOne: StateFlow<String> = _imageOne.asStateFlow()

    private val _imageTwo = MutableStateFlow("")
    val imageTwo: StateFlow<String> = _imageTwo.asStateFlow()

    private val _imageThree = MutableStateFlow("")
    val imageThree: StateFlow<String> = _imageThree.asStateFlow()

    private val _imageFour = MutableStateFlow("")
    val imageFour: StateFlow<String> = _imageFour.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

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
                    ?: throw AppException("Finish your profile before selling.")
                profile = loaded

                if (isEditing) {
                    val listing = marketRepository.getListing(listingId)
                        ?: throw AppException("This listing is no longer available.")
                    if (listing.sellerId != loaded.uid) {
                        throw AppException("You can only edit your own listings.")
                    }

                    _title.value = listing.title
                    _description.value = listing.description
                    _category.value = listing.category
                    _dealType.value = listing.dealType
                    _price.value = if (listing.price > 0L) listing.price.toString() else ""
                    _condition.value = listing.condition
                    _pickup.value = listing.pickupLocation
                    _imageOne.value = listing.imageUrls.getOrNull(0).orEmpty()
                    _imageTwo.value = listing.imageUrls.getOrNull(1).orEmpty()
                    _imageThree.value = listing.imageUrls.getOrNull(2).orEmpty()
                    _imageFour.value = listing.imageUrls.getOrNull(3).orEmpty()
                }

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
        if (value.length > MarketRepository.MAX_TITLE) return
        _title.value = value
    }

    fun onDescriptionChange(value: String) {
        if (value.length > MarketRepository.MAX_DESCRIPTION) return
        _description.value = value
    }

    fun onPriceChange(value: String) {
        if (value.length > 12) return
        if (value.any { !it.isDigit() && it != ',' }) return
        _price.value = value
    }

    fun onPickupChange(value: String) {
        if (value.length > MarketRepository.MAX_PICKUP) return
        _pickup.value = value
    }

    fun setCategory(value: ListingCategory) {
        _category.value = value
    }

    fun setDealType(value: DealType) {
        _dealType.value = value
    }

    fun setCondition(value: ListingCondition) {
        _condition.value = value
    }

    fun onImageChange(index: Int, value: String) {
        if (value.length > MarketRepository.MAX_IMAGE_LINK && !isCampusImage(value)) return
        when (index) {
            0 -> _imageOne.value = value
            1 -> _imageTwo.value = value
            2 -> _imageThree.value = value
            else -> _imageFour.value = value
        }
    }

    fun save() {
        val currentProfile = profile ?: return
        if (_isSaving.value) return

        _isSaving.value = true

        viewModelScope.launch {
            try {
                val draft = ListingDraft(
                    title = _title.value,
                    description = _description.value,
                    category = _category.value,
                    dealType = _dealType.value,
                    price = _price.value,
                    condition = _condition.value,
                    pickupLocation = _pickup.value,
                    imageUrls = listOf(
                        _imageOne.value,
                        _imageTwo.value,
                        _imageThree.value,
                        _imageFour.value
                    )
                )

                if (isEditing) {
                    marketRepository.updateListing(listingId, draft)
                } else {
                    marketRepository.createListing(currentProfile, draft)
                }

                _saved.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save this listing."
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}

@Composable
fun ListingFormScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ListingFormViewModel = hiltViewModel()
) {
    val imagePreparation = rememberImagePreparation()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val description by viewModel.description.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    val dealType by viewModel.dealType.collectAsStateWithLifecycle()
    val price by viewModel.price.collectAsStateWithLifecycle()
    val condition by viewModel.condition.collectAsStateWithLifecycle()
    val pickup by viewModel.pickup.collectAsStateWithLifecycle()
    val imageOne by viewModel.imageOne.collectAsStateWithLifecycle()
    val imageTwo by viewModel.imageTwo.collectAsStateWithLifecycle()
    val imageThree by viewModel.imageThree.collectAsStateWithLifecycle()
    val imageFour by viewModel.imageFour.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(saved) {
        if (saved) onSaved()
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
            ScreenHeader(
                title = if (viewModel.isEditing) "Edit listing" else "Sell something",
                onBack = onBack
            )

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
                        supportingText = { Text(text = "${title.length}/100") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = viewModel::onDescriptionChange,
                        label = { Text(text = "Description") },
                        supportingText = { Text(text = "${description.length}/1000") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DropdownField(
                        label = "Category",
                        placeholder = "Pick a category",
                        options = ListingCategory.entries,
                        selected = category,
                        optionLabel = { it.label },
                        onSelected = viewModel::setCategory
                    )

                    DropdownField(
                        label = "Deal type",
                        placeholder = "Pick a deal type",
                        options = DealType.entries,
                        selected = dealType,
                        optionLabel = { it.label },
                        onSelected = viewModel::setDealType
                    )

                    OutlinedTextField(
                        value = if (dealType == DealType.Sell) price else "",
                        onValueChange = viewModel::onPriceChange,
                        label = { Text(text = "Price") },
                        enabled = dealType == DealType.Sell,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = {
                            Text(
                                text = if (dealType == DealType.Sell) {
                                    "Required, above zero."
                                } else {
                                    "Free and Exchange listings have no price."
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    DropdownField(
                        label = "Condition",
                        placeholder = "Pick a condition",
                        options = ListingCondition.entries,
                        selected = condition,
                        optionLabel = { it.label },
                        onSelected = viewModel::setCondition
                    )

                    OutlinedTextField(
                        value = pickup,
                        onValueChange = viewModel::onPickupChange,
                        label = { Text(text = "Pickup location (optional)") },
                        placeholder = { Text(text = "Library gate") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Photos (optional)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ImageAttachmentField(
                        value = imageOne,
                        onValueChange = { viewModel.onImageChange(0, it) },
                        label = "Photo 1",
                        preparationState = imagePreparation,
                        enabled = !isSaving && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ImageAttachmentField(
                        value = imageTwo,
                        onValueChange = { viewModel.onImageChange(1, it) },
                        label = "Photo 2",
                        preparationState = imagePreparation,
                        enabled = !isSaving && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ImageAttachmentField(
                        value = imageThree,
                        onValueChange = { viewModel.onImageChange(2, it) },
                        label = "Photo 3",
                        preparationState = imagePreparation,
                        enabled = !isSaving && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ImageAttachmentField(
                        value = imageFour,
                        onValueChange = { viewModel.onImageChange(3, it) },
                        label = "Photo 4",
                        preparationState = imagePreparation,
                        enabled = !isSaving && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Choose up to four photos from your phone, or use image links.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = viewModel::save,
                        enabled = title.isNotBlank() &&
                            (dealType != DealType.Sell || price.isNotBlank()) &&
                            !isSaving && !imagePreparation.isPreparing,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(text = if (viewModel.isEditing) "Save changes" else "Post listing")
                        }
                    }
                }
            }
        }
    }
}
