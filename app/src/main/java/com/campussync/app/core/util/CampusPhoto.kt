package com.campussync.app.core.util

// Bounds include the data URI prefix and base64 expansion. Mirror these limits in firestore.rules.
const val JPEG_PREFIX = "data:image/jpeg;base64,"

/** Shared client limit; four encoded photos still fit a Firestore document. */
fun isCampusImage(value: String, size: PhotoSize = PhotoSize.Message): Boolean =
    (value.length <= 500 && value.startsWith("https://") &&
        value.length > 8 && value.none { it.isWhitespace() }) || size.accepts(value)

enum class PhotoSize(val dimension: Int, val bytes: Int) {
    Avatar(256, 24_000), Message(1024, 144_000);

    val maxLength: Int get() = JPEG_PREFIX.length + 4 * ((bytes + 2) / 3)
    fun accepts(value: String) = value.startsWith(JPEG_PREFIX) &&
        value.length > JPEG_PREFIX.length && value.length <= maxLength &&
        value.substring(JPEG_PREFIX.length).matches(Regex("[A-Za-z0-9+/]+={0,2}"))
}
