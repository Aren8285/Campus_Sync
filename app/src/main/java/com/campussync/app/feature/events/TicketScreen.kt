package com.campussync.app.feature.events

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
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
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.UserRepository
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Everything the ticket screen shows. Loaded once, so the QR works offline. */
data class TicketContent(
    val event: CampusEvent,
    val profile: UserProfile,
    val registration: EventRegistration
)

@HiltViewModel
class TicketViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val eventRepository: EventRepository
) : ViewModel() {

    private val eventId: String =
        savedStateHandle.get<String>(Routes.EventIdArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<TicketContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<TicketContent>> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (eventId.isBlank()) {
            _uiState.value = UiState.Error("This ticket link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val profile = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening your ticket.")
                val event = eventRepository.getEvent(eventId)
                    ?: throw AppException("This event is no longer available.")
                val registration = eventRepository.getMyRegistration(eventId)
                    ?: throw AppException("You're not registered for this event.")
                if (registration.checkInCode.isBlank()) {
                    throw AppException(
                        "This ticket has no code. Unregister, then register again."
                    )
                }

                _uiState.value = UiState.Success(
                    TicketContent(
                        event = event,
                        profile = profile,
                        registration = registration
                    )
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your ticket."
                )
            }
        }
    }
}

@Composable
fun TicketScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TicketViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    KeepScreenBright()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "My ticket", onBack = onBack)

            when (val ticketState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Preparing your ticket..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = ticketState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> TicketBody(
                    content = ticketState.data,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TicketBody(
    content: TicketContent,
    modifier: Modifier = Modifier
) {
    val payload = ticketPayload(
        eventId = content.event.id,
        uid = content.registration.uid,
        checkInCode = content.registration.checkInCode
    )
    val qrBitmap = remember(payload) { encodeQr(payload) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = content.event.title.ifBlank { "Untitled event" },
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )

        Text(
            text = content.profile.name.ifBlank { "Student" },
            style = MaterialTheme.typography.titleMedium
        )

        Text(
            text = "@${content.profile.username}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // The bitmap carries its own white margin, so the code stays scannable in
        // both light and dark themes without adding a colour token.
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(16.dp))
        ) {
            if (qrBitmap != null) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "Ticket QR code",
                    modifier = Modifier
                        .padding(12.dp)
                        .size(260.dp)
                )
            } else {
                Text(
                    text = "This ticket could not be shown.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }

        Text(
            text = "Show this code at the door.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Text(
            text = formatEventRange(content.event.startsAt, content.event.endsAt),
            style = MaterialTheme.typography.labelMedium
        )

        if (content.event.venue.isNotBlank()) {
            Text(
                text = content.event.venue,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (content.registration.checkedIn) {
            TagChip(text = "Checked in")
        }
    }
}

/** The short string the scanner reads: "CS1|eventId|uid|checkInCode". */
fun ticketPayload(eventId: String, uid: String, checkInCode: String): String =
    "$TICKET_PREFIX|$eventId|$uid|$checkInCode"

const val TICKET_PREFIX = "CS1"

/**
 * Draws the QR code with a white background and black modules, which scanners
 * read most reliably. ZXing runs on the device, so no network is involved.
 */
private fun encodeQr(content: String): Bitmap? = runCatching {
    val size = 720
    val hints = mapOf(
        EncodeHintType.MARGIN to 2,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val row = y * size
        for (x in 0 until size) {
            pixels[row + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
        }
    }

    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
}.getOrNull()

/**
 * Ticket screens are shown in dim venues, so the screen is set to full brightness
 * while this composable is in the tree and restored on exit.
 */
@Composable
private fun KeepScreenBright() {
    val view = LocalView.current

    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val previous = window?.attributes?.screenBrightness

        window?.let { current ->
            current.attributes = current.attributes.apply { screenBrightness = 1f }
        }

        onDispose {
            window?.let { current ->
                current.attributes = current.attributes.apply {
                    screenBrightness = previous ?: -1f
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
