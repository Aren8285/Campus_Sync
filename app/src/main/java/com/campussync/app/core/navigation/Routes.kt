package com.campussync.app.core.navigation

import android.net.Uri

object Routes {
    const val Welcome = "welcome"
    const val SignUp = "signup"
    const val Login = "login"
    const val ForgotPassword = "forgot_password"

    const val ProfileEdit = "profile/edit"
    const val PublicProfile = "profile/public/{uid}"

    const val CreatePost = "compose/post"
    const val PostDetail = "post/{postId}"

    const val CreateStory = "compose/story"
    const val StoryViewer = "story/{uid}"

    const val Chats = "chats"
    const val NewChat = "chats/new"
    const val ChatThread = "chat/{chatId}?about={about}"

    const val Boards = "boards"
    const val CreateBoard = "compose/board"
    const val BoardThreads = "boards/{boardId}"
    const val CreateThread = "boards/{boardId}/new"
    const val ThreadDetail = "boards/{boardId}/threads/{threadId}"

    const val EventDetail = "events/detail/{eventId}"
    const val CreateEvent = "events/create"
    const val EditEvent = "events/edit/{eventId}"
    const val CreateNotice = "events/notice/new"
    const val EventTicket = "events/ticket/{eventId}"
    const val EventScanner = "events/scan/{eventId}"
    const val EventReport = "events/report/{eventId}"

    const val ResourceDetail = "learn/resource/{resourceId}"
    const val UploadResource = "learn/upload"
    const val MyResources = "learn/mine"
    const val Bookmarks = "learn/bookmarks"
    const val DoubtDetail = "learn/doubt/{doubtId}"
    const val AskDoubt = "learn/ask"
    const val MyDoubts = "learn/mydoubts"
    const val MyAnswers = "learn/myanswers"
    const val TutorDetail = "learn/tutor/{tutorUid}"
    const val TutorProfile = "learn/become-tutor"
    const val MyTutoring = "learn/tutoring"

    const val Collab = "collab"
    const val PartnerPost = "collab/post/{postId}"
    const val CreatePartnerPost = "collab/new?kind={kind}"
    const val MyPartnerPosts = "collab/mine"
    const val MyPartnerRequests = "collab/requests"

    const val MyKarma = "profile/karma"
    const val KarmaLeaderboard = "profile/karma/leaderboard"
    const val FlairPicker = "profile/flair"

    const val Safety = "safety"
    const val SafetySos = "safety/sos"
    const val AdminDashboard = "settings/admin-dashboard"
    const val Moderation = "safety/moderation"
    const val CreateCampusAlert = "safety/alerts/new"

    const val Settings = "settings"
    const val SettingsAccount = "settings/account"
    const val SettingsDeleteAccount = "settings/account/delete"
    const val SettingsPrivacy = "settings/privacy"
    const val SettingsNotifications = "settings/notifications"
    const val SettingsAppearance = "settings/appearance"
    const val SettingsBlocked = "settings/blocked"
    const val SettingsSaved = "settings/saved"
    const val SettingsData = "settings/data"
    const val SettingsLanguage = "settings/language"
    const val SettingsHelp = "settings/help"
    const val SettingsTerms = "settings/terms"
    const val SettingsPrivacyPolicy = "settings/privacy-policy"
    const val SettingsAbout = "settings/about"

    const val Alumni = "alumni"
    const val AlumniDetail = "alumni/profile/{uid}"
    const val AlumniProfileEdit = "alumni/edit"
    const val MyMentorship = "alumni/mentorship"
    const val CreateCareerPost = "alumni/career/new"
    const val CareerPostDetail = "alumni/career/{postId}"
    const val CreateJobPost = "alumni/jobs/new"

    const val MarketListing = "market/listing/{listingId}"
    const val CreateListing = "market/new"
    const val EditListing = "market/edit/{listingId}"
    const val MyListings = "market/mine"
    const val Wishlist = "market/wishlist"

    const val PublicProfileArg = "uid"
    const val PostIdArg = "postId"
    const val StoryUidArg = "uid"
    const val ChatThreadArg = "chatId"
    const val ChatThreadAboutArg = "about"
    const val BoardIdArg = "boardId"
    const val ThreadIdArg = "threadId"
    const val EventIdArg = "eventId"
    const val ResourceIdArg = "resourceId"
    const val DoubtIdArg = "doubtId"
    const val TutorUidArg = "tutorUid"
    const val ListingIdArg = "listingId"
    const val PartnerPostArg = "postId"
    const val PartnerKindArg = "kind"
    const val CareerPostIdArg = "postId"

    fun publicProfile(uid: String): String = "profile/public/$uid"

    fun postDetail(postId: String): String = "post/$postId"

    fun alumniDetail(uid: String): String = "alumni/profile/$uid"

    fun careerPost(postId: String): String = "alumni/career/$postId"

    fun storyViewer(uid: String): String = "story/$uid"

    fun chatThread(chatId: String, about: String = ""): String =
        if (about.isBlank()) "chat/$chatId" else "chat/$chatId?about=${Uri.encode(about)}"

    fun boardThreads(boardId: String): String = "boards/$boardId"

    fun createThread(boardId: String): String = "boards/$boardId/new"

    fun threadDetail(boardId: String, threadId: String): String =
        "boards/$boardId/threads/$threadId"

    fun eventDetail(eventId: String): String = "events/detail/$eventId"

    fun editEvent(eventId: String): String = "events/edit/$eventId"

    fun eventTicket(eventId: String): String = "events/ticket/$eventId"

    fun eventScanner(eventId: String): String = "events/scan/$eventId"

    fun eventReport(eventId: String): String = "events/report/$eventId"

    fun resourceDetail(resourceId: String): String = "learn/resource/$resourceId"

    fun doubtDetail(doubtId: String): String = "learn/doubt/$doubtId"

    fun tutorDetail(uid: String): String = "learn/tutor/$uid"

    fun listingDetail(listingId: String): String = "market/listing/$listingId"

    fun partnerPost(postId: String): String = "collab/post/$postId"

    fun createPartnerPost(kind: String): String = "collab/new?kind=$kind"

    fun editListing(listingId: String): String = "market/edit/$listingId"
}
