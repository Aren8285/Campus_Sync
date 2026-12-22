package com.campussync.app.core.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

private val fullPhoto = Rect(0f, 0f, 1f, 1f)

@Composable
internal fun PhotoCropDialog(source: Bitmap, busy: Boolean, onDismiss: () -> Unit, onCrop: (Rect) -> Unit) {
    var frame by remember(source) { mutableStateOf(fullPhoto) }
    val preview = remember(source) { source.asImageBitmap() }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Crop photo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Drag a corner to crop, or drag inside the frame to move it.")
                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val ratio = source.width.toFloat() / source.height
                    val width = minOf(maxWidth, 350.dp * ratio)
                    Box(Modifier.width(width).height(width / ratio)) {
                        Image(preview, contentDescription = "Crop preview", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                        Canvas(Modifier.fillMaxSize().pointerInput(busy) {
                            if (busy) return@pointerInput
                            var cornerX = 0
                            var cornerY = 0
                            var moving = false
                            detectDragGestures(
                                onDragStart = { point ->
                                    val x = point.x / size.width
                                    val y = point.y / size.height
                                    val reach = 32.dp.toPx()
                                    cornerX = when {
                                        kotlin.math.abs(x - frame.left) * size.width <= reach -> -1
                                        kotlin.math.abs(x - frame.right) * size.width <= reach -> 1
                                        else -> 0
                                    }
                                    cornerY = when {
                                        kotlin.math.abs(y - frame.top) * size.height <= reach -> -1
                                        kotlin.math.abs(y - frame.bottom) * size.height <= reach -> 1
                                        else -> 0
                                    }
                                    moving = (cornerX == 0 || cornerY == 0) && frame.contains(Offset(x, y))
                                }
                            ) { change, drag ->
                                val dx = drag.x / size.width
                                val dy = drag.y / size.height
                                if (moving) {
                                    val shift = Offset(dx.coerceIn(-frame.left, 1f - frame.right), dy.coerceIn(-frame.top, 1f - frame.bottom))
                                    frame = frame.translate(shift)
                                } else if (cornerX != 0 && cornerY != 0) {
                                    frame = Rect(
                                        if (cornerX < 0) (frame.left + dx).coerceIn(0f, (frame.right - 0.12f).coerceAtLeast(0f)) else frame.left,
                                        if (cornerY < 0) (frame.top + dy).coerceIn(0f, (frame.bottom - 0.12f).coerceAtLeast(0f)) else frame.top,
                                        if (cornerX > 0) (frame.right + dx).coerceIn((frame.left + 0.12f).coerceAtMost(1f), 1f) else frame.right,
                                        if (cornerY > 0) (frame.bottom + dy).coerceIn((frame.top + 0.12f).coerceAtMost(1f), 1f) else frame.bottom
                                    )
                                }
                                change.consume()
                            }
                        }) {
                            val left = frame.left * size.width
                            val right = frame.right * size.width
                            val top = frame.top * size.height
                            val bottom = frame.bottom * size.height
                            val shade = Color.Black.copy(alpha = 0.55f)
                            drawRect(shade, size = Size(size.width, top))
                            drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
                            drawRect(shade, Offset(0f, top), Size(left, bottom - top))
                            drawRect(shade, Offset(right, top), Size(size.width - right, bottom - top))
                            drawRect(Color.White, Offset(left, top), Size(right - left, bottom - top), style = Stroke(2.dp.toPx()))
                            listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom)).forEach {
                                drawCircle(Color.White, radius = 4.dp.toPx(), center = it)
                            }
                        }
                    }
                }
                TextButton(enabled = !busy, onClick = { frame = fullPhoto }) { Text("Reset crop") }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = { onCrop(frame) }) { Text(if (busy) "Preparing…" else "Use photo") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } }
    )
}
