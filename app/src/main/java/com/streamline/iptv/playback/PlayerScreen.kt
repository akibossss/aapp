package com.streamline.iptv.playback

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
    val guide by produceState("", channel) { value = ""; value = vm.epg(channel) }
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
    BackHandler(onBack = vm::stop)

    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent {
        val delta = when (it.key) {
            Key.ChannelUp, Key.MediaNext -> 1
            Key.ChannelDown, Key.MediaPrevious -> -1
            Key.DirectionUp -> if (controls) 0 else 1
            Key.DirectionDown -> if (controls) 0 else -1
            else -> 0
        }
        if (delta != 0 && it.type == KeyEventType.KeyDown) step(delta)
        delta != 0
    }) {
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
            if (guide.isNotEmpty()) Text(guide, color = Color.White)
        }
        if (controls && channel.kind != Kind.SERIES) FilledTonalIconButton(
            { vm.toggleFavorite(channel) },
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 96.dp).size(56.dp),
        ) {
            Icon(if (vm.isFavorite(channel)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = t("Favorite", "Omiljeni"), tint = Color(0xFFFF4D6D))
        }
        failed?.let {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t("Can’t play this channel ($it)", "Kanal ne može da se pusti ($it)"), color = Color.White)
                Button({ failed = null; player.prepare() }) { Text(t("Try again", "Pokušaj ponovo")) }
            }
        }
    }
}
