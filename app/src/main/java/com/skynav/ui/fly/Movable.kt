package com.skynav.ui.fly

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.skynav.data.Settings
import kotlin.math.roundToInt

/**
 * Banners and alerts the pilot can move: hold ~½ s and drag it to where it hides the least (an aircraft on the map, the
 * glider, …); it stays there (remembered under [key], one place per screen layout). It's always kept whole on the
 * screen, also when more banners join the stack later, so a new alert can never appear off the edge.
 * Settings → Display & units → Put banners back returns everything to its place.
 */
@Composable
internal fun Modifier.movable(settings: Settings, key: String): Modifier {
    val cfg = LocalConfiguration.current
    val dens = LocalDensity.current
    val w = with(dens) { cfg.screenWidthDp.dp.toPx() }
    val h = with(dens) { cfg.screenHeightDp.dp.toPx() }
    var fx by remember(key) { mutableFloatStateOf(settings.moveX(key)) }
    var fy by remember(key) { mutableFloatStateOf(settings.moveY(key)) }
    var dragging by remember { mutableStateOf(false) }
    // where it is without the move (and its size): to keep it on the screen
    var base by remember { mutableStateOf(Rect.Zero) }
    fun clampX(px: Float) = if (base.width >= w) 0f else px.coerceIn(-base.left, w - base.right)
    fun clampY(px: Float) = if (base.height >= h) 0f else px.coerceIn(-base.top, h - base.bottom)
    val save = { dragging = false; settings.setMove(key, fx, fy) }
    return this
        .onGloballyPositioned { base = it.boundsInRoot() }
        .offset { IntOffset(clampX(fx * w).roundToInt(), clampY(fy * h).roundToInt()) }
        .then(if (dragging) Modifier.border(2.dp, Color(0xFFFFA000), RoundedCornerShape(12.dp)) else Modifier)
        .pointerInput(key, w, h) {
            detectDragGesturesAfterLongPress(
                onDragStart = { dragging = true }, onDragEnd = save, onDragCancel = save,
                onDrag = { ch, d -> ch.consume()
                    fx = clampX(fx * w + d.x) / w
                    fy = clampY(fy * h + d.y) / h },
            )
        }
}
