package com.campussync.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.campussync.app.data.local.AppSettingsStore
import com.campussync.app.data.model.FontSize
import com.campussync.app.data.model.LocalSettings
import com.campussync.app.data.model.ThemeMode
import com.campussync.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Lives for the whole activity: the theme and text size are applied before any
 * screen composes. It also pulls the owner's Firestore privacy mirror once at
 * start-up, so typing and Ghost Mode defaults follow the account.
 */
@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val store: AppSettingsStore,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val settings: StateFlow<LocalSettings> = store.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = store.cached
    )

    init {
        viewModelScope.launch {
            runCatching { settingsRepository.getPreferences() }
                .getOrNull()
                ?.let { preferences ->
                    store.applyRemotePrivacy(
                        showTyping = preferences.showTyping,
                        ghostDefault = preferences.ghostDefault
                    )
                }
        }
    }

    fun setTheme(theme: ThemeMode) {
        viewModelScope.launch { store.setTheme(theme) }
    }

    fun setFontSize(size: FontSize) {
        viewModelScope.launch { store.setFontSize(size) }
    }
}
