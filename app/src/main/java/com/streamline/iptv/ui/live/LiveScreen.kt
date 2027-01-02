package com.streamline.iptv.ui.live

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import com.streamline.iptv.ui.t
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.streamline.iptv.data.Channel
import com.streamline.iptv.data.Kind
import com.streamline.iptv.ui.components.focusHighlight
import com.streamline.iptv.ui.playlists.PlaylistViewModel

@Composable
fun LiveScreen(vm: PlaylistViewModel, kind: Kind?) {
    val all = remember(vm.channels, kind, vm.favorites) { vm.channels.filter { if (kind == null) vm.isFavorite(it) else it.kind == kind } }
    val groups = remember(all) { all.map { it.group }.distinct() }
    val group = vm.groups[kind]
    val visible = remember(all, group) { all.filter { group == null || it.group == group } }
    val state = vm.listStates.getValue(kind)

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val series = vm.series
        when {
            vm.loading -> CircularProgressIndicator()
            vm.selected == null -> Text(t("Add a playlist in Settings.", "Dodajte listu u Podešavanjima."))
            vm.error != null -> {
                Text(vm.error!!)
                Button({ vm.selected?.let(vm::select) }, Modifier.focusHighlight(RoundedCornerShape(50))) { Text(t("Try again", "Pokušaj ponovo")) }
            }
            kind == Kind.SERIES && series != null -> {
                BackHandler { vm.openSeries(null) }
                TextButton({ vm.openSeries(null) }, Modifier.focusHighlight(RoundedCornerShape(50))) { Text("‹ ${series.name}") }
                val episodes = vm.episodes
                if (episodes == null) CircularProgressIndicator()
                else if (episodes.isEmpty()) Text(t("No episodes could be loaded.", "Epizode nisu učitane."))
                else LazyColumn {
                    items(episodes) { ChannelRow(vm, it, "${it.group.replace("Season", t("Season", "Sezona"))} · ${it.name}") { vm.play(episodes, it) } }
                }
            }
            all.isEmpty() -> Text(t("Nothing here in this playlist.", "Ovde nema ničega."))
            else -> {
                fun choose(name: String?) {
                    if (name == null) vm.groups.remove(kind) else vm.groups[kind] = name
                    state.requestScrollToItem(0)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(group == null, { choose(null) }, { Text(t("All", "Sve")) }, Modifier.focusHighlight(RoundedCornerShape(50))) }
                    items(groups) { FilterChip(group == it, { choose(it) }, { Text(it) }, Modifier.focusHighlight(RoundedCornerShape(50))) }
                }
                LazyColumn(state = state) {
                    items(visible) {
                        // An empty URL means an Xtream series with episodes to load.
                        ChannelRow(vm, it, it.name) { if (it.url.isEmpty()) vm.openSeries(it) else vm.play(visible, it) }
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelRow(vm: PlaylistViewModel, channel: Channel, title: String, onClick: () -> Unit) {
    val now by produceState("", channel, vm.selected) { value = vm.nowPlaying(channel) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
            .focusHighlight(RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AsyncImage(channel.logo.ifEmpty { null }, contentDescription = null, modifier = Modifier.size(48.dp))
        Column {
            Text(title)
            if (now.isNotEmpty()) Text(now, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
