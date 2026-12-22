package com.campussync.app.feature.feed

import com.campussync.app.core.sharing.SharedContent
import com.campussync.app.core.sharing.ShareSheet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.R
import com.campussync.app.core.ui.components.ReportDialog
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.Post
import com.campussync.app.feature.safety.UrgentCampusAlertBanner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    onCreatePost: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    onAddStory: () -> Unit,
    onOpenStories: (String) -> Unit,
    onOpenChats: () -> Unit,
    onOpenBoards: () -> Unit,
    onOpenCollab: () -> Unit,
    onOpenSafety: () -> Unit,
    onOpenAlumni: () -> Unit,
    onOpenSettings: () -> Unit,
    activeSosCount: Int = 0,
    modifier: Modifier = Modifier,
    viewModel: FeedViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var shareTarget by remember { mutableStateOf<SharedContent?>(null) }
    var likesPostId by remember { mutableStateOf<String?>(null) }
    var reportTarget by remember { mutableStateOf<Post?>(null) }
    var hasLoadedOnce by remember { mutableStateOf(false) }

    // Refresh when the student returns from the composer so a new post appears.
    LifecycleResumeEffect(Unit) {
        if (hasLoadedOnce) {
            viewModel.refresh()
        } else {
            hasLoadedOnce = true
        }
        onPauseOrDispose { }
    }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    shareTarget?.let { ShareSheet(it, onDismiss = { shareTarget = null }) }
    likesPostId?.let { PostLikesSheet(it, onDismiss = { likesPostId = null }, onOpenProfile = onOpenProfile, onLikeRemoved = viewModel::onLikeRemoved) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreatePost) {
                Icon(Icons.Outlined.Add, contentDescription = "Create post")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(
                title = "Campus feed",
                actions = {
                    IconButton(onClick = onOpenBoards) {
                        Icon(
                            imageVector = Icons.Outlined.Forum,
                            contentDescription = "Message boards"
                        )
                    }

                    IconButton(onClick = onOpenChats) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Chat,
                            contentDescription = "Messages"
                        )
                    }

                    // Collab lives here so the feed header stays to three buttons.
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More"
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(text = "Collab") },
                                onClick = {
                                    menuOpen = false
                                    onOpenCollab()
                                }
                            )

                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (activeSosCount > 0) {
                                            "Safety • $activeSosCount active SOS"
                                        } else {
                                            "Safety"
                                        }
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onOpenSafety()
                                }
                            )

                            DropdownMenuItem(
                                text = { Text(text = "Alumni") },
                                onClick = {
                                    menuOpen = false
                                    onOpenAlumni()
                                }
                            )

                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.settings_title)) },
                                onClick = {
                                    menuOpen = false
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }
            )

            var search by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
            androidx.compose.material3.OutlinedTextField(
                value = search, onValueChange = { search = it }, singleLine = true,
                label = { Text("Search people or posts") },
                trailingIcon = if (search.isEmpty()) null else ({ androidx.compose.material3.TextButton(onClick = { search = "" }) { Text("Clear") } }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            )
            if (search.isNotBlank()) {
                CampusSearch(search.trim(), viewModel, onOpenProfile, onOpenPost)
            } else when (val feedState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading your college feed..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = feedState.message,
                    onRetry = viewModel::refresh
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "No posts from your college yet."
                )

                is UiState.Success -> {
                    val content = feedState.data

                    PullToRefreshBox(
                        isRefreshing = content.isRefreshing,
                        onRefresh = viewModel::refresh,
                        modifier = Modifier.weight(1f)
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 80.dp)
                        ) {
                            item(key = "urgent-campus-alert") {
                                UrgentCampusAlertBanner(onOpenSafety = onOpenSafety)
                            }

                            item(key = "stories") {
                                StoryBar(
                                    groups = content.storyGroups,
                                    currentUid = content.currentProfile?.uid.orEmpty(),
                                    currentName = content.currentProfile?.name.orEmpty(),
                                    currentAvatarUrl = content.currentProfile?.avatarUrl.orEmpty(),
                                    onAddStory = onAddStory,
                                    onOpenStories = onOpenStories
                                )
                            }

                            if (content.posts.isEmpty()) {
                                item(key = "empty") {
                                    EmptyView(
                                        modifier = Modifier.height(220.dp),
                                        message = "Nothing here yet. Start the conversation with your first post."
                                    )
                                }
                            }

                            items(content.posts, key = { it.id }) { post ->
                                PostCard(
                                    post = post,
                                    currentUid = content.currentProfile?.uid.orEmpty(),
                                    onOpen = { onOpenPost(post.id) },
                                    onAuthorClick = { onOpenProfile(post.authorId) },
                                    onLike = { viewModel.likePost(post) },
                                    onShowLikes = { likesPostId = post.id },
                                    onComment = { onOpenPost(post.id) },
                                    onShare = { shareTarget = SharedContent.from(post) },
                                    onDelete = { viewModel.deletePost(post.id) },
                                    onBlock = {
                                        viewModel.blockUser(
                                            targetUid = post.authorId,
                                            name = post.authorName
                                        )
                                    },
                                    onReport = { reportTarget = post },
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }

                            if (content.hasMore) {
                                item(key = "load-more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (content.isLoadingMore) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            OutlinedButton(onClick = viewModel::loadMore) {
                                                Text(text = "Load more")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = reportTarget
    if (target != null) {
        ReportDialog(
            title = "Report post",
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                viewModel.reportPost(target, reason, details)
                reportTarget = null
            }
        )
    }
}
