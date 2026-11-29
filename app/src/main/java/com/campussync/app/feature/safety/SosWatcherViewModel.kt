package com.campussync.app.feature.safety

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.campussync.app.data.model.SosAlert
import com.campussync.app.data.model.SosStatus
import com.campussync.app.domain.repository.SosRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Shell-level listener for security and admins.
 *
 * It exists only while the app shell is alive, so SOS alerts are noticed while the
 * app is open. A student who is not security or an admin is not allowed to read
 * alerts, so the repository emits nothing for them.
 */
@HiltViewModel
class SosWatcherViewModel @Inject constructor(
    sosRepository: SosRepository
) : ViewModel() {

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    private val _newAlert = MutableSharedFlow<SosAlert>(extraBufferCapacity = 1)
    val newAlert: SharedFlow<SosAlert> = _newAlert.asSharedFlow()

    private var seenActiveIds: Set<String> = emptySet()
    private var primed = false

    init {
        viewModelScope.launch {
            sosRepository.observeOpenAlerts()
                .catch { _activeCount.value = 0 }
                .collect { alerts ->
                    val active = alerts.filter { it.status == SosStatus.Active }
                    _activeCount.value = active.size

                    val ids = active.map { it.id }.toSet()
                    if (primed) {
                        active
                            .filter { it.id !in seenActiveIds }
                            .forEach { alert -> _newAlert.tryEmit(alert) }
                    }
                    seenActiveIds = ids
                    primed = true
                }
        }
    }
}
