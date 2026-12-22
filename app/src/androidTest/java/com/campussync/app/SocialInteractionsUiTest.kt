package com.campussync.app

import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.campussync.app.core.sharing.ShareRecipient
import com.campussync.app.core.sharing.ShareRecipientGrid
import com.campussync.app.data.model.Story
import com.campussync.app.feature.feed.StoryBar
import com.campussync.app.feature.feed.StoryGroup
import com.campussync.app.feature.feed.StoryViewer
import com.campussync.app.feature.feed.StoryViewerContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SocialInteractionsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun yourStoryViewsAnExistingStoryAndOnlyThePlusAddsAnother() {
        var adds = 0
        var opened: String? = null
        compose.setContent {
            MaterialTheme {
                StoryBar(
                    listOf(StoryGroup("me", "Me", "me", listOf(Story(id = "story")), false)),
                    "me", onAddStory = { adds++ }, onOpenStories = { opened = it }
                )
            }
        }
        compose.onNodeWithText("Your story").assertIsDisplayed()
        compose.onNodeWithContentDescription("View your story").performClick()
        compose.runOnIdle { assertEquals("me", opened); assertEquals(0, adds) }
        compose.onNodeWithContentDescription("Add story").performClick()
        compose.runOnIdle { assertEquals(1, adds) }
    }

    @Test fun yourAvatarStartsAStoryWhenThereIsNoActiveStory() {
        var adds = 0
        compose.setContent {
            MaterialTheme { StoryBar(emptyList(), "me", { adds++ }, {}) }
        }
        compose.onNodeWithContentDescription("Create your story").performClick()
        compose.runOnIdle { assertEquals(1, adds) }
    }

    @Test fun avatarGridSelectsPeopleAndKeepsPendingRequestsDisabled() {
        val selected = mutableStateOf<Set<String>>(emptySet())
        val people = listOf(ShareRecipient("person:one", "Student", "@student"), ShareRecipient("person:two", "Waiting", "Accept request", enabled = false))
        compose.setContent {
            MaterialTheme {
                ShareRecipientGrid(people, selected.value, emptySet(), true, onToggle = {
                    selected.value = if (it.key in selected.value) selected.value - it.key else selected.value + it.key
                }, modifier = Modifier.height(300.dp))
            }
        }
        compose.onNodeWithContentDescription("Share with Student").performClick().assertIsOn()
        compose.onNodeWithContentDescription("Share with Waiting").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(setOf("person:one"), selected.value) }
    }

    @Test fun swipingMovesToTheNextAuthorInsideTheViewer() {
        val stories = listOf(
            Story(id = "first", authorId = "one", authorName = "First author", text = "First story"),
            Story(id = "second", authorId = "two", authorName = "Second author", text = "Next story")
        )
        var closed = false
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                StoryViewer(StoryViewerContent(stories, "me", "college"), {}, { _, _ -> emptyList() }) {
                    closed = true
                }
            }
        }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("First story").assertIsDisplayed()
        compose.onRoot().performTouchInput { swipeLeft(durationMillis = 200) }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("Next story").assertIsDisplayed()
        compose.runOnIdle { assertEquals(false, closed) }
    }
}
