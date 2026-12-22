package com.campussync.app.core.ui.components

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import com.campussync.app.core.upload.PhotoHost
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
    onPreparingChange: (Boolean) -> Unit = {},
    allowCrop: Boolean = false
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val hostingEnabled = PhotoHost.isConfigured
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var uploadFallback by remember { mutableStateOf(false) }
    var cropPhoto by remember { mutableStateOf<Bitmap?>(null) }

    suspend fun selectPhoto(jpeg: ByteArray) {
        val hostedUrl = if (hostingEnabled) PhotoHost.uploadJpeg(jpeg) else null
        uploadFallback = hostingEnabled && hostedUrl == null
        onSelected(hostedUrl ?: (JPEG_PREFIX + Base64.encodeToString(jpeg, Base64.NO_WRAP)))
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            onPreparingChange(true)
            error = false
            uploadFallback = false
            try {
                if (allowCrop) {
                    cropPhoto = withContext(Dispatchers.IO) { decodePhoto(resolver, uri, 2048) }
                } else {
                    val jpeg = withContext(Dispatchers.IO) {
                        encodeJpeg(decodePhoto(resolver, uri, size.dimension), size)
                    }
                    selectPhoto(jpeg)
                }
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
    }) {
        Text(
            text = when {
                !busy -> label
                hostingEnabled -> "Uploading photo…"
                else -> "Preparing photo…"
            }
        )
    }
    if (error) Text("Couldn't read this photo. Try another image.")
    if (uploadFallback) {
        Text("Couldn't reach the photo host. This photo is saved inside the app instead.")
    }
    cropPhoto?.let { source ->
        PhotoCropDialog(
            source = source,
            busy = busy,
            onDismiss = { cropPhoto = null },
            onCrop = { frame ->
                scope.launch {
                    busy = true
                    onPreparingChange(true)
                    try {
                        val jpeg = withContext(Dispatchers.Default) {
                            val left = (frame.left * source.width).toInt().coerceIn(0, source.width - 1)
                            val top = (frame.top * source.height).toInt().coerceIn(0, source.height - 1)
                            val right = (frame.right * source.width).toInt().coerceIn(left + 1, source.width)
                            val bottom = (frame.bottom * source.height).toInt().coerceIn(top + 1, source.height)
                            val cropped = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
                            val factor = minOf(1.0, size.dimension.toDouble() / maxOf(cropped.width, cropped.height))
                            val output = Bitmap.createScaledBitmap(cropped,
                                (cropped.width * factor).toInt().coerceAtLeast(1),
                                (cropped.height * factor).toInt().coerceAtLeast(1), true)
                            if (output !== cropped && cropped !== source) cropped.recycle()
                            encodeJpeg(if (output === source) checkNotNull(source.copy(Bitmap.Config.ARGB_8888, false)) else output, size)
                        }
                        selectPhoto(jpeg)
                        cropPhoto = null
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        cropPhoto = null
                        error = true
                    } finally {
                        busy = false
                        onPreparingChange(false)
                    }
                }
            }
        )
    }
}

private fun decodePhoto(resolver: ContentResolver, uri: Uri, dimension: Int): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        val factor = minOf(1.0, dimension.toDouble() / maxOf(info.size.width, info.size.height))
        decoder.setTargetSize((info.size.width * factor).toInt().coerceAtLeast(1),
            (info.size.height * factor).toInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }

private fun encodeJpeg(input: Bitmap, size: PhotoSize): ByteArray {
    var bitmap = input
    try {
        while (true) {
            val output = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
            if (output.size() <= size.bytes) {
                return output.toByteArray()
            }
            val smaller = Bitmap.createScaledBitmap(bitmap, (bitmap.width / 2).coerceAtLeast(1),
                (bitmap.height / 2).coerceAtLeast(1), true)
            check(smaller !== bitmap)
            bitmap.recycle()
            bitmap = smaller
        }
    } finally { bitmap.recycle() }
}
