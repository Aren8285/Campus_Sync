package com.campussync.app

import android.content.Intent
import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.campussync.app.core.sharing.*
import com.campussync.app.data.model.Message
import com.campussync.app.data.model.Post
import com.campussync.app.feature.feed.PostCard
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SharingUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun heartOpensPeopleAndDoubleTapOnlyAddsALike() {
        var likes = 0; var people = 0; var opens = 0
        val post = mutableStateOf(Post(id = "post", text = "Campus update", likedBy = listOf("student")))
        compose.setContent {
            MaterialTheme {
                PostCard(
                    post.value, "me", onOpen = { opens++ }, onAuthorClick = {},
                    onLike = { likes++; post.value = post.value.copy(likedBy = post.value.likedBy + "me") },
                    onShowLikes = { people++ }, onComment = {}, onShare = {}, onDelete = {}, onBlock = {}, onReport = {}
                )
            }
        }
        compose.onNodeWithContentDescription("View likes").performClick()
        compose.runOnIdle { assertEquals(1, people); assertEquals(0, likes) }
        compose.onNodeWithText("1 like").assertDoesNotExist()
        compose.onNodeWithTag("post-content-post").performTouchInput { doubleClick() }
        compose.runOnIdle { assertEquals(1, likes); assertEquals(1, people); assertEquals(0, opens) }
        compose.onNodeWithTag("post-content-post").performTouchInput { doubleClick() }
        compose.runOnIdle { assertEquals(1, likes); assertEquals(0, opens) }
    }

    @Test fun aSharedChatCardOpensTheOriginalItem() {
        val shared = SharedContent.from(Post(id = "original", authorName = "Student", text = "Campus update"))
        var opened: ShareReference? = null
        compose.setContent {
            MaterialTheme {
                SharedMessageCard(Message(text = shared.messageText), shared.reference, onOpen = { opened = it })
            }
        }
        compose.onNodeWithText("Open post").performClick()
        compose.runOnIdle { assertEquals(shared.reference, opened) }
    }

    @Test fun externalPhotoSharingExportsReadableFilesAndKeepsBase64OutOfTheCaption() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output); bitmap.recycle()
        val image = "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        val content = SharedContent.from(Post(id = "photo", imageUrls = listOf(image, image)))
        val intent = ExternalShare.prepare(context, content)
        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
        assertEquals("image/jpeg", intent.type)
        assertEquals(2, intent.clipData?.itemCount)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertFalse(intent.getStringExtra(Intent.EXTRA_TEXT)!!.contains("base64"))
        for (i in 0..1) {
            val uri = intent.clipData!!.getItemAt(i).uri
            assertEquals("content", uri.scheme)
            context.contentResolver.openInputStream(uri)!!.use { assertTrue(it.readBytes().isNotEmpty()) }
        }
        val textOnly = ExternalShare.prepare(context, content, withPhotos = false)
        assertEquals("text/plain", textOnly.type)
        assertNull(textOnly.clipData)
    }

    @Test fun installedAppCanReceiveBothShareLinkKinds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        SharedKind.entries.forEach { kind ->
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ShareReference(kind, "item").link))
                .setPackage(context.packageName)
            val activity = intent.resolveActivity(context.packageManager)
            assertNotNull(activity)
            assertEquals("com.campussync.app.MainActivity", activity!!.className)
        }
    }
}
