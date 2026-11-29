package com.campussync.app.feature.safety

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.location.LastKnownLocation
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.SosAlert
import com.campussync.app.data.model.SosStatus
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.SosRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SosReady(val emergencyContactPhone: String = "")

data class SosUiState(
    val load: UiState<SosReady> = UiState.Loading,
    val alert: SosAlert? = null,
    val note: String = "",
    val isSending: Boolean = false,
    val cooldownSeconds: Int = 0,
    val error: String? = null,
    val notice: String? = null
)

@HiltViewModel
class SosViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val sosRepository: SosRepository,
    private val lastKnownLocation: LastKnownLocation
) : ViewModel() {

    private val _uiState = MutableStateFlow(SosUiState())
    val uiState: StateFlow<SosUiState> = _uiState.asStateFlow()

    private var cooldownJob: Job? = null

    init {
        load()
    }

    fun load() {
        val uid = authRepository.currentUser()?.uid
        if (uid == null) {
            _uiState.update {
                it.copy(load = UiState.Error("You're signed out. Please log in again."))
            }
            return
        }

        if (_uiState.value.isSending) return
        _uiState.update { it.copy(load = UiState.Loading, error = null, notice = null) }

        viewModelScope.launch {
            try {
                val profile = userRepository.getUser(uid)
                if (profile == null) {
                    _uiState.update { it.copy(load = UiState.Empty) }
                    return@launch
                }

                val existing = sosRepository.myAlert()
                val cooldown = existing?.let { remainingCooldown(it) } ?: 0

                _uiState.update {
                    it.copy(
                        load = UiState.Success(
                            SosReady(emergencyContactPhone = profile.emergencyContactPhone)
                        ),
                        alert = existing?.takeIf { alert -> alert.status.isOpen },
                        cooldownSeconds = cooldown
                    )
                }

                if (cooldown > 0) startCooldown(cooldown)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        load = UiState.Error(
                            error.message ?: "We couldn't load Campus SOS."
                        )
                    )
                }
            }
        }
    }

    fun retry() = load()

    fun onNoteChange(value: String) {
        if (value.length > MAX_LOCATION_NOTE) return
        _uiState.update { it.copy(note = value) }
    }

    /** Called after the permission prompt closes, granted or not. */
    fun send() {
        val state = _uiState.value
        if (state.isSending || state.alert?.status?.isOpen == true) return
        if (state.cooldownSeconds > 0) return

        _uiState.update { it.copy(isSending = true, error = null, notice = null) }

        viewModelScope.launch {
            try {
                // One alert per student: never overwrite a live alert.
                val existing = sosRepository.myAlert()
                if (existing != null && existing.status.isOpen) {
                    _uiState.update {
                        it.copy(isSending = false, alert = existing, cooldownSeconds = 0)
                    }
                    return@launch
                }

                val cooldown = existing?.let { remainingCooldown(it) } ?: 0
                if (cooldown > 0) {
                    _uiState.update {
                        it.copy(isSending = false, cooldownSeconds = cooldown)
                    }
                    startCooldown(cooldown)
                    return@launch
                }

                val location = lastKnownLocation.read()
                val alert = sosRepository.send(
                    locationNote = _uiState.value.note,
                    latitude = location?.first,
                    longitude = location?.second
                )

                _uiState.update {
                    it.copy(
                        isSending = false,
                        alert = alert,
                        note = "",
                        cooldownSeconds = 0
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isSending = false,
                        error = error.message ?: "We couldn't send your SOS alert."
                    )
                }
            }
        }
    }

    fun cancelAlert() {
        val alert = _uiState.value.alert ?: return
        if (alert.status != SosStatus.Active) return

        _uiState.update { it.copy(isSending = true, error = null) }

        viewModelScope.launch {
            try {
                sosRepository.cancel()
                _uiState.update {
                    it.copy(
                        isSending = false,
                        alert = null,
                        cooldownSeconds = COOLDOWN_SECONDS,
                        notice = "Alert cancelled. You can send another SOS in " +
                            "$COOLDOWN_SECONDS seconds."
                    )
                }
                startCooldown(COOLDOWN_SECONDS)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isSending = false,
                        error = error.message ?: "We couldn't cancel your alert."
                    )
                }
            }
        }
    }

    private fun startCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                _uiState.update { it.copy(cooldownSeconds = remaining) }
                delay(1_000)
                remaining -= 1
            }
            _uiState.update { it.copy(cooldownSeconds = 0) }
        }
    }

    private fun remainingCooldown(alert: SosAlert): Int {
        if (alert.status != SosStatus.Cancelled) return 0
        val updatedAt = alert.updatedAt ?: return 0
        val elapsed = System.currentTimeMillis() - updatedAt
        if (elapsed >= COOLDOWN_SECONDS * 1_000L) return 0
        return ((COOLDOWN_SECONDS * 1_000L - elapsed) / 1_000L).toInt() + 1
    }

    private companion object {
        const val MAX_LOCATION_NOTE = 200
        const val COOLDOWN_SECONDS = 60
    }
}

