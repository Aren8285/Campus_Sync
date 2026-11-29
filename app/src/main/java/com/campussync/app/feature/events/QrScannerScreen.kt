package com.campussync.app.feature.events

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.EventRegistration
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.UserRepository
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ScannerContent(
    val event: CampusEvent,
    val registrations: List<EventRegistration>
) {
    val checkedInCount: Int get() = registrations.count { it.checkedIn }
}

/** What the host sees after a scan or a manual check-in. */
sealed interface ScanResult {
    data class CheckedIn(val name: String, val username: String) : ScanResult

    data class AlreadyCheckedIn(val name: String) : ScanResult

    data object Invalid : ScanResult
}

@HiltViewModel
class QrScannerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val eventRepository: EventRepository
) : ViewModel() {

    private val eventId: String =
        savedStateHandle.get<String>(Routes.EventIdArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<ScannerContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<ScannerContent>> = _uiState.asStateFlow()

    private val _result = MutableStateFlow<ScanResult?>(null)
    val result: StateFlow<ScanResult?> = _result.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var event: CampusEvent? = null
    private var registrations = emptyList<EventRegistration>()
    private var observeJob: Job? = null
    private var lastCode: String? = null
    private var lastScanAt = 0L
    private var checking = false

    init {
        load()
    }

    fun load() {
        if (eventId.isBlank()) {
            _uiState.value = UiState.Error("This scanner link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val profile = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before scanning tickets.")
                val loaded = eventRepository.getEvent(eventId)
                    ?: throw AppException("This event is no longer available.")
                if (!loaded.isHost(profile.uid)) {
                    throw AppException("Only the host can scan tickets for this event.")
                }

                event = loaded
                observeRegistrations()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't open the scanner."
                )
            }
        }
    }

    /** Called by the camera analyzer and the manual list. */
    fun onCode(raw: String) {
        if (_result.value != null || checking) return

        val now = System.currentTimeMillis()
        if (raw == lastCode && now - lastScanAt < SCAN_COOLDOWN_MS) return
        lastCode = raw
        lastScanAt = now

        val parts = raw.trim().split('|')
        if (parts.size != 4 || parts[0] != TICKET_PREFIX || parts[1] != eventId) {
            _result.value = ScanResult.Invalid
            return
        }

        val uid = parts[2]
        val code = parts[3]
        checking = true

        viewModelScope.launch {
            try {
                // The host's device trusts its own Firestore read: the code stored
                // on the registration is the only proof the ticket is genuine.
                val registration = eventRepository.getRegistration(eventId, uid)

                _result.value = when {
                    registration == null || registration.checkInCode != code ->
                        ScanResult.Invalid

                    registration.checkedIn ->
                        ScanResult.AlreadyCheckedIn(registration.name)

                    else -> {
                        eventRepository.setCheckedIn(eventId, uid, checkedIn = true)
                        ScanResult.CheckedIn(
                            name = registration.name.ifBlank { "Student" },
                            username = registration.username
                        )
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't check this ticket."
            } finally {
                checking = false
            }
        }
    }

    fun setCheckedIn(uid: String, checkedIn: Boolean) {
        if (checking) return
        checking = true

        viewModelScope.launch {
            try {
                eventRepository.setCheckedIn(eventId, uid, checkedIn)
                _result.value = if (checkedIn) {
                    val student = registrations.firstOrNull { it.uid == uid }
                    ScanResult.CheckedIn(
                        name = student?.name.orEmpty().ifBlank { "Student" },
                        username = student?.username.orEmpty()
                    )
                } else {
                    null
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update this check-in."
            } finally {
                checking = false
            }
        }
    }

    fun clearResult() {
        _result.value = null
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun observeRegistrations() {
        if (observeJob != null) return

        observeJob = viewModelScope.launch {
            try {
                eventRepository.observeRegistrations(eventId).collect { value ->
                    registrations = value
                    publish()
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the registered students."
                )
            }
        }
    }

    private fun publish() {
        val currentEvent = event ?: return
        _uiState.value = UiState.Success(
            ScannerContent(event = currentEvent, registrations = registrations)
        )
    }

    private companion object {
        const val SCAN_COOLDOWN_MS = 3_000L
    }
}

@Composable
fun QrScannerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: QrScannerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    // The permission is requested only here, when the host opens the scanner.
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    // Results clear themselves so the host can scan the next ticket.
    LaunchedEffect(result) {
        if (result != null) {
            delay(RESULT_VISIBLE_MS)
            viewModel.clearResult()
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
            ScreenHeader(title = "Scan tickets", onBack = onBack)

            when (val scannerState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Opening the scanner..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = scannerState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> ScannerBody(
                    content = scannerState.data,
                    result = result,
                    hasCameraPermission = hasCameraPermission,
                    onRequestPermission = {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onCode = viewModel::onCode,
                    onSetCheckedIn = viewModel::setCheckedIn,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ScannerBody(
    content: ScannerContent,
    result: ScanResult?,
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    onCode: (String) -> Unit,
    onSetCheckedIn: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
        ) {
            if (hasCameraPermission) {
                QrScannerPreview(onCode = onCode, modifier = Modifier.fillMaxSize())
            } else {
                CameraPermissionPrompt(onRequestPermission = onRequestPermission)
            }

            if (result != null) {
                ScanResultOverlay(result = result)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${content.checkedInCount} / ${content.event.registeredCount} checked in",
                style = MaterialTheme.typography.titleSmall
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                label = { Text(text = "Can't scan? Search a username") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth()
            )
        }

        ManualList(
            registrations = content.registrations,
            query = query,
            onSetCheckedIn = onSetCheckedIn
        )
    }
}

@Composable
private fun ManualList(
    registrations: List<EventRegistration>,
    query: String,
    onSetCheckedIn: (String, Boolean) -> Unit
) {
    val matches = remember(registrations, query) {
        val trimmed = query.trim().removePrefix("@")
        if (trimmed.isBlank()) {
            emptyList()
        } else {
            registrations
                .filter {
                    it.username.contains(trimmed, ignoreCase = true) ||
                        it.name.contains(trimmed, ignoreCase = true)
                }
                .take(MANUAL_RESULT_LIMIT)
        }
    }

    if (query.isBlank()) {
        Text(
            text = "Search a registered student to check them in without the camera.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        return
    }

    if (matches.isEmpty()) {
        Text(
            text = "No registered student matches that search.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(matches, key = { it.uid }) { student ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = student.name.ifBlank { "Student" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "@${student.username}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (student.checkedIn) {
                    TagChip(text = "Checked in")
                    TextButton(onClick = { onSetCheckedIn(student.uid, false) }) {
                        Text(text = "Undo")
                    }
                } else {
                    OutlinedButton(onClick = { onSetCheckedIn(student.uid, true) }) {
                        Text(text = "Check in")
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionPrompt(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Camera access is off",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Allow the camera to scan tickets, or check students in by username below.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )
        OutlinedButton(
            onClick = onRequestPermission,
            modifier = Modifier.padding(top = 12.dp)
        ) {
            Text(text = "Allow camera")
        }
    }
}

@Composable
private fun ScanResultOverlay(result: ScanResult) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when (result) {
                is ScanResult.CheckedIn -> {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Checked in: ${result.name}",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    if (result.username.isNotBlank()) {
                        Text(
                            text = "@${result.username}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is ScanResult.AlreadyCheckedIn -> {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Already checked in",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    Text(
                        text = result.name.ifBlank { "Student" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                ScanResult.Invalid -> {
                    Icon(
                        imageVector = Icons.Outlined.Cancel,
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Invalid ticket",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    Text(
                        text = "This code is not for this event.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * CameraX preview with ML Kit barcode scanning. Only QR codes are decoded, and
 * only the newest frame is analysed so a slow device does not build a backlog.
 */
@Composable
private fun QrScannerPreview(
    onCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnCode by rememberUpdatedState(onCode)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var analysis: ImageAnalysis? = null

        providerFuture.addListener(
            {
                val cameraProvider = runCatching { providerFuture.get() }.getOrNull()
                if (cameraProvider == null) return@addListener

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    analyzeFrame(imageProxy, scanner, currentOnCode)
                }

                provider = cameraProvider
                analysis = imageAnalysis

                runCatching {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                    )
                }
            },
            mainExecutor
        )

        onDispose {
            provider?.unbindAll()
            analysis?.clearAnalyzer()
            scanner.close()
            analysisExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@OptIn(ExperimentalGetImage::class)
private fun analyzeFrame(
    imageProxy: ImageProxy,
    scanner: BarcodeScanner,
    onCode: (String) -> Unit
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null) {
        imageProxy.close()
        return
    }

    val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

    scanner.process(input)
        .addOnSuccessListener { barcodes ->
            barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                ?.rawValue
                ?.let(onCode)
        }
        .addOnCompleteListener { imageProxy.close() }
}

private const val RESULT_VISIBLE_MS = 2_200L
private const val MANUAL_RESULT_LIMIT = 20
