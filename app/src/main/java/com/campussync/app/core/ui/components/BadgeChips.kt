package com.campussync.app.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.campussync.app.core.badges.CampusBadge

/**
 * Small outlined chips for a student's badges.
 *
 * These are display-only: badges are granted by editing the user document in the
 * Firebase console, never from the app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BadgeChips(
    badges: List<String>,
    modifier: Modifier = Modifier
) {
    val labels = CampusBadge.labels(badges)
    if (labels.isEmpty()) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        labels.forEach { label -> TagChip(text = label) }
    }
}
