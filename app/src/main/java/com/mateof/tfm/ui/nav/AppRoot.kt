package com.mateof.tfm.ui.nav

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.playback.BookKeys
import com.mateof.tfm.ui.components.MiniPlayer
import com.mateof.tfm.ui.screens.audiobooks.AudiobookDetailScreen
import com.mateof.tfm.ui.screens.audiobooks.AudiobookPlayerScreen
import com.mateof.tfm.ui.screens.audiobooks.AudiobooksScreen
import com.mateof.tfm.ui.screens.channels.ChannelsScreen
import com.mateof.tfm.ui.screens.files.FilesScreen
import com.mateof.tfm.ui.screens.gate.GateScreen
import com.mateof.tfm.ui.screens.image.ImageViewerScreen
import com.mateof.tfm.ui.screens.library.LibraryItemScreen
import com.mateof.tfm.ui.screens.library.LibraryScreen
import com.mateof.tfm.ui.screens.local.LocalScreen
import com.mateof.tfm.ui.screens.login.LoginScreen
import com.mateof.tfm.ui.screens.chat.ChatScreen
import com.mateof.tfm.ui.screens.music.MusicScreen
import com.mateof.tfm.ui.screens.player.PlayerScreen
import com.mateof.tfm.ui.screens.playlists.PlaylistDetailScreen
import com.mateof.tfm.ui.screens.search.SearchScreen
import com.mateof.tfm.ui.screens.settings.SettingsScreen
import com.mateof.tfm.ui.screens.setup.SetupScreen
import com.mateof.tfm.ui.screens.transfers.TransfersScreen
import com.mateof.tfm.ui.screens.video.VideoPlayerScreen

object Routes {
    const val GATE = "gate"
    /** "¿Quién está viendo?". */
    const val PROFILES = "profiles"
    const val SETUP = "setup"
    const val LOGIN = "login"
    const val CHANNELS = "channels"
    const val LOCAL = "local"
    const val LIBRARY = "library"
    const val MUSIC = "music"
    const val TRANSFERS = "transfers"
    const val SETTINGS = "settings"
    const val PLAYER = "player"
    const val SEARCH = "search"
    const val LIBRARY_REVIEW = "library/review"
    const val SYSTEM = "system"
    const val SHARE = "share"
    const val AUDIOBOOKS = "audiobooks"
    const val AUDIOBOOK_PLAYER = "audiobook/player"

    fun audiobook(id: String) = "audiobook/item/${Uri.encode(id)}"

    fun files(channelId: String, name: String, path: String = "/", collectionId: String? = null) =
        "files/$channelId?name=${Uri.encode(name)}&path=${Uri.encode(path)}&collection=${Uri.encode(collectionId ?: "")}"

    /**
     * The chat of a channel, optionally opened at [messageId]. A group with
     * topics opens on its topic list unless [topicId] or [messageId] is given;
     * [forum] says whether it is one (null: unknown, the chat asks the server)
     * and false also opens the whole group.
     */
    fun chat(
        channelId: String,
        name: String,
        messageId: Long? = null,
        topicId: Int? = null,
        topicTitle: String? = null,
        forum: Boolean? = null
    ) = "chat/$channelId?name=${Uri.encode(name)}&message=${messageId ?: ""}" +
        "&topic=${topicId ?: ""}&topicTitle=${Uri.encode(topicTitle ?: "")}&forum=${forum ?: ""}"

    fun playlist(id: String) = "playlist/$id"

    fun libraryItem(id: String) = "library/item/$id"

    fun librarySaga(id: String) = "library/saga/${Uri.encode(id)}"

    /** [channelId] and [fileId] make the player save and restore the watch position. */
    fun video(url: String, title: String, channelId: String? = null, fileId: String? = null) =
        "video?url=${Uri.encode(url)}&title=${Uri.encode(title)}" +
            "&channelId=${Uri.encode(channelId ?: "")}&fileId=${Uri.encode(fileId ?: "")}"

    fun image(url: String, title: String) =
        "image?url=${Uri.encode(url)}&title=${Uri.encode(title)}"
}

private data class TabItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

private val TABS = listOf(
    TabItem(Routes.CHANNELS, "Canales", Icons.Outlined.Folder, Icons.Filled.Folder),
    TabItem(Routes.LOCAL, "Local", Icons.Outlined.Storage, Icons.Filled.Storage),
    TabItem(Routes.LIBRARY, "Biblioteca", Icons.Outlined.Movie, Icons.Filled.Movie),
    TabItem(Routes.MUSIC, "Música", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic),
    TabItem(Routes.AUDIOBOOKS, "Libros", Icons.Outlined.AutoStories, Icons.Filled.AutoStories),
    TabItem(Routes.TRANSFERS, "Transfers", Icons.Outlined.SwapVert, Icons.Filled.SwapVert)
)

