package com.campussync.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campussync.app.R
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.data.model.FontSize
import com.campussync.app.data.model.ThemeMode

@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AppearanceViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_appearance), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_appearance_theme),
                style = MaterialTheme.typography.titleSmall
            )

            RadioChoice(
                label = stringResource(R.string.settings_theme_system),
                selected = settings.theme == ThemeMode.System,
                onSelect = { viewModel.setTheme(ThemeMode.System) }
            )
            RadioChoice(
                label = stringResource(R.string.settings_theme_light),
                selected = settings.theme == ThemeMode.Light,
                onSelect = { viewModel.setTheme(ThemeMode.Light) }
            )
            RadioChoice(
                label = stringResource(R.string.settings_theme_dark),
                selected = settings.theme == ThemeMode.Dark,
                onSelect = { viewModel.setTheme(ThemeMode.Dark) }
            )

            SettingsDivider()

            Text(
                text = stringResource(R.string.settings_appearance_font),
                style = MaterialTheme.typography.titleSmall
            )

            RadioChoice(
                label = stringResource(R.string.settings_font_small),
                selected = settings.fontSize == FontSize.Small,
                onSelect = { viewModel.setFontSize(FontSize.Small) }
            )
            RadioChoice(
                label = stringResource(R.string.settings_font_default),
                selected = settings.fontSize == FontSize.Default,
                onSelect = { viewModel.setFontSize(FontSize.Default) }
            )
            RadioChoice(
                label = stringResource(R.string.settings_font_large),
                selected = settings.fontSize == FontSize.Large,
                onSelect = { viewModel.setFontSize(FontSize.Large) }
            )

            Text(
                text = stringResource(R.string.settings_appearance_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RadioChoice(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
