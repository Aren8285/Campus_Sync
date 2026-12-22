package com.campussync.app.core.sharing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campussync.app.core.ui.components.RemoteImage
import com.campussync.app.data.model.Message

@Composable
internal fun SharedMessageCard(message: Message, reference: ShareReference, onOpen: (ShareReference) -> Unit) {
    val lines = message.text.trim().lines().dropLast(1)
    val preview = (if (lines.firstOrNull() == "Campus Sync ${reference.kind.label.lowercase()}") lines.drop(1) else lines)
        .joinToString("\n").trim()
    Column(
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Open shared ${reference.kind.label.lowercase()}") { onOpen(reference) },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("${reference.kind.label} · Campus Sync", style = MaterialTheme.typography.labelLarge)
        if (message.imageUrl.isNotBlank()) RemoteImage(
            message.imageUrl, "Shared ${reference.kind.label.lowercase()} photo",
            modifier = Modifier.fillMaxWidth().height(150.dp), maxDimension = 720
        )
        if (preview.isNotBlank()) Text(preview, maxLines = 5, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text("Open ${reference.kind.label.lowercase()}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}
