package com.campussync.app.core.sharing

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campussync.app.core.ui.components.ProfileAvatar

@Composable
internal fun ShareRecipientGrid(
    recipients: List<ShareRecipient>, selected: Set<String>, sent: Set<String>, enabled: Boolean,
    onToggle: (ShareRecipient) -> Unit, modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4), modifier = modifier,
        contentPadding = PaddingValues(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(recipients, key = { it.key }) { recipient ->
            val isSent = recipient.key in sent
            val checked = recipient.key in selected
            Column(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(value = checked, enabled = enabled && recipient.enabled && !isSent, role = Role.Checkbox) { onToggle(recipient) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Share with ${recipient.name}"
                        stateDescription = when { isSent -> "Sent"; !recipient.enabled -> "Accept request first"; checked -> "Selected"; else -> "Not selected" }
                    }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(66.dp), contentAlignment = Alignment.TopCenter) {
                    ProfileAvatar(recipient.name, recipient.person?.avatarUrl.orEmpty(), size = 60.dp)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = checked || isSent, modifier = Modifier.align(Alignment.BottomEnd),
                        enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut()
                    ) {
                        Icon(Icons.Filled.CheckCircle, null, tint = Color(0xFF0095F6), modifier = Modifier.size(24.dp).background(Color.White, CircleShape))
                    }
                }
                Text(recipient.name.ifBlank { "Student" }, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                if (isSent || !recipient.enabled || recipient.detail.startsWith("@")) Text(
                    when { isSent -> "Sent"; !recipient.enabled -> "Accept request"; else -> recipient.detail },
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
