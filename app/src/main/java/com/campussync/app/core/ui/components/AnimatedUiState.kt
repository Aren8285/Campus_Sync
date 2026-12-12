package com.campussync.app.core.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Animate state changes without replaying the animation on each live data update. */
@Composable
fun <T> AnimatedUiState(
    state: UiState<T>,
    modifier: Modifier = Modifier,
    content: @Composable (UiState<T>) -> Unit
) {
    AnimatedContent(
        targetState = state,
        modifier = modifier,
        contentKey = { it::class },
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
        label = "Screen state"
    ) { content(it) }
}
