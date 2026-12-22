package com.campussync.app

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.campussync.app.core.ui.components.ImageAttachmentField
import com.campussync.app.core.ui.components.PhotoCropDialog
import com.campussync.app.core.util.JPEG_PREFIX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ImageAttachmentTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun selectedPhotoCanBeRemovedWithoutExposingEncodedData() {
        val value = mutableStateOf(JPEG_PREFIX + "AA==")
        compose.setContent {
            MaterialTheme {
                ImageAttachmentField(value.value, { value.value = it }, "Listing photo")
            }
        }
        compose.onNodeWithText("Replace photo").assertIsDisplayed()
        compose.onNodeWithText(JPEG_PREFIX + "AA==").assertDoesNotExist()
        compose.onNodeWithText("HTTPS image link").assertDoesNotExist()
        compose.onNodeWithText("Remove").performClick()
        compose.onNodeWithText("Choose photo").assertIsDisplayed()
        compose.runOnIdle { assertEquals("", value.value) }
    }

    @Test
    fun optionalImageLinkRemainsEditable() {
        val value = mutableStateOf("")
        compose.setContent {
            MaterialTheme {
                ImageAttachmentField(value.value, { value.value = it }, "Photo")
            }
        }
        compose.onNodeWithText("Use an image link").performClick()
        compose.onNodeWithText("HTTPS image link").performTextInput("image-link-draft")
        compose.runOnIdle { assertEquals("image-link-draft", value.value) }
    }

    @Test
    fun savingDisablesPhotoChanges() {
        compose.setContent {
            MaterialTheme {
                ImageAttachmentField(JPEG_PREFIX + "AA==", {}, "Photo", enabled = false)
            }
        }
        compose.onNodeWithText("Replace photo").assertIsNotEnabled()
        compose.onNodeWithText("Remove").assertIsNotEnabled()
    }

    @Test
    fun draggingACornerPassesAFreeformCropToThePhotoPicker() {
        val source = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        var frame: Rect? = null
        compose.setContent {
            MaterialTheme {
                PhotoCropDialog(source, busy = false, onDismiss = {}, onCrop = { frame = it })
            }
        }
        compose.onNodeWithContentDescription("Crop preview").performTouchInput {
            swipe(
                start = Offset(right - 4f, bottom - 4f),
                end = Offset(width * 0.65f, height * 0.75f)
            )
        }
        compose.onNodeWithText("Use photo").performClick()
        compose.runOnIdle {
            val result = checkNotNull(frame)
            assertTrue(result.right < 0.9f)
            assertTrue(result.bottom < 0.95f)
            assertEquals(0f, result.left, 0.01f)
        }
    }
}
