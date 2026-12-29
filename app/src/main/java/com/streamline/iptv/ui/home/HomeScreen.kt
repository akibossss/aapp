package com.streamline.iptv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamline.iptv.data.Kind
import com.streamline.iptv.ui.components.focusHighlight
import com.streamline.iptv.ui.navigation.Destination
import com.streamline.iptv.ui.playlists.PlaylistViewModel

private val tiles = listOf(
    Destination.Live to listOf(Color(0xFFFF8A3D), Color(0xFFC2255C)),
    Destination.Movies to listOf(Color(0xFF4C6EF5), Color(0xFF6D28D9)),
    Destination.Series to listOf(Color(0xFF0CA678), Color(0xFF0B5F8A)),
    Destination.Favorites to listOf(Color(0xFFE64980), Color(0xFF862E9C)),
)

@Composable
fun HomeScreen(isTv: Boolean, vm: PlaylistViewModel, onOpen: (Destination) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (isTv) 220.dp else 150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = if (isTv) PaddingValues(48.dp, 27.dp) else PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "LA-TV",
                Modifier.fillMaxWidth().padding(vertical = 20.dp),
                textAlign = TextAlign.Center,
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(Color(0xFF4DABF7), Color(0xFFB197FC))),
                    fontSize = 52.sp, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic, letterSpacing = 6.sp,
                ),
            )
        }
        items(tiles) { (destination, colors) ->
            val shape = RoundedCornerShape(24.dp)
            val count = when (destination) {
                Destination.Live -> vm.channels.count { it.kind == Kind.LIVE }
                Destination.Movies -> vm.channels.count { it.kind == Kind.MOVIE }
                Destination.Series -> vm.channels.count { it.kind == Kind.SERIES }
                else -> vm.channels.count { vm.isFavorite(it) }
            }
            Column(
                Modifier.height(160.dp)
                    .focusHighlight(shape)
                    .clip(shape)
                    .background(Brush.linearGradient(colors))
                    .clickable { onOpen(destination) }
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Icon(destination.icon, contentDescription = null, modifier = Modifier.size(40.dp), tint = Color.White)
                Column {
                    Text(destination.title, style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(count.toString(), color = Color.White.copy(alpha = 0.8f))
                }
            }
        }
    }
}
