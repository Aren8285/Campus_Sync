package com.campussync.app.core.sharing

import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.Post
import java.net.URI
import java.text.DateFormat
import java.util.Date

enum class SharedKind(val path: String, val label: String) {
    Post("post", "Post"), Event("event", "Event")
}

/** References carry no authority: opening one still goes through normal access checks. */
data class ShareReference(val kind: SharedKind, val id: String) {
    init { require(validId.matches(id)) { "Invalid shared item" } }
    val link: String get() = "campussync://${kind.path}/$id"

    companion object {
        private val validId = Regex("[A-Za-z0-9_-]{1,128}")
        fun parse(value: String?): ShareReference? = runCatching {
            val uri = URI(value?.trim() ?: return null)
            if (uri.scheme != "campussync" || uri.rawQuery != null || uri.rawFragment != null ||
                uri.userInfo != null || uri.port != -1) return null
            val kind = SharedKind.entries.firstOrNull { it.path == uri.host } ?: return null
            ShareReference(kind, uri.path.removePrefix("/"))
        }.getOrNull()

        fun fromMessage(text: String): ShareReference? = parse(text.trim().lineSequence().lastOrNull())
    }
}

data class SharedContent(
    val reference: ShareReference,
    val title: String,
    val description: String,
    val imageUrls: List<String> = emptyList()
) {
    // Fits the existing 2,000-character chat schema, including image-only posts.
    val messageText: String get() = buildString {
        append("Campus Sync ${reference.kind.label.lowercase()}\n")
        append(title.take(140))
        if (description.isNotBlank()) append("\n\n${description.take(1_400)}")
        append("\n\n${reference.link}")
    }

    companion object {
        fun from(post: Post) = SharedContent(
            ShareReference(SharedKind.Post, post.id),
            "${post.authorName.ifBlank { "Student" }}${post.authorUsername.takeIf { it.isNotBlank() }?.let { " (@$it)" }.orEmpty()}",
            post.text.ifBlank { "Photo post" },
            post.imageUrls
        )

        fun from(event: CampusEvent) = SharedContent(
            ShareReference(SharedKind.Event, event.id), event.title,
            buildString {
                if (event.startsAt > 0) append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(event.startsAt)))
                if (event.venue.isNotBlank()) append("\n${event.venue}")
                if (event.hostName.isNotBlank()) append("\nHosted by ${event.hostName}")
                if (event.description.isNotBlank()) append("\n\n${event.description.take(900)}")
            },
            listOf(event.bannerUrl).filter { it.isNotBlank() }
        )
    }
}
