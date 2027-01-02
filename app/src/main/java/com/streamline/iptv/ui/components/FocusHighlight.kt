package com.streamline.iptv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp

/** Visible D-pad focus. Apply BEFORE clickable/selectable. */
fun Modifier.focusHighlight(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "focus")
    val color = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent
    onFocusChanged { focused = it.hasFocus }
        .scale(scale)
        .border(3.dp, color, shape)
}

/** Lets the remote's up and down leave a text field. */
fun Modifier.dpadExit(): Modifier = composed {
    val focus = LocalFocusManager.current
    onPreviewKeyEvent {
        val direction = when (it.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            else -> return@onPreviewKeyEvent false
        }
        if (it.type == KeyEventType.KeyDown) focus.moveFocus(direction)
        true
    }
}
