package com.campussync.app.domain.repository

import com.campussync.app.data.model.CareerComment
import com.campussync.app.data.model.CareerKind
import com.campussync.app.data.model.CareerPost

data class CareerCursor(val createdAt: Long)

data class CareerPage(val posts: List<CareerPost>, val next: CareerCursor?)

/** Career posts written by alumni, plus their simple comments. */
interface CareerRepository {
    suspend fun getPosts(cursor: CareerCursor?): CareerPage

    suspend fun getPost(postId: String): CareerPost?

    suspend fun create(title: String, body: String, kind: CareerKind)

    suspend fun toggleUpvote(post: CareerPost)

    suspend fun getComments(postId: String): List<CareerComment>

    suspend fun addComment(post: CareerPost, body: String)

    suspend fun deleteComment(post: CareerPost, comment: CareerComment)

    companion object {
        const val PAGE_SIZE = 10
        const val COMMENT_LIMIT = 100
        const val MAX_TITLE = 120
        const val MAX_BODY = 2000
        const val MAX_COMMENT = 500
    }
}
