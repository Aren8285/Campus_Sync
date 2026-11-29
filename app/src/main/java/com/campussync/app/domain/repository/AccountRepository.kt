package com.campussync.app.domain.repository

/** The ordered cleanup steps run before the account itself is deleted. */
enum class DeleteStep {
    Devices,
    Bookmarks,
    Wishlist,
    Preferences,
    TutorProfile,
    AlumniProfile,
    Follows,
    Blocks,
    Username,
    Content,
    Profile,
    Account
}

data class DeleteResult(
    /** True when the Firebase Auth account itself was removed. */
    val deleted: Boolean,
    /** Steps that failed but did not stop the rest of the deletion. */
    val failedSteps: List<DeleteStep>
)

/** Re-authenticated account actions. Deleting the Auth user always happens last. */
interface AccountRepository {
    suspend fun changePassword(currentPassword: String, newPassword: String)

    /**
     * Deletes the owner's device tokens, saved items, settings, profiles, follow
     * edges, blocks, username, and profile, then the Auth user. Other people's
     * content and this student's posts/comments are not bulk-deleted unless
     * [deleteOwnContent] is true (posts, stories, and listings, 100 each).
     */
    suspend fun deleteAccount(
        password: String,
        deleteOwnContent: Boolean,
        onStep: (DeleteStep) -> Unit = {}
    ): DeleteResult
}
