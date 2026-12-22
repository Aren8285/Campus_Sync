package com.campussync.app.core.navigation

import com.campussync.app.core.sharing.SharedKind
import com.campussync.app.core.sharing.ShareReference
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.campussync.app.core.notifications.RegisterForPushNotifications
import com.campussync.app.core.notifications.SosNotifier
import com.campussync.app.core.notifications.SyncEventReminders
import com.campussync.app.core.ui.components.PlaceholderScreen
import com.campussync.app.feature.alumni.AlumniDetailScreen
import com.campussync.app.feature.alumni.AlumniProfileEditScreen
import com.campussync.app.feature.alumni.AlumniScreen
import com.campussync.app.feature.alumni.CareerPostDetailScreen
import com.campussync.app.feature.alumni.CreateCareerPostScreen
import com.campussync.app.feature.alumni.CreateJobScreen
import com.campussync.app.feature.alumni.MyMentorshipScreen
import com.campussync.app.feature.boards.BoardThreadsScreen
import com.campussync.app.feature.boards.BoardsScreen
import com.campussync.app.feature.boards.CreateBoardScreen
import com.campussync.app.feature.boards.CreateThreadScreen
import com.campussync.app.feature.boards.ThreadDetailScreen
import com.campussync.app.feature.chat.ChatListScreen
import com.campussync.app.feature.chat.ChatThreadScreen
import com.campussync.app.feature.chat.NewChatScreen
import com.campussync.app.feature.collab.CollabScreen
import com.campussync.app.feature.collab.CreatePartnerPostScreen
import com.campussync.app.feature.collab.MyPartnerPostsScreen
import com.campussync.app.feature.collab.MyPartnerRequestsScreen
import com.campussync.app.feature.collab.PartnerPostDetailScreen
import com.campussync.app.feature.events.CreateEventScreen
import com.campussync.app.feature.events.CreateNoticeScreen
import com.campussync.app.feature.events.EventDetailScreen
import com.campussync.app.feature.events.EventReportScreen
import com.campussync.app.feature.events.EventsScreen
import com.campussync.app.feature.events.QrScannerScreen
import com.campussync.app.feature.events.TicketScreen
import com.campussync.app.feature.feed.CreatePostScreen
import com.campussync.app.feature.feed.CreateStoryScreen
import com.campussync.app.feature.feed.FeedScreen
import com.campussync.app.feature.feed.PostDetailScreen
import com.campussync.app.feature.feed.StoryViewerScreen
import com.campussync.app.feature.knowledge.AskDoubtScreen
import com.campussync.app.feature.knowledge.DoubtDetailScreen
import com.campussync.app.feature.knowledge.KnowledgeScreen
import com.campussync.app.feature.knowledge.MyDoubtsScreen
import com.campussync.app.feature.knowledge.MyResourcesScreen
import com.campussync.app.feature.knowledge.MyTutoringScreen
import com.campussync.app.feature.knowledge.ResourceDetailScreen
import com.campussync.app.feature.knowledge.TutorDetailScreen
import com.campussync.app.feature.knowledge.TutorProfileScreen
import com.campussync.app.feature.knowledge.UploadResourceScreen
import com.campussync.app.feature.market.ListingDetailScreen
import com.campussync.app.feature.market.ListingFormScreen
import com.campussync.app.feature.market.MarketScreen
import com.campussync.app.feature.market.MyListingsScreen
import com.campussync.app.feature.market.WishlistScreen
import com.campussync.app.feature.profile.EditProfileScreen
import com.campussync.app.feature.profile.FlairPickerScreen
import com.campussync.app.feature.profile.KarmaLeaderboardScreen
import com.campussync.app.feature.profile.MyKarmaScreen
import com.campussync.app.feature.profile.ProfileScreen
import com.campussync.app.feature.profile.PublicProfileScreen
import com.campussync.app.feature.settings.AboutScreen
import com.campussync.app.feature.settings.AccountScreen
import com.campussync.app.feature.settings.AppearanceScreen
import com.campussync.app.feature.settings.BlockedUsersScreen
import com.campussync.app.feature.settings.DataSettingsScreen
import com.campussync.app.feature.settings.DeleteAccountScreen
import com.campussync.app.feature.settings.HelpLegalScreen
import com.campussync.app.feature.settings.LanguageScreen
import com.campussync.app.feature.settings.NotificationsSettingsScreen
import com.campussync.app.feature.settings.PrivacyPolicyScreen
import com.campussync.app.feature.settings.PrivacyScreen
import com.campussync.app.feature.settings.SavedItemsScreen
import com.campussync.app.feature.settings.SettingsScreen
import com.campussync.app.feature.settings.TermsScreen
import com.campussync.app.feature.safety.CreateCampusAlertScreen
import com.campussync.app.feature.safety.AdminDashboardScreen
import com.campussync.app.feature.safety.ModerationScreen
import com.campussync.app.feature.safety.SafetyScreen
import com.campussync.app.feature.safety.SosScreen
import com.campussync.app.feature.safety.SosWatcherViewModel

