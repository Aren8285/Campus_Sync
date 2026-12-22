package com.campussync.app.feature.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campussync.app.core.ui.components.InitialsAvatar
import com.campussync.app.core.ui.components.ProfileAvatar

private fun Modifier.storyRing(unseen: Boolean): Modifier =
    border(1.dp, Color(0xFF888888), CircleShape)
        .padding(1.dp)
        .border(2.dp, if (unseen) Color.White else Color.Black, CircleShape)

@Composable
fun StoryBar(
    groups: List<StoryGroup>,
    currentUid: String,
    onAddStory: () -> Unit,
    onOpenStories: (String) -> Unit,
    modifier: Modifier = Modifier,
    currentName: String = "You",
    currentAvatarUrl: String = ""
) {
    val own = groups.firstOrNull { currentUid.isNotBlank() && it.authorId == currentUid }
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "your-story") {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(76.dp)) {
                    val ring = if (own != null) Modifier.storyRing(own.hasUnseen) else Modifier
                    Box(
                        Modifier.size(72.dp).then(ring).padding(5.dp).clip(CircleShape)
                            .semantics { contentDescription = if (own != null) "View your story" else "Create your story" }
                            .clickable { if (own != null) onOpenStories(own.authorId) else onAddStory() },
                        contentAlignment = Alignment.Center
                    ) {
                        ProfileAvatar(currentName, currentAvatarUrl, size = 62.dp)
                    }
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(26.dp)
                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                            .clip(CircleShape).background(Color(0xFF0095F6)).clickable(onClick = onAddStory),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Outlined.Add, contentDescription = "Add story", tint = Color.White, modifier = Modifier.size(19.dp)) }
                }
                Text("Your story", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 5.dp))
            }
        }
        items(groups.filter { it.authorId != currentUid }, key = { it.authorId }) { group ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val ring = Modifier.storyRing(group.hasUnseen)
                Box(
                    Modifier.size(72.dp).then(ring).padding(5.dp).clip(CircleShape)
                        .semantics { contentDescription = "View ${group.authorName}'s story" }
                        .clickable { onOpenStories(group.authorId) },
                    contentAlignment = Alignment.Center
                ) { InitialsAvatar(group.authorName, size = 62.dp) }
                Text(
                    group.authorName.substringBefore(' '), style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 76.dp).padding(top = 9.dp)
                )
            }
        }
    }
}
