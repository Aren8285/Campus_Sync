package com.campussync.app.core.sharing

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import com.campussync.app.core.util.JPEG_PREFIX
import com.campussync.app.core.util.PhotoSize
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Exports actual photos with scoped URI grants; encoded image data never enters shared text. */
object ExternalShare {
    suspend fun prepare(context: Context, content: SharedContent, withPhotos: Boolean = true): Intent = withContext(Dispatchers.IO) {
        val uris = if (withPhotos) content.imageUrls.take(4).map { image ->
            coroutineContext.ensureActive()
            val bytes = if (PhotoSize.Message.accepts(image)) {
                Base64.decode(image.removePrefix(JPEG_PREFIX), Base64.DEFAULT)
            } else download(image)
            val directory = File(context.cacheDir, "shares").apply { mkdirs() }
            // Keep files long enough for the receiving app; clean only our old share files.
            directory.listFiles()?.filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 86_400_000 }
                ?.forEach { it.delete() }
            val file = File(directory, "${UUID.randomUUID()}.jpg")
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            check(options.outWidth > 0 && options.outHeight > 0) { "This photo could not be read." }
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1600) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
            try { file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) } }
            finally { bitmap.recycle() }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else emptyList()
        intent(content, uris)
    }

    internal fun intent(content: SharedContent, uris: List<Uri>): Intent = Intent(
        if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND
    ).apply {
        type = if (uris.isEmpty()) "text/plain" else "image/jpeg"
        putExtra(Intent.EXTRA_TITLE, content.title)
        putExtra(Intent.EXTRA_SUBJECT, content.title)
        putExtra(Intent.EXTRA_TEXT, content.messageText)
        if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.single())
        if (uris.size > 1) putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        if (uris.isNotEmpty()) {
            clipData = ClipData("Shared photos", arrayOf("image/jpeg"), ClipData.Item(uris.first())).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun download(value: String): ByteArray {
        var url = URL(value)
        repeat(6) {
            require(url.protocol == "https" && url.userInfo == null) { "Use an HTTPS photo link." }
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000; readTimeout = 8_000; instanceFollowRedirects = false
            }
            try {
                if (connection.responseCode in 300..399) {
                    url = URL(url, checkNotNull(connection.getHeaderField("Location")))
                } else {
                    check(connection.responseCode in 200..299) { "Couldn't download a photo." }
                    check(connection.contentLengthLong <= 8 * 1024 * 1024) { "This photo is too large to share." }
                    return connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            check(output.size() + count <= 8 * 1024 * 1024) { "This photo is too large to share." }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                }
            } finally { connection.disconnect() }
        }
        error("This photo link redirects too many times.")
    }
}
