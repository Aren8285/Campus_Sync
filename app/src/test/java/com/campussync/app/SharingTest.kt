package com.campussync.app

import com.campussync.app.core.sharing.ShareReference
import com.campussync.app.core.sharing.SharedContent
import com.campussync.app.core.sharing.SharedKind
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.Post
import org.junit.Assert.*
import org.junit.Test

class SharingTest {
    @Test fun postAndEventLinksRoundTrip() {
        SharedKind.entries.forEach { kind ->
            val reference = ShareReference(kind, "safe_ID-123")
            assertEquals(reference, ShareReference.parse(reference.link))
        }
    }

    @Test fun untrustedLinksCannotInjectRoutesOrQueryParameters() {
        listOf(null, "", "https://post/id", "campussync://unknown/id", "campussync://post/../event/id",
            "campussync://post/id?redirect=event", "campussync://event/id#other", "campussync://post/a%2Fb",
            "campussync://post/", "campussync://post/" + "a".repeat(129), "campussync://user@post/id")
            .forEach { assertNull(it, ShareReference.parse(it)) }
    }

    @Test fun imageOnlyPostsStillShareMeaningfulContentWithoutEncodedPhotoText() {
        val image = "data:image/jpeg;base64,AA=="
        val shared = SharedContent.from(Post(id = "photo", authorName = "Student", imageUrls = listOf(image)))
        assertTrue(shared.messageText.contains("Photo post"))
        assertFalse(shared.messageText.contains(image))
        assertEquals(listOf(image), shared.imageUrls)
        assertEquals(shared.reference, ShareReference.fromMessage(shared.messageText))
    }

    @Test fun longCaptionsFitExistingChatLimitsAndKeepTheOriginalLink() {
        val shared = SharedContent.from(Post(id = "a".repeat(128), authorName = "n".repeat(500), text = "x".repeat(10000)))
        assertTrue(shared.messageText.length <= 2000)
        assertTrue(shared.messageText.endsWith(shared.reference.link))
    }

    @Test fun eventSharingIncludesUsefulDetailsAndTheOriginalEvent() {
        val shared = SharedContent.from(CampusEvent(id = "event", title = "Campus Fest", venue = "Main hall", hostName = "Student Council", description = "Join us"))
        assertEquals(SharedKind.Event, shared.reference.kind)
        assertTrue(shared.messageText.contains("Campus Fest"))
        assertTrue(shared.messageText.contains("Main hall"))
        assertEquals(shared.reference, ShareReference.fromMessage(shared.messageText))
    }
}
