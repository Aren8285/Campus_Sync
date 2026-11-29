package com.campussync.app.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * A filter chip that opens a small menu of single choices.
 *
 * Used where several values could be picked but only one is active at a time.
 */
@Composable
fun MenuChip(
    label: String,
    selected: Boolean,
    options: List<Pair<String, () -> Unit>>,
    onClear: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        FilterChip(
            selected = selected,
            onClick = { expanded = true },
            label = { Text(text = label) }
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (text, action) ->
                DropdownMenuItem(
                    text = { Text(text = text) },
                    onClick = {
                        action()
                        expanded = false
                    }
                )
            }
            DropdownMenuItem(
                text = { Text(text = "Clear filter") },
                onClick = {
                    onClear()
                    expanded = false
                }
            )
        }
    }
}
