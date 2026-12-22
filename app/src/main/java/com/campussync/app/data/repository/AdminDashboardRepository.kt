package com.campussync.app.data.repository

import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

internal data class DashboardRow(
    val id: String,
    val title: String,
    val detail: String,
    val role: String?
)

internal class AdminDashboardRepository @Inject constructor(
    private val firestore: FirebaseFirestore
) {
    interface Cursor
    private data class SnapshotCursor(val document: DocumentSnapshot) : Cursor
    data class Page(val rows: List<DashboardRow>, val next: Cursor?)

    suspend fun count(collection: String, collegeId: String, activeSince: Date?): Long =
        campusQuery(collection, collegeId, activeSince)
            .count().get(AggregateSource.SERVER).awaitResult().count

    suspend fun page(
        collection: String,
        collegeId: String,
        titleKey: String,
        detailKey: String,
        activeSince: Date?,
        cursor: Cursor?
    ): Page {
        val order = if (activeSince == null) FieldPath.documentId() else FieldPath.of("endsAt")
        var query = campusQuery(collection, collegeId, activeSince).orderBy(order)
        if (cursor is SnapshotCursor) query = query.startAfter(cursor.document)
        val documents = query.limit(PAGE_SIZE).get().awaitResult().documents
        val rows = documents.map { document ->
            val date = document.getDate("startsAt")?.takeIf { collection == "events" }
                ?.let { DateFormat.getDateTimeInstance().format(it) }
            DashboardRow(
                id = document.id,
                title = document.getString(titleKey).orEmpty().ifBlank { "Untitled" },
                detail = listOfNotNull(date, document.getString(detailKey)?.takeIf { it.isNotBlank() })
                    .joinToString("\n"),
                role = if (collection == "users") document.getString("role") else null
            )
        }
        val next = documents.lastOrNull()?.takeIf { documents.size.toLong() == PAGE_SIZE }
            ?.let(::SnapshotCursor)
        return Page(rows, next)
    }

    suspend fun accountManager(collegeId: String): String? =
        firestore.collection("adminManagers").document(collegeId)
            .get().awaitResult().getString("uid")

    suspend fun removeAdminPrivileges(uid: String) {
        firestore.collection("users").document(uid).update("role", "student").awaitCompletion()
    }

    suspend fun deleteContent(collection: String, id: String) {
        firestore.collection(collection).document(id).delete().awaitCompletion()
    }

    private fun campusQuery(collection: String, collegeId: String, activeSince: Date?): Query {
        val query = firestore.collection(collection).whereEqualTo("collegeId", collegeId)
        return if (activeSince == null) query else query.whereGreaterThan("endsAt", activeSince)
    }

    private companion object {
        const val PAGE_SIZE = 30L
    }
}