@Composable
fun MainShell(
    initialSharedItem: ShareReference? = null,
    onInitialSharedItemHandled: () -> Unit = {},
    initialChatId: String? = null,
    onInitialChatHandled: () -> Unit = {},
    initialEventId: String? = null,
    onInitialEventHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()

    RegisterForPushNotifications()
    // Replaces local reminders with the current "Going" list on every app start.
    SyncEventReminders()

    // Security and admins get a live SOS count and a high-priority notification
    // while this shell is open. There is no background push without a server.
    val sosWatcher: SosWatcherViewModel = hiltViewModel()
    val activeSosCount by sosWatcher.activeCount.collectAsStateWithLifecycle()
    val notificationContext = LocalContext.current
    LaunchedEffect(sosWatcher) {
        sosWatcher.newAlert.collect { alert ->
            SosNotifier.show(notificationContext, alert)
        }
    }
    val currentRoute = currentBackStackEntry?.destination?.route
    val showBottomBar = TopLevelDestination.entries.any { it.route == currentRoute }

    LaunchedEffect(initialSharedItem) {
        initialSharedItem?.let { item ->
            navController.navigate(if (item.kind == SharedKind.Post) Routes.postDetail(item.id) else Routes.eventDetail(item.id)) {
                launchSingleTop = true
            }
            onInitialSharedItemHandled()
        }
    }

    // A message notification opens the conversation it belongs to.
    LaunchedEffect(initialChatId) {
        val chatId = initialChatId
        if (!chatId.isNullOrBlank()) {
            navController.navigate(Routes.chatThread(chatId))
            onInitialChatHandled()
        }
    }

    // An event reminder opens the event it belongs to.
    LaunchedEffect(initialEventId) {
        val eventId = initialEventId
        if (!eventId.isNullOrBlank()) {
            navController.navigate(Routes.eventDetail(eventId))
            onInitialEventHandled()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        TopLevelDestination.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = currentRoute == destination.route,
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                onClick = {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = destination.icon,
                                        contentDescription = destination.label
                                    )
                                },
                                label = { Text(text = destination.label) }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 } },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { -it / 12 } },
            popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 12 } },
            navController = navController,
            startDestination = TopLevelDestination.Home.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(TopLevelDestination.Home.route) {
                FeedScreen(
                    onCreatePost = { navController.navigate(Routes.CreatePost) },
                    onOpenPost = { postId ->
                        navController.navigate(Routes.postDetail(postId))
                    },
                    onOpenProfile = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    },
                    onAddStory = { navController.navigate(Routes.CreateStory) },
                    onOpenStories = { uid ->
                        navController.navigate(Routes.storyViewer(uid))
                    },
                    onOpenChats = { navController.navigate(Routes.Chats) },
                    onOpenBoards = { navController.navigate(Routes.Boards) },
                    onOpenCollab = { navController.navigate(Routes.Collab) },
                    onOpenSafety = { navController.navigate(Routes.Safety) },
                    onOpenAlumni = { navController.navigate(Routes.Alumni) },
                    onOpenSettings = { navController.navigate(Routes.Settings) },
                    activeSosCount = activeSosCount
                )
            }

            composable(TopLevelDestination.Events.route) {
                EventsScreen(
                    onCreateEvent = { navController.navigate(Routes.CreateEvent) },
                    onCreateNotice = { navController.navigate(Routes.CreateNotice) },
                    onOpenEvent = { eventId ->
                        navController.navigate(Routes.eventDetail(eventId))
                    },
                    onOpenReport = { eventId ->
                        navController.navigate(Routes.eventReport(eventId))
                    }
                )
            }

            composable(TopLevelDestination.Learn.route) {
                KnowledgeScreen(
                    onOpenResource = { resourceId ->
                        navController.navigate(Routes.resourceDetail(resourceId))
                    },
                    onUpload = { navController.navigate(Routes.UploadResource) },
                    onOpenMine = { navController.navigate(Routes.MyResources) },
                    onOpenBookmarks = { navController.navigate(Routes.Bookmarks) },
                    onOpenDoubt = { doubtId ->
                        navController.navigate(Routes.doubtDetail(doubtId))
                    },
                    onAskDoubt = { navController.navigate(Routes.AskDoubt) },
                    onOpenMyDoubts = { navController.navigate(Routes.MyDoubts) },
                    onOpenMyAnswers = { navController.navigate(Routes.MyAnswers) },
                    onOpenTutor = { uid ->
                        navController.navigate(Routes.tutorDetail(uid))
                    },
                    onEditTutorProfile = { navController.navigate(Routes.TutorProfile) },
                    onOpenTutoring = { navController.navigate(Routes.MyTutoring) }
                )
            }

            composable(TopLevelDestination.Market.route) {
                MarketScreen(
                    onOpenListing = { listingId ->
                        navController.navigate(Routes.listingDetail(listingId))
                    },
                    onCreateListing = { navController.navigate(Routes.CreateListing) },
                    onOpenMyListings = { navController.navigate(Routes.MyListings) },
                    onOpenWishlist = { navController.navigate(Routes.Wishlist) }
                )
            }

            composable(Routes.CreateListing) {
                ListingFormScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.EditListing,
                arguments = listOf(
                    navArgument(Routes.ListingIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                ListingFormScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.MarketListing,
                arguments = listOf(
                    navArgument(Routes.ListingIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                ListingDetailScreen(
                    onBack = { navController.popBackStack() },
                    onEdit = { listingId ->
                        navController.navigate(Routes.editListing(listingId))
                    },
                    onOpenProfile = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    },
                    onOpenChat = { chatId, about ->
                        navController.navigate(Routes.chatThread(chatId, about))
                    }
                )
            }

            composable(Routes.MyListings) {
                MyListingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenListing = { listingId ->
                        navController.navigate(Routes.listingDetail(listingId))
                    }
                )
            }

            composable(Routes.Wishlist) {
                WishlistScreen(
                    onBack = { navController.popBackStack() },
                    onOpenListing = { listingId ->
                        navController.navigate(Routes.listingDetail(listingId))
                    }
                )
            }

            composable(TopLevelDestination.Profile.route) {
                ProfileScreen(
                    onEdit = { navController.navigate(Routes.ProfileEdit) },
                    onViewPublicProfile = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    },
                    onOpenChats = { navController.navigate(Routes.Chats) },
                    onOpenCollab = { navController.navigate(Routes.Collab) },
                    onOpenKarma = { navController.navigate(Routes.MyKarma) },
                    onOpenSafety = { navController.navigate(Routes.Safety) },
                    onOpenAlumni = { navController.navigate(Routes.Alumni) },
                    onOpenSettings = { navController.navigate(Routes.Settings) },
                    activeSosCount = activeSosCount
                )
            }

            composable(Routes.Safety) {
                SafetyScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSos = { navController.navigate(Routes.SafetySos) },
                    onOpenModeration = { navController.navigate(Routes.Moderation) },
                    onCreateCampusAlert = {
                        navController.navigate(Routes.CreateCampusAlert)
                    }
                )
            }

            composable(Routes.SafetySos) {
                SosScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.AdminDashboard) {
                AdminDashboardScreen(
                    onBack = { navController.popBackStack() },
                    onOpen = { route -> navController.navigate(route) }
                )
            }

            composable(Routes.Moderation) {
                ModerationScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.CreateCampusAlert) {
                CreateCampusAlertScreen(
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }

            composable(Routes.Settings) {
                SettingsScreen(
                    onOpenDashboard = { navController.navigate(Routes.AdminDashboard) },
                    onBack = { navController.popBackStack() },
                    onOpenAccount = { navController.navigate(Routes.SettingsAccount) },
                    onOpenPrivacy = { navController.navigate(Routes.SettingsPrivacy) },
                    onOpenNotifications = {
                        navController.navigate(Routes.SettingsNotifications)
                    },
                    onOpenAppearance = { navController.navigate(Routes.SettingsAppearance) },
                    onOpenBlocked = { navController.navigate(Routes.SettingsBlocked) },
                    onOpenSaved = { navController.navigate(Routes.SettingsSaved) },
                    onOpenData = { navController.navigate(Routes.SettingsData) },
                    onOpenLanguage = { navController.navigate(Routes.SettingsLanguage) },
                    onOpenHelp = { navController.navigate(Routes.SettingsHelp) },
                    onOpenAbout = { navController.navigate(Routes.SettingsAbout) }
                )
            }

            composable(Routes.SettingsAccount) {
                AccountScreen(
                    onBack = { navController.popBackStack() },
                    onDeleteAccount = {
                        navController.navigate(Routes.SettingsDeleteAccount)
                    }
                )
            }

            composable(Routes.SettingsDeleteAccount) {
                DeleteAccountScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsPrivacy) {
                PrivacyScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsNotifications) {
                NotificationsSettingsScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsAppearance) {
                AppearanceScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsBlocked) {
                BlockedUsersScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsSaved) {
                SavedItemsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenResource = { resourceId ->
                        navController.navigate(Routes.resourceDetail(resourceId))
                    },
                    onOpenListing = { listingId ->
                        navController.navigate(Routes.listingDetail(listingId))
                    }
                )
            }

            composable(Routes.SettingsData) {
                DataSettingsScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsLanguage) {
                LanguageScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsHelp) {
                HelpLegalScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTerms = { navController.navigate(Routes.SettingsTerms) },
                    onOpenPrivacy = {
                        navController.navigate(Routes.SettingsPrivacyPolicy)
                    }
                )
            }

            composable(Routes.SettingsTerms) {
                TermsScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsPrivacyPolicy) {
                PrivacyPolicyScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SettingsAbout) {
                AboutScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.Alumni) {
                AlumniScreen(
                    onBack = { navController.popBackStack() },
                    onOpenProfile = { uid ->
                        navController.navigate(Routes.alumniDetail(uid))
                    },
                    onOpenMyProfile = {
                        navController.navigate(Routes.AlumniProfileEdit)
                    },
                    onOpenMyMentorship = {
                        navController.navigate(Routes.MyMentorship)
                    },
                    onCreateCareerPost = {
                        navController.navigate(Routes.CreateCareerPost)
                    },
                    onOpenCareerPost = { postId ->
                        navController.navigate(Routes.careerPost(postId))
                    },
                    onCreateJobPost = {
                        navController.navigate(Routes.CreateJobPost)
                    }
                )
            }

            composable(
                route = Routes.AlumniDetail,
                arguments = listOf(
                    navArgument(Routes.PublicProfileArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                AlumniDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenChat = { chatId ->
                        navController.navigate(Routes.chatThread(chatId))
                    }
                )
            }

            composable(Routes.AlumniProfileEdit) {
                AlumniProfileEditScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(Routes.MyMentorship) {
                MyMentorshipScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.CreateCareerPost) {
                CreateCareerPostScreen(
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.CareerPostDetail,
                arguments = listOf(
                    navArgument(Routes.CareerPostIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                CareerPostDetailScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.CreateJobPost) {
                CreateJobScreen(
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }

            composable(Routes.Collab) {
                CollabScreen(
                    onOpenPost = { postId ->
                        navController.navigate(Routes.partnerPost(postId))
                    },
                    onCreatePost = { kind ->
                        navController.navigate(Routes.createPartnerPost(kind.wireValue))
                    },
                    onOpenMyPosts = { navController.navigate(Routes.MyPartnerPosts) },
                    onOpenMyRequests = { navController.navigate(Routes.MyPartnerRequests) },
                    onOpenLeaderboard = { navController.navigate(Routes.KarmaLeaderboard) },
                    onOpenStudent = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    }
                )
            }

            composable(
                route = Routes.PartnerPost,
                arguments = listOf(
                    navArgument(Routes.PartnerPostArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                PartnerPostDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenProfile = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    },
                    onOpenChat = { chatId, about ->
                        navController.navigate(Routes.chatThread(chatId, about))
                    },
                    onDeleted = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.CreatePartnerPost,
                arguments = listOf(
                    navArgument(Routes.PartnerKindArg) {
                        defaultValue = "study"
                    }
                )
            ) {
                CreatePartnerPostScreen(
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }

            composable(Routes.MyPartnerPosts) {
                MyPartnerPostsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPost = { postId ->
                        navController.navigate(Routes.partnerPost(postId))
                    }
                )
            }

            composable(Routes.MyPartnerRequests) {
                MyPartnerRequestsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPost = { postId ->
                        navController.navigate(Routes.partnerPost(postId))
                    }
                )
            }

            composable(Routes.MyKarma) {
                MyKarmaScreen(
                    onBack = { navController.popBackStack() },
                    onOpenLeaderboard = { navController.navigate(Routes.KarmaLeaderboard) },
                    onOpenFlair = { navController.navigate(Routes.FlairPicker) }
                )
            }

            composable(Routes.KarmaLeaderboard) {
                KarmaLeaderboardScreen(
                    onBack = { navController.popBackStack() },
                    onOpenStudent = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    }
                )
            }

            composable(Routes.FlairPicker) {
                FlairPickerScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.ProfileEdit) {
                EditProfileScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.PublicProfile,
                arguments = listOf(
                    navArgument(Routes.PublicProfileArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                PublicProfileScreen(
                    onBack = { navController.popBackStack() },
                    onOpenChat = { chatId ->
                        navController.navigate(Routes.chatThread(chatId))
                    }
                )
            }

            composable(Routes.CreatePost) {
                CreatePostScreen(
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.PostDetail,
                arguments = listOf(
                    navArgument(Routes.PostIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                PostDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenProfile = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    }
                )
            }

            composable(Routes.CreateStory) {
                CreateStoryScreen(
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.StoryViewer,
                arguments = listOf(
                    navArgument(Routes.StoryUidArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                StoryViewerScreen(onClose = { navController.popBackStack() })
            }

            composable(Routes.Chats) {
                ChatListScreen(
                    onBack = { navController.popBackStack() },
                    onOpenChat = { chatId ->
                        navController.navigate(Routes.chatThread(chatId))
                    },
                    onNewChat = { navController.navigate(Routes.NewChat) }
                )
            }

            composable(Routes.NewChat) {
                NewChatScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { chatId ->
                        navController.navigate(Routes.chatThread(chatId)) {
                            popUpTo(Routes.NewChat) { inclusive = true }
                        }
                    }
                )
            }

            composable(
                route = Routes.ChatThread,
                arguments = listOf(
                    navArgument(Routes.ChatThreadArg) {
                        type = NavType.StringType
                    },
                    navArgument(Routes.ChatThreadAboutArg) {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) {
                ChatThreadScreen(
                    onOpenShared = { item ->
                        navController.navigate(if (item.kind == SharedKind.Post) Routes.postDetail(item.id) else Routes.eventDetail(item.id)) { launchSingleTop = true }
                    },
                    onBack = { navController.popBackStack() },
                    onOpenProfile = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    }
                )
            }

            composable(Routes.Boards) {
                BoardsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenBoard = { boardId ->
                        navController.navigate(Routes.boardThreads(boardId))
                    },
                    onNewBoard = { navController.navigate(Routes.CreateBoard) }
                )
            }

            composable(Routes.CreateBoard) {
                CreateBoardScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { boardId ->
                        navController.navigate(Routes.boardThreads(boardId)) {
                            popUpTo(Routes.CreateBoard) { inclusive = true }
                        }
                    }
                )
            }

            composable(
                route = Routes.BoardThreads,
                arguments = listOf(
                    navArgument(Routes.BoardIdArg) {
                        type = NavType.StringType
                    }
                )
            ) { entry ->
                val boardId = entry.arguments?.getString(Routes.BoardIdArg).orEmpty()

                BoardThreadsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenThread = { threadId ->
                        navController.navigate(Routes.threadDetail(boardId, threadId))
                    },
                    onNewThread = {
                        navController.navigate(Routes.createThread(boardId))
                    }
                )
            }

            composable(
                route = Routes.CreateThread,
                arguments = listOf(
                    navArgument(Routes.BoardIdArg) {
                        type = NavType.StringType
                    }
                )
            ) { entry ->
                val boardId = entry.arguments?.getString(Routes.BoardIdArg).orEmpty()

                CreateThreadScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { threadId ->
                        navController.navigate(Routes.threadDetail(boardId, threadId)) {
                            popUpTo(Routes.CreateThread) { inclusive = true }
                        }
                    }
                )
            }

            composable(Routes.CreateEvent) {
                CreateEventScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.EditEvent,
                arguments = listOf(
                    navArgument(Routes.EventIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                CreateEventScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(Routes.CreateNotice) {
                CreateNoticeScreen(
                    onBack = { navController.popBackStack() },
                    onPublished = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.EventDetail,
                arguments = listOf(
                    navArgument(Routes.EventIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                EventDetailScreen(
                    onBack = { navController.popBackStack() },
                    onEdit = { eventId ->
                        navController.navigate(Routes.editEvent(eventId))
                    },
                    onOpenTicket = { eventId ->
                        navController.navigate(Routes.eventTicket(eventId))
                    },
                    onOpenScanner = { eventId ->
                        navController.navigate(Routes.eventScanner(eventId))
                    }
                )
            }

            composable(
                route = Routes.EventTicket,
                arguments = listOf(
                    navArgument(Routes.EventIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                TicketScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.EventScanner,
                arguments = listOf(
                    navArgument(Routes.EventIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                QrScannerScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.EventReport,
                arguments = listOf(
                    navArgument(Routes.EventIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                EventReportScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.UploadResource) {
                UploadResourceScreen(
                    onBack = { navController.popBackStack() },
                    onUploaded = { navController.popBackStack() }
                )
            }

            composable(Routes.MyResources) {
                MyResourcesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenResource = { resourceId ->
                        navController.navigate(Routes.resourceDetail(resourceId))
                    }
                )
            }

            composable(Routes.Bookmarks) {
                MyResourcesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenResource = { resourceId ->
                        navController.navigate(Routes.resourceDetail(resourceId))
                    },
                    startOnBookmarks = true
                )
            }

            composable(Routes.AskDoubt) {
                AskDoubtScreen(
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }

            composable(Routes.MyDoubts) {
                MyDoubtsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenDoubt = { doubtId ->
                        navController.navigate(Routes.doubtDetail(doubtId))
                    }
                )
            }

            composable(Routes.MyAnswers) {
                MyDoubtsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenDoubt = { doubtId ->
                        navController.navigate(Routes.doubtDetail(doubtId))
                    },
                    startOnAnswers = true
                )
            }

            composable(
                route = Routes.DoubtDetail,
                arguments = listOf(
                    navArgument(Routes.DoubtIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                DoubtDetailScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.TutorProfile) {
                TutorProfileScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(Routes.MyTutoring) {
                MyTutoringScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.TutorDetail,
                arguments = listOf(
                    navArgument(Routes.TutorUidArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                TutorDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenChat = { chatId ->
                        navController.navigate(Routes.chatThread(chatId))
                    }
                )
            }

            composable(
                route = Routes.ResourceDetail,
                arguments = listOf(
                    navArgument(Routes.ResourceIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                ResourceDetailScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.ThreadDetail,
                arguments = listOf(
                    navArgument(Routes.BoardIdArg) {
                        type = NavType.StringType
                    },
                    navArgument(Routes.ThreadIdArg) {
                        type = NavType.StringType
                    }
                )
            ) {
                ThreadDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenProfile = { uid ->
                        navController.navigate(Routes.publicProfile(uid))
                    }
                )
            }
        }
    }
}
