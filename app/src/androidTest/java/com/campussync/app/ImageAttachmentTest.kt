package com.campussync.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.campussync.app.core.ui.components.ImageAttachmentField
import com.campussync.app.core.util.JPEG_PREFIX
import org.junit.Assert.assertEquals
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
}
