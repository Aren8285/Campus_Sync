package com.campussync.app.feature.safety

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.campussync.app.data.model.SosAlert

/**
 * The warning that must stay visible wherever Campus SOS is offered: these alerts
 * reach college security staff inside the app, not the emergency services.
 */
@Composable
fun SafetyDisclaimer(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Campus SOS alerts college security. It does not replace calling " +
                    "emergency services. If you are in danger, call 112.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Security staff see alerts while the app is open. There is no " +
                    "background push without a server.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Opens the dialer with the number pre-filled. No call permission is needed. */
fun dialNumber(context: Context, number: String) {
    val cleaned = number.filter { it.isDigit() || it == '+' }
    if (cleaned.isEmpty()) return

    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned")))
    } catch (_: ActivityNotFoundException) {
        // No dialer on the device: the number stays visible on screen.
    }
}

/** Opens a geo: intent for the alert's coordinates. */
fun openAlertInMaps(context: Context, alert: SosAlert) {
    val latitude = alert.latitude ?: return
    val longitude = alert.longitude ?: return

    try {
        context.startActivity(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude")
            )
        )
    } catch (_: ActivityNotFoundException) {
        // No map app installed; the coordinates remain on screen.
    }
}
