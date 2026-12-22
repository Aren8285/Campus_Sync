package com.campussync.app.core.sharing

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.BusyButtonContent
import com.campussync.app.data.model.*
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.ChatRepository
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ShareRecipient(
    val key: String, val name: String, val detail: String,
    val chatId: String? = null, val person: UserProfile? = null, val enabled: Boolean = true
)

data class ShareState(
    val recipients: List<ShareRecipient> = emptyList(), val selected: Set<String> = emptySet(),
    val sent: Set<String> = emptySet(), val query: String = "", val loading: Boolean = true,
    val searching: Boolean = false, val sending: Boolean = false, val error: String? = null,
    val notice: String? = null
)

@HiltViewModel
class ShareViewModel @Inject constructor(
    private val auth: AuthRepository, private val chats: ChatRepository, private val safety: SafetyRepository
) : ViewModel() {
    private val _state = MutableStateFlow(ShareState())
    val state = _state.asStateFlow()
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var uid = ""
    private var blocked = emptySet<String>()
    private var conversations = emptyList<Chat>()
    private var students = emptyList<UserProfile>()
    private var found: UserProfile? = null
    private val selected = linkedMapOf<String, ShareRecipient>()

    fun close() { loadJob?.cancel(); searchJob?.cancel() }

    fun load() {
        if (_state.value.sending) return
        loadJob?.cancel(); searchJob?.cancel(); selected.clear(); found = null
        conversations = emptyList(); students = emptyList()
        _state.value = ShareState()
        loadJob = viewModelScope.launch {
            try {
                uid = auth.currentUser()?.uid ?: throw AppException("Please sign in to share in Campus Sync.")
                blocked = safety.getBlockedUids().toSet()
                students = chats.getStudents().filter { it.uid !in blocked }
                chats.observeChats().collect { value ->
                    conversations = value
                    publish()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, error = e.message ?: "Couldn't load recipients.")
            }
        }
    }

    fun search(value: String) {
        if (value.length > 60 || _state.value.sending) return
        searchJob?.cancel(); found = null
        _state.value = _state.value.copy(query = value, searching = false, error = null)
        publish()
        val term = value.trim().removePrefix("@")
        if (term.length < 3 || !term.matches(Regex("[a-zA-Z0-9_.]+"))) return
        searchJob = viewModelScope.launch {
            _state.value = _state.value.copy(searching = true)
            try {
                delay(300)
                found = chats.findStudentByUsername(term)?.takeIf { it.uid !in blocked }
                publish()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(error = e.message ?: "Couldn't search for this username.")
            } finally { _state.value = _state.value.copy(searching = false) }
        }
    }

    fun toggle(recipient: ShareRecipient) {
        if (_state.value.sending || !recipient.enabled || recipient.key in _state.value.sent) return
        if (selected.remove(recipient.key) == null) {
            if (selected.size >= 20) {
                _state.value = _state.value.copy(error = "Choose up to 20 recipients at a time."); return
            }
            selected[recipient.key] = recipient
        }
        _state.value = _state.value.copy(selected = selected.keys.toSet(), error = null)
    }

    fun send(content: SharedContent) {
        if (_state.value.sending || selected.isEmpty()) return
        val targets = selected.values.toList()
        _state.value = _state.value.copy(sending = true, error = null, notice = null)
        viewModelScope.launch {
            var firstError: String? = null
            var count = 0
            try {
                for (target in targets) {
                    try {
                        val chatId = target.chatId ?: chats.openDirectChat(checkNotNull(target.person))
                        chats.sendMessage(chatId, content.messageText, content.imageUrls.firstOrNull().orEmpty())
                        selected.remove(target.key)
                        count++
                        _state.value = _state.value.copy(sent = _state.value.sent + target.key, selected = selected.keys.toSet())
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (firstError == null) firstError = e.message ?: "Couldn't send to ${target.name}."
                    }
                }
                _state.value = _state.value.copy(
                    notice = if (count > 0) "Sent to $count ${if (count == 1) "recipient" else "recipients"}." else null,
                    error = firstError?.let { "$it Unsent recipients remain selected so you can retry." }
                )
            } finally { _state.value = _state.value.copy(sending = false) }
        }
    }

    private fun publish() {
        val people = (students + listOfNotNull(found)).distinctBy { it.uid }.associateBy { it.uid }
        val targets = conversations.filter { it.isMember(uid) }.mapNotNull { chat ->
            val other = chat.otherMemberId(uid)
            if (chat.type == ChatType.Direct && (other == null || other in blocked)) return@mapNotNull null
            val allowed = chat.status == ChatStatus.Accepted || chat.requestedBy == uid
            ShareRecipient(
                if (chat.type == ChatType.Direct) "person:$other" else "chat:${chat.id}",
                chat.titleFor(uid),
                if (!allowed) "Accept this request in Messages first" else if (chat.type == ChatType.Group) "Group" else people[other]?.username?.let { "@$it" } ?: "Direct message",
                chatId = chat.id, person = if (chat.type == ChatType.Direct) people[other] else null, enabled = allowed
            )
        }.toMutableList()
        val keys = targets.map { it.key }.toSet()
        people.values.filter { "person:${it.uid}" !in keys && it.uid != uid }.forEach {
            targets += ShareRecipient("person:${it.uid}", it.name, "@${it.username}", person = it)
        }
        val query = _state.value.query.trim().removePrefix("@")
        _state.value = _state.value.copy(
            loading = false,
            recipients = targets.filter { query.isBlank() || it.name.contains(query, true) || it.detail.contains(query, true) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(content: SharedContent, onDismiss: () -> Unit) {
    val viewModel: ShareViewModel = hiltViewModel(key = "share-${content.reference.kind}-${content.reference.id}")
    val state by viewModel.state.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    val context = LocalContext.current
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val scope = rememberCoroutineScope()
    var externalBusy by remember { mutableStateOf(false) }
    var localMessage by remember { mutableStateOf<String?>(null) }
    var photoFailure by remember { mutableStateOf(false) }
    val busy = rememberUpdatedState(state.sending || externalBusy)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(content.reference) { viewModel.load() }
    fun external(withPhotos: Boolean) {
        if (externalBusy || state.sending) return
        scope.launch {
            externalBusy = true; localMessage = null; photoFailure = false
            try {
                val intent = ExternalShare.prepare(context, content, withPhotos)
                context.startActivity(Intent.createChooser(intent, "Share ${content.reference.kind.label.lowercase()}"))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                photoFailure = withPhotos && content.imageUrls.isNotEmpty()
                localMessage = if (photoFailure) "Couldn't prepare the photos. Retry or share without photos." else "Couldn't open another app to share. Please try again."
            } finally { externalBusy = false }
        }
    }
    ModalBottomSheet(sheetState = sheetState, onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(if (keyboardVisible) 0.95f else 0.78f).imePadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Box(Modifier.fillMaxWidth().height(44.dp)) {
                Text("Share", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center))
                IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close sharing")
                }
            }
            OutlinedTextField(
                value = state.query, onValueChange = viewModel::search, enabled = !busy.value && !state.loading,
                placeholder = { Text("Search names or @username") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                shape = RoundedCornerShape(24.dp), singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                    disabledBorderColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
            if (state.loading || state.searching || externalBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            state.notice?.let { Text(it, color = Color(0xFF0095F6), modifier = Modifier.padding(vertical = 4.dp)) }
            localMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (state.error != null && state.recipients.isEmpty()) TextButton(onClick = viewModel::load, enabled = !busy.value) { Text("Retry") }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (!state.loading && !state.searching && state.recipients.isEmpty()) {
                    Text(if (state.query.isBlank()) "No people to show yet" else "No matches. Try the full @username.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ShareRecipientGrid(
                    state.recipients, state.selected, state.sent, enabled = !busy.value,
                    onToggle = viewModel::toggle, modifier = Modifier.fillMaxSize()
                )
            }
            if (!keyboardVisible) {
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    ShareOption(Icons.Outlined.IosShare, if (externalBusy) "Preparing…" else "Share to…", !busy.value) { external(true) }
                    ShareOption(Icons.Outlined.ContentCopy, "Copy link", !busy.value) {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Campus Sync link", content.reference.link))
                        localMessage = "Link copied. Recipients need Campus Sync to open it."
                    }
                }
            }
            if (photoFailure) TextButton(enabled = !busy.value, onClick = { external(false) }) { Text("Share without photos") }
            if (state.selected.isNotEmpty() || state.sending) Button(
                onClick = { viewModel.send(content) }, enabled = state.selected.isNotEmpty() && !busy.value,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0095F6), contentColor = Color.White),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp).padding(bottom = 4.dp)
            ) { BusyButtonContent(state.sending, if (state.sending) "Sending…" else "Send (${state.selected.size})") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ShareOption(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(80.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(23.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
