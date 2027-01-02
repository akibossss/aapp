package com.streamline.iptv.ui.navigation

import com.streamline.iptv.ui.t
import com.streamline.iptv.ui.live.SearchScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.*
import com.streamline.iptv.data.Kind
import com.streamline.iptv.ui.components.focusHighlight
import com.streamline.iptv.ui.home.HomeScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamline.iptv.playback.PlayerScreen
import com.streamline.iptv.ui.live.LiveScreen
import com.streamline.iptv.ui.playlists.PlaylistViewModel
import com.streamline.iptv.ui.playlists.SettingsScreen

@Composable
fun StreamlineApp(isTv: Boolean) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val useRail = isTv || LocalConfiguration.current.screenWidthDp >= 600
    val tabs = Destination.entries.filter { it.topLevel }
    val open: (Destination) -> Unit = { target ->
        nav.navigate(target.route) {
            popUpTo(Destination.Home.route)
            launchSingleTop = true
        }
    }

    val vm: PlaylistViewModel = viewModel()
    vm.playing?.let { channel ->
        PlayerScreen(channel, vm, isTv)
        return
    }

    Scaffold(
        topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (route == Destination.Home.route) PlaylistMenu(vm) { open(Destination.Settings) }
                    else Text("LA-TV", style = MaterialTheme.typography.titleLarge)
                }
                listOf(Destination.Search, Destination.Settings).forEach {
                    IconButton({ open(it) }, Modifier.focusHighlight(RoundedCornerShape(50))) { Icon(it.icon, it.title) }
                }
            }
        },
        bottomBar = {
            if (!useRail) NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = { open(tab) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.title) },
                    )
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (useRail) SideRail(isTv, tabs, route, open)
            NavHost(nav, startDestination = Destination.Home.route, modifier = Modifier.weight(1f)) {
                Destination.entries.forEach { destination ->
                    composable(destination.route) {
                        when (destination) {
                            Destination.Home -> HomeScreen(isTv, vm, open)
                            Destination.Live -> LiveScreen(vm, Kind.LIVE)
                            Destination.Movies -> LiveScreen(vm, Kind.MOVIE)
                            Destination.Series -> LiveScreen(vm, Kind.SERIES)
                            Destination.Settings -> SettingsScreen(vm) { open(Destination.Live) }
                            Destination.Favorites -> LiveScreen(vm, null)
                            Destination.Search -> SearchScreen(vm) { open(Destination.Series) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideRail(isTv: Boolean, tabs: List<Destination>, route: String?, open: (Destination) -> Unit) {
    val focus = remember { FocusRequester() }
    val current = tabs.firstOrNull { it.route == route } ?: Destination.Home
    // Keeps the remote's focus from being lost when the screen changes.
    if (isTv) LaunchedEffect(route) { if (route != null) focus.requestFocus() }

    Column(
        Modifier.fillMaxHeight().width(if (isTv) 208.dp else 160.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 27.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        tabs.forEach { tab ->
            val shape = RoundedCornerShape(12.dp)
            val selected = tab == current
            Row(
                Modifier.fillMaxWidth()
                    .then(if (tab == current) Modifier.focusRequester(focus) else Modifier)
                    .focusHighlight(shape)
                    .clip(shape)
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(selected = selected, onClick = { open(tab) })
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(tab.icon, contentDescription = null)
                Text(tab.title)
            }
        }
    }
}


@Composable
private fun PlaylistMenu(vm: PlaylistViewModel, manage: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    OutlinedButton({ expanded = true }, Modifier.focusHighlight(RoundedCornerShape(50))) {
        Text(vm.selected?.name ?: t("Playlists", "Liste"), maxLines = 1)
        Text("  ▾")
    }
    DropdownMenu(expanded, { expanded = false }) {
        vm.playlists.forEach { p ->
            DropdownMenuItem(
                text = { Text(if (vm.selected?.id == p.id) "✓ ${p.name}" else p.name) },
                onClick = { expanded = false; vm.select(p) },
            )
        }
        DropdownMenuItem(text = { Text(t("Manage playlists", "Upravljaj listama")) }, onClick = { expanded = false; manage() })
    }
}
