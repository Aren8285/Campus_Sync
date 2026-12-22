package com.campussync.app.core.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.campussync.app.core.util.JPEG_PREFIX
import com.campussync.app.core.util.PhotoSize

@Stable
class ImagePreparationState {
    private val preparing = mutableStateMapOf<String, Boolean>()
    val isPreparing: Boolean get() = preparing.isNotEmpty()
    internal fun set(key: String, busy: Boolean) {
        if (busy) preparing[key] = true else preparing.remove(key)
    }
}

@Composable
fun rememberImagePreparation(): ImagePreparationState = remember { ImagePreparationState() }

/** Keeps encoded image data out of editable text and blocks submission during preparation. */
@Composable
fun ImageAttachmentField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: PhotoSize = PhotoSize.Message,
    preparationState: ImagePreparationState = rememberImagePreparation(),
    allowCrop: Boolean = false
) {
    val key = remember { java.util.UUID.randomUUID().toString() }
    var preparing by remember { mutableStateOf(false) }
    var showLink by remember { mutableStateOf(false) }
    DisposableEffect(preparationState, key) {
        onDispose { preparationState.set(key, false) }
    }
    Column(
        modifier = modifier.animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        if (value.isNotBlank()) {
            RemoteImage(
                value, label, Modifier.fillMaxWidth(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                naturalFrame = true
            )
        }
        if (preparing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PhotoPicker(
                label = if (value.isBlank()) "Choose photo" else "Replace photo",
                size = size,
                allowCrop = allowCrop,
                onSelected = onValueChange,
                enabled = enabled,
                onPreparingChange = {
                    preparing = it
                    preparationState.set(key, it)
                }
            )
            if (value.isNotBlank()) {
                TextButton(enabled = enabled && !preparing, onClick = { onValueChange("") }) {
                    Text("Remove")
                }
            }
        }
        if (!value.startsWith(JPEG_PREFIX)) {
            TextButton(enabled = enabled && !preparing, onClick = { showLink = !showLink }) {
                Text(if (showLink) "Hide image link" else "Use an image link")
            }
            if (showLink) OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled && !preparing,
                label = { Text("HTTPS image link") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
