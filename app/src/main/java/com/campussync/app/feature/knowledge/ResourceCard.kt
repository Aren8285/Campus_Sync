package com.campussync.app.feature.knowledge

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.StudyResource
import java.util.Locale

/** One row in any Learn list. Keeps the card consistent across screens. */
@Composable
fun ResourceCard(
    resource: StudyResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = resource.title.ifBlank { "Untitled resource" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = resource.subject.ifBlank { "General" })
                TagChip(text = "Sem ${resource.semester}")
                if (resource.examYear != null) {
                    TagChip(
                        text = "${resource.examYear}" +
                            (resource.examType?.let { " · ${it.label}" } ?: "")
                    )
                }
            }

            if (resource.description.isNotBlank()) {
                Text(
                    text = resource.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = resource.authorName.ifBlank { "Student" },
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = " · ${formatRelativeTime(resource.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = ratingLabel(resource),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = " · ${resource.score} upvotes",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** "4.5 ★ (12)" or "No ratings yet". */
fun ratingLabel(resource: StudyResource): String {
    if (resource.ratingCount <= 0L) return "No ratings yet"
    val average = String.format(Locale.US, "%.1f", resource.averageRating)
    return "$average ★ (${resource.ratingCount})"
}
