package com.streamline.iptv.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.TrackSelectionDialogBuilder
import com.streamline.iptv.data.Kind
import com.streamline.iptv.ui.components.*
import com.streamline.iptv.ui.t
import kotlinx.coroutines.delay

/** Player controls for the remote. Phones keep the PlayerView controls. */
@Composable
fun TvControls(
    player: Player,
    title: String,
    kind: Kind,
    playing: Boolean,
    favorite: Boolean,
    expanded: Boolean,
    mainFocus: FocusRequester,
    step: (Int) -> Unit,
    toggleFavorite: () -> Unit,
    toggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val live = kind == Kind.LIVE
    var time by remember(player) { mutableStateOf("") }
    if (!live) LaunchedEffect(player) {
        while (true) {
            val total = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            time = clock(player.currentPosition) + " / " + clock(total)
            delay(500)
        }
    }
    fun seek(ms: Long) = player.seekTo((player.currentPosition + ms).coerceAtLeast(0))
    fun tracks(type: Int, name: String) {
        TrackSelectionDialogBuilder(context, name, player, type)
            .setShowDisableOption(type == C.TRACK_TYPE_TEXT)
            .build().show()
    }

    Column(
        modifier.fillMaxWidth().background(Color(0xB3000000)).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (live) title else "$title   $time", color = Color.White, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton(PreviousIcon, t("Previous", "Prethodni")) { step(-1) }
            if (!live) TvButton(RewindIcon, t("Back 10 s", "Nazad 10 s")) { seek(-10_000) }
            TvButton(
                if (playing) PauseIcon else Icons.Filled.PlayArrow, t("Play or pause", "Pusti ili pauziraj"),
                if (live) Modifier else Modifier.focusRequester(mainFocus),
            ) { if (playing) player.pause() else player.play() }
            if (!live) TvButton(ForwardIcon, t("Forward 30 s", "Naprijed 30 s")) { seek(30_000) }
            TvButton(NextIcon, t("Next", "Sledeći")) { step(1) }
            if (kind != Kind.SERIES) TvButton(
                if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                t("Favorite", "Omiljeni"), onClick = toggleFavorite,
            )
            TvButton(AudioIcon, t("Audio", "Zvuk")) { tracks(C.TRACK_TYPE_AUDIO, t("Audio", "Zvuk")) }
            TvButton(SubtitlesIcon, t("Subtitles", "Titlovi")) { tracks(C.TRACK_TYPE_TEXT, t("Subtitles", "Titlovi")) }
            if (live) TvButton(
                if (expanded) FullscreenExitIcon else FullscreenIcon, t("Full screen", "Cijeli ekran"),
                Modifier.focusRequester(mainFocus), toggleFullscreen,
            )
        }
    }
}

@Composable
private fun TvButton(icon: ImageVector, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick, modifier.focusHighlight(CircleShape)) {
        Icon(icon, contentDescription = description, tint = Color.White)
    }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
}
