package com.campussync.app.core.ui.components

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import com.campussync.app.core.util.JPEG_PREFIX
import com.campussync.app.core.util.PhotoSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PhotoPicker(
    label: String,
    size: PhotoSize,
    onSelected: (String) -> Unit,
    enabled: Boolean = true,
    onPreparingChange: (Boolean) -> Unit = {}
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            onPreparingChange(true)
            error = false
            try {
                onSelected(withContext(Dispatchers.IO) { preparePhoto(resolver, uri, size) })
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = true
            } finally {
                busy = false
                onPreparingChange(false)
            }
        }
    }
    OutlinedButton(enabled = enabled && !busy, onClick = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }) { Text(if (busy) "Preparing photo…" else label) }
    if (error) Text("Couldn't read this photo. Try another image.")
}

private fun preparePhoto(resolver: ContentResolver, uri: Uri, size: PhotoSize): String {
    var bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        val factor = minOf(1.0, size.dimension.toDouble() / maxOf(info.size.width, info.size.height))
        decoder.setTargetSize((info.size.width * factor).toInt().coerceAtLeast(1),
            (info.size.height * factor).toInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    try {
        while (true) {
            val output = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
            if (output.size() <= size.bytes) {
                return JPEG_PREFIX + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            }
            val smaller = Bitmap.createScaledBitmap(bitmap, (bitmap.width / 2).coerceAtLeast(1),
                (bitmap.height / 2).coerceAtLeast(1), true)
            check(smaller !== bitmap)
            bitmap.recycle()
            bitmap = smaller
        }
    } finally { bitmap.recycle() }
}
