package com.campussync.app

import com.campussync.app.core.util.JPEG_PREFIX
import com.campussync.app.core.util.PhotoSize
import com.campussync.app.core.util.isCampusImage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusPhotoTest {
    @Test
    fun acceptsExistingHttpsImagesAndRejectsOtherSchemes() {
        assertTrue(isCampusImage("https://example.com/photo.jpg"))
        listOf("https://", "http://example.com/photo.jpg", "file:///photo.jpg", "content://photo", "https://bad link")
            .forEach { assertFalse(it, isCampusImage(it)) }
        assertFalse(isCampusImage("https://example.com/" + "a".repeat(500)))
    }

    @Test
    fun enforcesTheEncodedSizeAtTheBoundary() {
        val maxMessagePayload = "A".repeat(4 * ((PhotoSize.Message.bytes + 2) / 3))
        assertTrue(isCampusImage(JPEG_PREFIX + maxMessagePayload))
        assertFalse(isCampusImage(JPEG_PREFIX + maxMessagePayload + "AAAA"))
        assertFalse(isCampusImage(JPEG_PREFIX + maxMessagePayload, PhotoSize.Avatar))
        assertTrue(isCampusImage(JPEG_PREFIX + "A".repeat(32000), PhotoSize.Avatar))
    }

    @Test
    fun rejectsEmptyOrMalformedEncodedData() {
        listOf(JPEG_PREFIX, JPEG_PREFIX + "???", JPEG_PREFIX + "A A", JPEG_PREFIX + "AA===", "data:image/png;base64,AA==")
            .forEach { assertFalse(it, isCampusImage(it)) }
        assertTrue(isCampusImage(JPEG_PREFIX + "AA=="))
    }

    @Test
    fun fourAttachmentsLeaveRoomForListingMetadata() {
        assertTrue(4 * PhotoSize.Message.maxLength + 20_000 < 1_048_576)
    }
}
