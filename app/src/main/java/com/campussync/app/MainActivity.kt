package com.campussync.app

import com.campussync.app.core.sharing.ShareReference
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campussync.app.core.navigation.CampusSyncApp
import com.campussync.app.core.ui.theme.CampusSyncTheme
import com.campussync.app.data.model.ThemeMode
import com.campussync.app.feature.settings.AppearanceViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var pendingShare by mutableStateOf<ShareReference?>(null)
    private var pendingChatId by mutableStateOf<String?>(null)
    private var pendingEventId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShare = ShareReference.parse(if (savedInstanceState != null) savedInstanceState.getString("pendingShare") else intent?.dataString)
        pendingChatId = intent?.getStringExtra(EXTRA_CHAT_ID)
        pendingEventId = intent?.getStringExtra(EXTRA_EVENT_ID)

        setContent {
            val appearance: AppearanceViewModel = hiltViewModel()
            val settings by appearance.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.theme) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            val density = LocalDensity.current

            // Font size is a scale over the system density, so the rest of the
            // layout keeps its dp sizes and only text grows or shrinks.
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = density.density,
                    fontScale = density.fontScale * settings.fontSize.scale
                )
            ) {
                CampusSyncTheme(darkTheme = darkTheme) {
                    NotificationPermissionEffect()
                    CampusSyncApp(
                        initialSharedItem = pendingShare,
                        onInitialSharedItemHandled = { pendingShare = null; intent?.data = null },
                        initialChatId = pendingChatId,
                        onInitialChatHandled = { pendingChatId = null },
                        initialEventId = pendingEventId,
                        onInitialEventHandled = { pendingEventId = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingShare = ShareReference.parse(intent.dataString)
        pendingChatId = intent.getStringExtra(EXTRA_CHAT_ID)
        pendingEventId = intent.getStringExtra(EXTRA_EVENT_ID)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingShare", pendingShare?.link)
        super.onSaveInstanceState(outState)
    }

    companion object {
        const val EXTRA_CHAT_ID = "com.campussync.app.extra.CHAT_ID"
        const val EXTRA_EVENT_ID = "com.campussync.app.extra.EVENT_ID"
    }
}

@Composable
private fun NotificationPermissionEffect() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
