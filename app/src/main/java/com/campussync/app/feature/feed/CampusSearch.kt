package com.campussync.app.feature.feed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campussync.app.domain.repository.CampusSearchCursor
import com.campussync.app.domain.repository.CampusSearchHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun CampusSearch(term: String, model: FeedViewModel, openPerson: (String) -> Unit, openPost: (String) -> Unit) {
    var people by remember(term) { mutableStateOf(emptyList<CampusSearchHit>()) }
    var posts by remember(term) { mutableStateOf(emptyList<CampusSearchHit>()) }
    var cursor by remember(term) { mutableStateOf(CampusSearchCursor()) }
    var attempt by remember(term) { mutableIntStateOf(0) }
    var busy by remember(term) { mutableStateOf(true) }
    var error by remember(term) { mutableStateOf<String?>(null) }
    LaunchedEffect(term, attempt) {
        busy = true
        error = null
        if (attempt == 0) delay(450)
        try {
            val page = model.search(term, cursor)
            people = people + page.people
            posts = posts + page.posts
            cursor = page.next
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = "Couldn’t search your campus. Check your connection and try again."
        } finally { busy = false }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (people.isNotEmpty()) item { Text("People", style = MaterialTheme.typography.titleMedium) }
        items(people, key = { "user:" + it.id }) { hit -> SearchRow(hit) { openPerson(hit.id) } }
        if (posts.isNotEmpty()) item { Text("Posts", style = MaterialTheme.typography.titleMedium) }
        items(posts, key = { "post:" + it.id }) { hit -> SearchRow(hit) { openPost(hit.id) } }
        item {
            when {
                busy -> CircularProgressIndicator()
                error != null -> Column { Text(error.orEmpty()); TextButton(onClick = { attempt++ }) { Text("Retry") } }
                cursor.people != null || cursor.posts != null -> OutlinedButton(onClick = { attempt++ }) {
                    Text("Search more of your campus")
                }
                people.isEmpty() && posts.isEmpty() -> Text("No matching people or posts in your campus.")
            }
        }
    }
}

@Composable
private fun SearchRow(hit: CampusSearchHit, open: () -> Unit) {
    ListItem(modifier = Modifier.clickable(onClick = open), headlineContent = { Text(hit.title) },
        supportingContent = { Text(hit.detail, maxLines = 2, overflow = TextOverflow.Ellipsis) })
}
