package com.streamline.iptv.ui.navigation

import com.streamline.iptv.ui.components.MovieIcon
import com.streamline.iptv.ui.components.SeriesIcon
import com.streamline.iptv.ui.t
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

enum class Destination(val route: String, val label: String, val sr: String, val icon: ImageVector, val topLevel: Boolean = true) {
    Home("home", "Home", "Početna", Icons.Filled.Home),
    Live("live", "Live TV", "TV uživo", Icons.Filled.PlayArrow),
    Movies("movies", "Movies", "Filmovi", MovieIcon),
    Series("series", "Series", "Serije", SeriesIcon),
    Favorites("favorites", "Favorites", "Omiljeni", Icons.Filled.Favorite),
    Settings("settings", "Settings", "Podešavanja", Icons.Filled.Settings, topLevel = false),
    Search("search", "Search", "Pretraga", Icons.Filled.Search, topLevel = false);

    val title get() = t(label, sr)
}
