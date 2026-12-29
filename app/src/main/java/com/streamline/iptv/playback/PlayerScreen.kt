package com.streamline.iptv.playback

import android.app.Activity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.media3.exoplayer.DefaultLoadControl
import com.streamline.iptv.ui.t
import com.streamline.iptv.data.Kind
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.key.*
import com.streamline.iptv.ui.playlists.PlaylistViewModel
import kotlin.math.abs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.streamline.iptv.data.Channel

@Composable
fun PlayerScreen(channel: Channel, vm: PlaylistViewModel) {
    var controls by remember { mutableStateOf(false) }
    val step by rememberUpdatedState<(Int) -> Unit> { vm.step(it) }
    val guide by produceState<List<Pair<Long, String>>?>(null, channel) { value = null; value = vm.schedule(channel) }
    val live = channel.kind == Kind.LIVE
    var expanded by remember { mutableStateOf(false) }
    val full = expanded || !live
    val context = LocalContext.current
    var failed by remember(channel) { mutableStateOf<String?>(null) }
    val player = remember(channel) {
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .setLoadControl(DefaultLoadControl.Builder().apply {
                when (vm.buffer) {
                    0 -> setBufferDurationsMs(15_000, 30_000, 1_000, 2_000)
                    2 -> setBufferDurationsMs(60_000, 120_000, 5_000, 10_000)
                }
            }.build())
            .build().apply {
                if (vm.dataSaver) trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setMaxVideoSize(854, 480).setMaxVideoBitrate(1_500_000).build()
                setMediaItem(MediaItem.fromUri(channel.url))
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = error.errorCodeName }
        }
        player.addListener(listener)
        onDispose { player.release() }
    }
    LifecycleStartEffect(player) {
        player.prepare()
        player.play()
        onStopOrDispose { player.stop() }
    }
    BackHandler { if (expanded) expanded = false else vm.stop() }

    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(full) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (full) {
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).then(if (full) Modifier else Modifier.safeDrawingPadding()).onPreviewKeyEvent {
        val delta = when (it.key) {
            Key.ChannelUp, Key.MediaNext -> 1
            Key.ChannelDown, Key.MediaPrevious -> -1
            Key.DirectionUp -> if (controls || !full) 0 else 1
            Key.DirectionDown -> if (controls || !full) 0 else -1
            else -> 0
        }
        if (delta != 0 && it.type == KeyEventType.KeyDown) step(delta)
        delta != 0
    }) {
        val landscape = maxWidth > maxHeight
        val videoSize = when {
            full -> Modifier.fillMaxSize()
            landscape -> Modifier.fillMaxWidth(0.55f).fillMaxHeight().align(Alignment.CenterStart)
            else -> Modifier.fillMaxWidth().fillMaxHeight(0.45f).align(Alignment.TopCenter)
        }
        if (!full) {
            val panel = if (landscape) Modifier.fillMaxWidth(0.45f).fillMaxHeight().align(Alignment.CenterEnd)
                else Modifier.fillMaxWidth().fillMaxHeight(0.55f).align(Alignment.BottomCenter)
            GuidePanel(channel.name, guide, panel)
        }
        Box(videoSize) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    keepScreenOn = true
                    setShowSubtitleButton(true)
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { controls = it == View.VISIBLE })
                    val swipes = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
                        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                            val dx = e2.x - (e1?.x ?: e2.x)
                            if (abs(dx) > 150 && abs(velocityX) > abs(velocityY)) step(if (dx < 0) 1 else -1)
                            return false
                        }
                    })
                    setOnTouchListener { _, event -> swipes.onTouchEvent(event); false }
                    post { requestFocus() }
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize(),
        )
        if (controls) Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0x99000000)).safeDrawingPadding().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button({ step(-1) }) { Text(t("‹ Prev", "‹ Prethodni")) }
                Text(channel.name, Modifier.weight(1f).padding(horizontal = 8.dp), color = Color.White)
                Button({ step(1) }) { Text(t("Next ›", "Sledeći ›")) }
            }
        }
        if (controls && channel.kind != Kind.SERIES) FilledTonalIconButton(
            { vm.toggleFavorite(channel) },
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 8.dp, bottom = 56.dp).size(48.dp),
        ) {
            Icon(if (vm.isFavorite(channel)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = t("Favorite", "Omiljeni"), tint = Color(0xFFFF4D6D))
        }
        if (controls && live) Button(
            { expanded = !expanded },
            Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 8.dp, bottom = 56.dp),
        ) { Text(if (expanded) t("Exit full screen", "Izađi iz punog ekrana") else t("⛶ Full screen", "⛶ Cijeli ekran")) }
        failed?.let {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t("Can’t play this channel ($it)", "Kanal ne može da se pusti ($it)"), color = Color.White)
                Button({ failed = null; player.prepare() }) { Text(t("Try again", "Pokušaj ponovo")) }
            }
        }
    }
}
}

@Composable
private fun GuidePanel(name: String, guide: List<Pair<Long, String>>?, modifier: Modifier) {
    val now = System.currentTimeMillis() / 1000
    val current = guide?.indexOfLast { it.first <= now } ?: -1
    val rows = guide?.drop(maxOf(current, 0)).orEmpty()
    val time = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    LazyColumn(modifier.background(Color(0xFF121A2D)).padding(horizontal = 16.dp)) {
        item { Text(name, Modifier.padding(vertical = 12.dp), color = Color(0xFFFFB547), fontSize = 20.sp) }
        if (guide == null) item { CircularProgressIndicator() }
        else if (rows.isEmpty()) item { Text(t("No programme information.", "Nema podataka o programu."), color = Color.White) }
        itemsIndexed(rows) { index, row ->
            val playingNow = index == 0 && current >= 0
            Text(
                "${time.format(Date(row.first * 1000))}   ${row.second}",
                Modifier.fillMaxWidth().focusable().padding(vertical = 8.dp),
                color = if (playingNow) Color(0xFFFFB547) else Color.White,
            )
        }
    }
}
