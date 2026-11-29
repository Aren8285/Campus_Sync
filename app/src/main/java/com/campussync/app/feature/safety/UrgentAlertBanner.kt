package com.campussync.app.feature.safety

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.data.model.CampusAlert
import com.campussync.app.domain.repository.CampusAlertRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class UrgentAlertViewModel @Inject constructor(
    private val campusAlertRepository: CampusAlertRepository
) : ViewModel() {

    private val _alert = MutableStateFlow<CampusAlert?>(null)
    val alert: StateFlow<CampusAlert?> = _alert.asStateFlow()

    init {
        viewModelScope.launch {
            _alert.value = try {
                campusAlertRepository.getUrgent()
                    .firstOrNull { alert -> !alert.isExpired() }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Home's banner for the newest unexpired urgent campus alert. It stays dismissed
 * for the rest of the app session.
 */
@Composable
fun UrgentCampusAlertBanner(
    onOpenSafety: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: UrgentAlertViewModel = hiltViewModel()
) {
    val alert by viewModel.alert.collectAsStateWithLifecycle()
    var dismissed by rememberSaveable { mutableStateOf(false) }

    val current = alert ?: return
    if (dismissed) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onOpenSafety),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "URGENT: ${current.title}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = current.body,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2
                )
            }

            IconButton(onClick = { dismissed = true }) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss alert"
                )
            }
        }
    }
}