private val TAB_ROUTES = TABS.map { it.route }.toSet()

private fun NavBackStackEntry.isTab() = destination.route in TAB_ROUTES

private fun NavBackStackEntry.isSheet() =
    destination.route == Routes.PLAYER || destination.route == Routes.AUDIOBOOK_PLAYER

// Tabs cross-fade; pushed screens slide in from the side; the player rises from the bottom.
private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition = when {
    targetState.isSheet() -> slideInVertically(tween(380)) { it } + fadeIn(tween(250))
    targetState.isTab() && initialState.isTab() -> fadeIn(tween(220, delayMillis = 60)) + scaleIn(tween(280), initialScale = 0.97f)
    else -> slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(260))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition = when {
    targetState.isSheet() -> fadeOut(tween(300))
    targetState.isTab() && initialState.isTab() -> fadeOut(tween(120))
    else -> slideOutHorizontally(tween(320)) { -it / 8 } + fadeOut(tween(200))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition = when {
    initialState.isSheet() -> fadeIn(tween(250))
    else -> slideInHorizontally(tween(320)) { -it / 8 } + fadeIn(tween(260))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition = when {
    initialState.isSheet() -> slideOutVertically(tween(320)) { it } + fadeOut(tween(250))
    else -> slideOutHorizontally(tween(300)) { it / 5 } + fadeOut(tween(200))
}

@Composable
fun AppRoot(vm: AppRootViewModel = hiltViewModel()) {
    val navController = rememberNavController()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val controller by vm.controller.collectAsStateWithLifecycle()
    val loggedIn by vm.telegramLoggedIn.collectAsStateWithLifecycle()
    val features by vm.features.collectAsStateWithLifecycle()
    // Sections the server cannot back stay out of the navigation.
    val user = com.mateof.tfm.ui.LocalSessionUser.current
    val tabs = TABS.filter { it.route != Routes.AUDIOBOOKS || Feature.AUDIOBOOKS in features }
        // A user only has the library and the channels it was given
        .filter { user.isAdmin || (it.route == Routes.LIBRARY && user.library) || (it.route == Routes.CHANNELS && user.hasChannels) }
    val snackbar = remember { SnackbarHostState() }

    // Tablets and unfolded foldables get a side rail instead of the bottom bar.
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val isTopLevel = currentRoute in TAB_ROUTES
    // The mini player follows the user everywhere except the full-screen
    // players and the setup/login flow.
    val showMiniPlayer = nowPlaying.hasMedia &&
        currentRoute != null &&
        currentRoute != Routes.PLAYER && currentRoute != Routes.AUDIOBOOK_PLAYER &&
        currentRoute != Routes.GATE && currentRoute != Routes.SETUP && currentRoute != Routes.LOGIN &&
        currentRoute != Routes.PROFILES &&
        !currentRoute.startsWith("video") &&
        !currentRoute.startsWith("image")

    LaunchedEffect(Unit) { vm.onAppVisible() }
    // Shared files and shortcuts wait until the app is past the gate/setup.
    val shared by IntentRouter.shared.collectAsStateWithLifecycle()
    val externalRoute by IntentRouter.route.collectAsStateWithLifecycle()
    val pastSetup = currentRoute != null && currentRoute != Routes.GATE && currentRoute != Routes.SETUP && currentRoute != Routes.LOGIN &&
        currentRoute != Routes.PROFILES
    LaunchedEffect(shared, externalRoute, pastSetup) {
        if (!pastSetup) return@LaunchedEffect
        if (shared.isNotEmpty()) navController.navigate(Routes.SHARE) { launchSingleTop = true }
        else IntentRouter.consumeRoute()?.let { r ->
            navController.navigate(r) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
            }
        }
    }
    LaunchedEffect(Unit) {
        vm.notifications.collect { n ->
            val text = listOfNotNull(n.title?.takeIf { it.isNotBlank() }, n.message).joinToString(": ")
            snackbar.showSnackbar(text, duration = SnackbarDuration.Short)
        }
    }
    LaunchedEffect(Unit) {
        vm.playerNotices.collect { snackbar.showSnackbar(it, duration = SnackbarDuration.Short) }
    }
    LaunchedEffect(loggedIn) {
        if (loggedIn == false && user.isAdmin && currentRoute != Routes.LOGIN && currentRoute != Routes.SETUP) {
            val result = snackbar.showSnackbar(
                "El servidor ha perdido la sesión de Telegram",
                actionLabel = "Iniciar sesión",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) navController.navigate(Routes.LOGIN)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                AnimatedVisibility(
                    visible = showMiniPlayer,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    androidx.compose.foundation.layout.Box(
                        if (isTopLevel) Modifier else Modifier.navigationBarsPadding()
                    ) {
                    MiniPlayer(
                        nowPlaying = nowPlaying,
                        player = controller,
                        onToggle = vm::togglePlayPause,
                        onNext = vm::next,
                        onPrevious = vm::previous,
                        onOpen = {
                            val book = BookKeys.bookId(nowPlaying.mediaId) != null
                            navController.navigate(if (book) Routes.AUDIOBOOK_PLAYER else Routes.PLAYER)
                        },
                        onClose = vm::stopPlayback
                    )
                    }
                }
                AnimatedVisibility(
                    visible = isTopLevel && !wide,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            val active = summary?.isWorking == true && tab.route == Routes.TRANSFERS
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    BadgedBox(badge = {
                                        if (active) {
                                            val count = (summary?.activeDownloads ?: 0) +
                                                (summary?.activeUploads ?: 0)
                                            Badge { Text(count.toString()) }
                                        }
                                    }) {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.icon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        androidx.compose.foundation.layout.Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
        AnimatedVisibility(visible = wide && isTopLevel) {
            androidx.compose.material3.NavigationRail(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                header = { androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 8.dp)) }
            ) {
                tabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val active = summary?.isWorking == true && tab.route == Routes.TRANSFERS
                    androidx.compose.material3.NavigationRailItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            BadgedBox(badge = {
                                if (active) Badge { Text(((summary?.activeDownloads ?: 0) + (summary?.activeUploads ?: 0)).toString()) }
                            }) { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = tab.label) }
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
        NavHost(
            navController = navController,
            startDestination = Routes.GATE,
            modifier = Modifier.weight(1f),
            enterTransition = { enter() },
            exitTransition = { exit() },
            popEnterTransition = { popEnter() },
            popExitTransition = { popExit() }
        ) {
            composable(Routes.GATE) { GateScreen(navController) }
            composable(Routes.PROFILES) { com.mateof.tfm.ui.screens.profiles.ProfilesScreen(navController) }
            composable(Routes.SETUP) { SetupScreen(navController) }
            composable(Routes.LOGIN) { LoginScreen(navController) }
            composable(Routes.CHANNELS) { ChannelsScreen(navController) }
            composable(Routes.LOCAL) { LocalScreen(navController) }
            composable(Routes.LIBRARY) { LibraryScreen(navController) }
            composable(Routes.MUSIC) { MusicScreen(navController) }
            composable(Routes.TRANSFERS) { TransfersScreen(navController) }
            composable(Routes.SETTINGS) { SettingsScreen(navController) }
            composable(Routes.PLAYER) { PlayerScreen(navController) }
            composable(Routes.AUDIOBOOKS) { AudiobooksScreen(navController) }
            composable("audiobook/item/{id}") { AudiobookDetailScreen(navController) }
            composable(Routes.AUDIOBOOK_PLAYER) { AudiobookPlayerScreen(navController) }
            composable(Routes.SEARCH) { SearchScreen(navController) }
            composable("files/{channelId}?name={name}&path={path}&collection={collection}") { FilesScreen(navController) }
            composable("chat/{channelId}?name={name}&message={message}&topic={topic}&topicTitle={topicTitle}&forum={forum}") {
                ChatScreen(navController)
            }
            composable("playlist/{id}") { PlaylistDetailScreen(navController) }
            composable(Routes.SHARE) { com.mateof.tfm.ui.screens.share.ShareTargetScreen(navController) }
            composable(Routes.SYSTEM) { com.mateof.tfm.ui.screens.system.SystemScreen(navController) }
            composable(Routes.LIBRARY_REVIEW) { com.mateof.tfm.ui.screens.library.LibraryReviewScreen(navController) }
            composable("library/item/{id}") { LibraryItemScreen(navController) }
            composable("library/saga/{id}") { com.mateof.tfm.ui.screens.library.LibrarySagaScreen(navController) }
            composable("video?url={url}&title={title}&channelId={channelId}&fileId={fileId}") {
                VideoPlayerScreen(navController)
            }
            composable("image?url={url}&title={title}") { ImageViewerScreen(navController) }
        }
        }
    }
}

fun NavHostController.navigateToMain() {
    navigate(Routes.CHANNELS) {
        popUpTo(0) { inclusive = true }
    }
}
