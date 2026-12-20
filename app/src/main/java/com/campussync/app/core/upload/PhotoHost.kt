package com.campussync.app.core.upload

import com.campussync.app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Uploads a compressed campus photo to Cloudinary with an unsigned upload
 * preset and returns its https link.
 *
 * The app stores the link in Firestore instead of the image bytes. The cloud
 * name and preset come from the git-ignored local.properties file. When they are
 * missing or the upload fails, callers keep the inline JPEG so photo
 * attachments still work offline and without an account.
 *
 * Only the two fields Cloudinary allows for unsigned uploads are sent:
 * `upload_preset` and `file`. Folder, allowed formats, and transformations are
 * set on the preset in the Cloudinary console, never in the app. No API secret
 * or upload library is used.
 */
object PhotoHost {
    private val cloudName: String get() = BuildConfig.CLOUDINARY_CLOUD_NAME.trim()
    private val uploadPreset: String get() = BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim()

    /** True when both Cloudinary values are present and have a safe shape. */
    val isConfigured: Boolean
        get() = cloudName.matches(NAME_PATTERN) && uploadPreset.matches(NAME_PATTERN)

    /**
     * Uploads one JPEG and returns its public https link, or null when the host
     * is not configured, the request fails, or the link cannot be stored in
     * Firestore (more than 500 characters).
     */
    suspend fun uploadJpeg(jpeg: ByteArray): String? {
        if (!isConfigured || jpeg.isEmpty()) return null

        return withContext(Dispatchers.IO) {
            try {
                upload(jpeg)
            } catch (error: Exception) {
                null
            }
        }
    }

    private fun upload(jpeg: ByteArray): String? {
        val boundary = "----CampusSync${UUID.randomUUID()}"
        val connection = (
            URL("https://api.cloudinary.com/v1_1/$cloudName/image/upload")
                .openConnection() as HttpURLConnection
            ).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val prefix = buildString {
                append("--$boundary\r\n")
                append("Content-Disposition: form-data; name=\"upload_preset\"\r\n\r\n")
                append(uploadPreset)
                append("\r\n")
                append("--$boundary\r\n")
                append("Content-Disposition: form-data; name=\"file\"; filename=\"campus.jpg\"\r\n")
                append("Content-Type: image/jpeg\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val suffix = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

            connection.setFixedLengthStreamingMode(prefix.size + jpeg.size + suffix.size)
            connection.outputStream.use { output ->
                output.write(prefix)
                output.write(jpeg)
                output.write(suffix)
            }

            if (connection.responseCode !in 200..299) return null

            val body = connection.inputStream.use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            val url = JSONObject(body).optString("secure_url")

            return url.takeIf {
                it.length in MIN_URL_LENGTH..MAX_URL_LENGTH &&
                    it.startsWith("https://") &&
                    it.none { character -> character.isWhitespace() }
            }
        } finally {
            connection.disconnect()
        }
    }

    private const val MAX_URL_LENGTH = 500
    private const val MIN_URL_LENGTH = 9
    private val NAME_PATTERN = Regex("[A-Za-z0-9_-]{1,80}")
}