@Composable
fun SosScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SosViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Location is asked for only when the student holds the button, and the alert
    // is sent whatever the answer is.
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.send() }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "Campus SOS", onBack = onBack)

        when (val loadState = state.load) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Preparing Campus SOS..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = loadState.message,
                onRetry = viewModel::retry
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "Your profile isn't set up yet."
            )

            is UiState.Success -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SafetyDisclaimer()

                val alert = state.alert
                if (alert != null) {
                    AlertSentPanel(
                        alert = alert,
                        busy = state.isSending,
                        onCancel = viewModel::cancelAlert,
                        onCall = { dialNumber(context, "112") }
                    )
                } else {
                    Text(
                        text = "Hold the SOS button for three seconds. Release early to cancel.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        HoldToSendButton(
                            enabled = !state.isSending && state.cooldownSeconds == 0,
                            onActivated = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_FINE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED ||
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    ) == PackageManager.PERMISSION_GRANTED

                                if (granted) {
                                    viewModel.send()
                                } else {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            }
                        )
                    }

                    if (state.isSending) {
                        LoadingView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            message = "Sending your alert..."
                        )
                    }

                    if (state.cooldownSeconds > 0) {
                        Text(
                            text = "You cancelled an alert recently. You can send " +
                                "another SOS in ${state.cooldownSeconds}s.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    OutlinedTextField(
                        value = state.note,
                        onValueChange = viewModel::onNoteChange,
                        label = { Text(text = "Where are you? (optional)") },
                        supportingText = {
                            Text(text = "${state.note.length}/200 • For example, Library 2nd floor")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    Text(
                        text = "Your last known location is attached only if you allow " +
                            "location access. Otherwise this note is the only location " +
                            "security sees.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedButton(
                        onClick = { dialNumber(context, "112") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Call 112 instead")
                    }
                }

                state.notice?.let { notice ->
                    Text(text = notice, style = MaterialTheme.typography.bodyMedium)
                }

                state.error?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertSentPanel(
    alert: SosAlert,
    busy: Boolean,
    onCancel: () -> Unit,
    onCall: () -> Unit
) {
    Text(
        text = "Alert sent",
        style = MaterialTheme.typography.headlineMedium
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Status: ${alert.status.label}",
                style = MaterialTheme.typography.titleMedium
            )

            if (alert.status == SosStatus.Acknowledged) {
                Text(
                    text = "Acknowledged by " +
                        alert.acknowledgedByName.ifBlank { "college security" },
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Text(
                    text = "College security sees this while the app is open.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Text(
                text = alert.locationNote.ifBlank { "No location note." },
                style = MaterialTheme.typography.bodyMedium
            )

            if (alert.hasLocation) {
                Text(
                    text = "Location shared: ${alert.latitude}, ${alert.longitude}",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    text = "No coordinates were shared.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

        }
    }

    Button(
        onClick = onCancel,
        enabled = !busy && alert.status == SosStatus.Active,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = if (busy) "Cancelling..." else "Cancel alert")
    }

    OutlinedButton(
        onClick = onCall,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = "Call 112")
    }
}

@Composable
private fun HoldToSendButton(
    enabled: Boolean,
    onActivated: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }

    LaunchedEffect(holding) {
        if (holding) {
            progress.snapTo(0f)
            val result = progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = HOLD_MILLIS, easing = LinearEasing)
            )
            if (result.endReason == AnimationEndReason.Finished && holding) {
                holding = false
                onActivated()
            }
        } else {
            progress.snapTo(0f)
        }
    }

    Box(
        modifier = modifier.size(220.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            progress = { progress.value },
            modifier = Modifier.fillMaxSize(),
            strokeWidth = 6.dp,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant
        )

        Surface(
            modifier = Modifier
                .size(180.dp)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            holding = true
                            tryAwaitRelease()
                            holding = false
                        }
                    )
                },
            shape = CircleShape,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "SOS",
                    style = MaterialTheme.typography.headlineLarge,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

private const val HOLD_MILLIS = 3_000
