package dev.renomerx.fsx.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.renomerx.fsx.core.ui.theme.FsxColors
import dev.renomerx.fsx.feature.home.HomeScreen
import dev.renomerx.fsx.feature.library.LibraryScreen
import dev.renomerx.fsx.feature.player.FullPlayerScreen
import dev.renomerx.fsx.feature.player.MiniPlayer
import dev.renomerx.fsx.feature.player.PlayerViewModel
import dev.renomerx.fsx.feature.playlists.PlaylistsScreen

private data class NavDest(
    val route         : String,
    val selectedIcon  : ImageVector,
    val unselectedIcon: ImageVector,
    val label         : String,
)

private val DESTINATIONS = listOf(
    NavDest("home",      Icons.Filled.Home,                       Icons.Outlined.Home,                       "Home"),
    NavDest("library",   Icons.Filled.LibraryMusic,               Icons.Outlined.LibraryMusic,               "Library"),
    NavDest("playlists", Icons.AutoMirrored.Filled.PlaylistPlay,  Icons.AutoMirrored.Outlined.PlaylistPlay,  "Playlists"),
)

@Composable
fun FsxApp(modifier: Modifier = Modifier) {
    val navController     = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute      = navBackStackEntry?.destination?.route

    val playerViewModel : PlayerViewModel = hiltViewModel()
    val playerState     by playerViewModel.uiState.collectAsStateWithLifecycle()
    val artworkColors   by playerViewModel.artworkColors.collectAsStateWithLifecycle()

    var showFullPlayer by remember { mutableStateOf(false) }

    DisposableEffect(showFullPlayer) {
        playerViewModel.setVisualizerActive(showFullPlayer)
        onDispose {
            if (showFullPlayer) playerViewModel.setVisualizerActive(false)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier            = Modifier.fillMaxSize(),
            containerColor      = Color(0xFF050505),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                Column {
                    MiniPlayer(
                        uiState     = playerState,
                        onExpand    = { showFullPlayer = true },
                        onPlayPause = playerViewModel::togglePlayPause,
                        onNext      = playerViewModel::skipToNext,
                    )
                    NavigationBar(
                        containerColor = FsxColors.NearBlack,
                        tonalElevation = 0.dp,
                    ) {
                        DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick  = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState    = true
                                    }
                                },
                                icon  = {
                                    Icon(
                                        imageVector        = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label  = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor   = FsxColors.ControlActive,
                                    selectedTextColor   = FsxColors.ControlActive,
                                    unselectedIconColor = FsxColors.ControlInactive,
                                    unselectedTextColor = FsxColors.ControlInactive,
                                    indicatorColor      = FsxColors.ElevatedSurface,
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController    = navController,
                startDestination = "home",
                modifier         = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding),
            ) {
                composable("home") {
                    HomeScreen(
                        playerState      = playerState,
                        artworkColors    = artworkColors,
                        onSongClick      = { songs, index ->
                            playerViewModel.playQueue(songs, index)
                            showFullPlayer = true
                        },
                        onExpandPlayer   = { showFullPlayer = true },
                        onToggleFavorite = { song -> playerViewModel.toggleFavorite(song) },
                    )
                }
                composable("library") {
                    LibraryScreen(
                        onPlaySongs = { songs, index ->
                            playerViewModel.playQueue(songs, index)
                            showFullPlayer = true
                        },
                    )
                }
                composable("playlists") {
                    PlaylistsScreen(
                        onPlaySongs = { songs, index ->
                            playerViewModel.playQueue(songs, index)
                            showFullPlayer = true
                        },
                    )
                }
            }
        }

        // Full player overlay
        AnimatedVisibility(
            visible  = showFullPlayer,
            enter    = slideInVertically(
                initialOffsetY = { it },
                animationSpec  = tween(380),
            ) + fadeIn(tween(300)),
            exit     = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(300),
            ) + fadeOut(tween(250)),
            modifier = Modifier.fillMaxSize(),
        ) {
            FullPlayerScreen(
                uiState          = playerState,
                artworkColors    = artworkColors,
                visualizerState  = playerViewModel.visualizerState,
                onCollapse       = { showFullPlayer = false },
                onPlayPause      = playerViewModel::togglePlayPause,
                onNext           = playerViewModel::skipToNext,
                onPrevious       = playerViewModel::skipToPrevious,
                onSeek           = playerViewModel::seekToFraction,
                onToggleShuffle  = playerViewModel::toggleShuffle,
                onCycleRepeat    = playerViewModel::cycleRepeatMode,
                onToggleFavorite = { playerViewModel.toggleFavorite(playerState.currentSong) },
                modifier         = Modifier.fillMaxSize(),
            )
        }
    }
}