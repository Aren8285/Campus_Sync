package com.campussync.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.feature.profile.ProfileViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.campussync.app.R
import com.campussync.app.core.ui.components.ScreenHeader

/** The settings hub: a plain list, with each section on its own screen. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenData: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDashboard: () -> Unit,
    modifier: Modifier = Modifier,
    profileViewModel: ProfileViewModel = hiltViewModel()
) {
    val profile by profileViewModel.uiState.collectAsStateWithLifecycle()
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            if ((profile as? UiState.Success)?.data?.role == "admin") {
                SettingsRow("Admin dashboard", "Campus analytics and management", onOpenDashboard)
                SettingsDivider()
            }
            SettingsRow(
                title = stringResource(R.string.settings_account),
                subtitle = stringResource(R.string.settings_account_summary),
                onClick = onOpenAccount
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_privacy),
                subtitle = stringResource(R.string.settings_privacy_summary),
                onClick = onOpenPrivacy
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_notifications),
                subtitle = stringResource(R.string.settings_notifications_summary),
                onClick = onOpenNotifications
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_appearance),
                subtitle = stringResource(R.string.settings_appearance_summary),
                onClick = onOpenAppearance
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_blocked),
                subtitle = stringResource(R.string.settings_blocked_summary),
                onClick = onOpenBlocked
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_saved),
                subtitle = stringResource(R.string.settings_saved_summary),
                onClick = onOpenSaved
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_data),
                subtitle = stringResource(R.string.settings_data_summary),
                onClick = onOpenData
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_language),
                subtitle = stringResource(R.string.settings_language_summary),
                onClick = onOpenLanguage
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_help),
                subtitle = stringResource(R.string.settings_help_summary),
                onClick = onOpenHelp
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.settings_about),
                subtitle = stringResource(R.string.settings_about_summary),
                onClick = onOpenAbout
            )
        }
    }
}

@Composable
internal fun SettingsRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}
