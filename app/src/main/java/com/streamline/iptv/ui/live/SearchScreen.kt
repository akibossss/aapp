package com.streamline.iptv.ui.live

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.streamline.iptv.ui.components.dpadExit
import com.streamline.iptv.ui.playlists.PlaylistViewModel
import com.streamline.iptv.ui.t

@Composable
fun SearchScreen(vm: PlaylistViewModel, openSeries: () -> Unit) {
    val results = remember(vm.query, vm.channels) {
        if (vm.query.isBlank()) emptyList()
        else vm.channels.filter { it.name.contains(vm.query.trim(), ignoreCase = true) }.take(200)
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(vm.query, { vm.query = it }, Modifier.fillMaxWidth().dpadExit(), singleLine = true,
            label = { Text(t("Search channels, movies and series", "Pretraga kanala, filmova i serija")) })
        if (vm.query.isNotBlank() && results.isEmpty()) Text(t("No results.", "Nema rezultata."))
        LazyColumn {
            items(results) {
                ChannelRow(vm, it, it.name) {
                    if (it.url.isEmpty()) { vm.openSeries(it); openSeries() } else vm.play(results, it)
                }
            }
        }
    }
}
