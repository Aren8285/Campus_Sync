package com.campussync.app.domain.repository

import com.campussync.app.data.model.Notice
import com.campussync.app.data.model.UserProfile

/** Cursor for the next notice page: pinned notices always come first. */
data class NoticeCursor(
    val pinned: Boolean,
    val createdAt: Long
)

data class NoticePage(
    val notices: List<Notice>,
    val nextCursor: NoticeCursor?
)

interface NoticeRepository {
    /** Pinned first, newest first, ten per page. */
    suspend fun getNotices(
        collegeId: String,
        cursor: NoticeCursor?,
        pageSize: Int = PAGE_SIZE
    ): NoticePage

    suspend fun createNotice(author: UserProfile, title: String, body: String): String

    suspend fun setPinned(noticeId: String, pinned: Boolean)

    suspend fun deleteNotice(noticeId: String)

    companion object {
        const val PAGE_SIZE = 10
    }
}
