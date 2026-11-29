package com.campussync.app.feature.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.R
import com.campussync.app.core.notifications.EventReminderScheduler
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.data.local.AppSettingsStore
import com.campussync.app.data.model.LocalSettings
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.SettingsRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NotificationsSettingsViewModel @Inject constructor(
    private val store: AppSettingsStore,
    private val settingsRepository: SettingsRepository,
    private val scheduler: EventReminderScheduler,
    private val eventRepository: EventRepository,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository
) : ViewModel() {

    val settings: StateFlow<LocalSettings> = store.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = store.cached
    )

    private val _isSecurity = MutableStateFlow(false)
    val isSecurity: StateFlow<Boolean> = _isSecurity.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = authRepository.currentUser()?.uid ?: return@launch
            val profile = runCatching { userRepository.getUser(uid) }.getOrNull()
            _isSecurity.value = profile?.isModerator == true
        }
    }

    fun setMessages(value: Boolean) = update({ store.setMessages(value) })

    fun setEvents(value: Boolean) = update({ store.setEvents(value) }) {
        if (value) rescheduleEvents() else scheduler.cancelAll()
    }

    fun setCampusAlerts(value: Boolean) = update({ store.setCampusAlerts(value) })

    fun setSos(value: Boolean) = update({ store.setSos(value) })

    fun setMentorship(value: Boolean) = update({ store.setMentorship(value) })

    fun setQuietHours(enabled: Boolean, startMinutes: Int, endMinutes: Int) = update(
        { store.setQuietHours(enabled, startMinutes, endMinutes) }
    )

    fun clearMessage() {
        _message.value = null
    }

    private fun update(change: suspend () -> Unit, after: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                change()
                after()
                settingsRepository.mirrorNotifications(store.cached)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save that setting."
            }
        }
    }

    private fun rescheduleEvents() {
        viewModelScope.launch {
            runCatching {
                scheduler.sync(eventRepository.getMyEvents())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsSettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isSecurity by viewModel.isSecurity.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // null = closed, true = editing the start, false = editing the end.
    var editingStart by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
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
            ScreenHeader(
                title = stringResource(R.string.settings_notifications),
                onBack = onBack
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ToggleRow(
                    title = stringResource(R.string.settings_notify_messages),
                    note = stringResource(R.string.settings_notify_messages_note),
                    checked = settings.messages,
                    onCheckedChange = viewModel::setMessages
                )
                ToggleRow(
                    title = stringResource(R.string.settings_notify_events),
                    note = stringResource(R.string.settings_notify_events_note),
                    checked = settings.events,
                    onCheckedChange = viewModel::setEvents
                )
                ToggleRow(
                    title = stringResource(R.string.settings_notify_campus),
                    note = stringResource(R.string.settings_notify_campus_note),
                    checked = settings.campusAlerts,
                    onCheckedChange = viewModel::setCampusAlerts
                )
                if (isSecurity) {
                    ToggleRow(
                        title = stringResource(R.string.settings_notify_sos),
                        note = stringResource(R.string.settings_notify_sos_note),
                        checked = settings.sos,
                        onCheckedChange = viewModel::setSos
                    )
                }
                ToggleRow(
                    title = stringResource(R.string.settings_notify_mentorship),
                    note = stringResource(R.string.settings_notify_mentorship_note),
                    checked = settings.mentorship,
                    onCheckedChange = viewModel::setMentorship
                )

                SettingsDivider()

                ToggleRow(
                    title = stringResource(R.string.settings_quiet_hours),
                    note = stringResource(R.string.settings_quiet_hours_note),
                    checked = settings.quietHoursEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.setQuietHours(
                            enabled = enabled,
                            startMinutes = settings.quietStartMinutes,
                            endMinutes = settings.quietEndMinutes
                        )
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { editingStart = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.settings_quiet_start,
                                formatTime(settings.quietStartMinutes)
                            )
                        )
                    }
                    OutlinedButton(
                        onClick = { editingStart = false },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.settings_quiet_end,
                                formatTime(settings.quietEndMinutes)
                            )
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.settings_quiet_urgent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SettingsDivider()

                OutlinedButton(
                    onClick = {
                        // No new permission: open the app's own system page.
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.settings_notify_system))
                }
            }
        }
    }

    val target = editingStart
    if (target != null) {
        val initial = if (target) {
            settings.quietStartMinutes
        } else {
            settings.quietEndMinutes
        }
        // A fresh picker state per field, so opening End does not show Start's time.
        key(target) {
        val pickerState = rememberTimePickerState(
            initialHour = initial / 60,
            initialMinute = initial % 60,
            is24Hour = true
        )

        AlertDialog(
            onDismissRequest = { editingStart = null },
            title = {
                Text(
                    text = if (target) {
                        stringResource(R.string.settings_quiet_start_title)
                    } else {
                        stringResource(R.string.settings_quiet_end_title)
                    }
                )
            },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val minutes = pickerState.hour * 60 + pickerState.minute
                        viewModel.setQuietHours(
                            enabled = settings.quietHoursEnabled,
                            startMinutes = if (target) minutes else settings.quietStartMinutes,
                            endMinutes = if (target) settings.quietEndMinutes else minutes
                        )
                        editingStart = null
                    }
                ) {
                    Text(text = stringResource(R.string.common_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingStart = null }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            }
        )
        }
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    note: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

internal fun formatTime(minutes: Int): String {
    val hour = (minutes / 60).coerceIn(0, 23)
    val minute = (minutes % 60).coerceIn(0, 59)
    return "%02d:%02d".format(hour, minute)
}
