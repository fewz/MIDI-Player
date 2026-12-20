package com.fewz.midiplayer.roll

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerTheme

/**
 * The falling-notes view, one Canvas, shared by the player and the editor.
 *
 * - [time] and [windowSeconds] are read **while drawing**, so a change redraws only this canvas.
 * - [onLayout] reports the pixel geometry whenever the size or [range] changes; keep it for hit tests
 *   (`RollViewport(layout, time, window)` gives px <-> time mapping).
 * - Hooks for the editor: [underNotes] (time grid), [underKeyboard] (after the notes, before the glow:
 *   selection, ghosts, box), [overlay] (last, over the keyboard: handles, labels).
 */
@Composable
fun FallingRoll(
    range: PitchRange,
    time: () -> Double,
    windowSeconds: () -> Double,
    notes: RollNoteSource,
    keyPaint: (pitch: Int) -> KeyPaint?,
    modifier: Modifier = Modifier,
    style: RollStyle = RollStyle(),
    onLayout: (RollLayout) -> Unit = {},
    underNotes: (DrawScope.(RollViewport) -> Unit)? = null,
    underKeyboard: (DrawScope.(RollViewport) -> Unit)? = null,
    overlay: (DrawScope.(RollViewport) -> Unit)? = null,
) {
    val colors = MidiPlayerTheme.colors
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val layout = remember(size, range, density) {
        if (size.width <= 0 || size.height <= 0) null
        else with(density) {
            RollLayout.create(
                size.width.toFloat(), size.height.toFloat(), range,
                Dimens.keyboardMinHeight.toPx(), Dimens.keyboardMaxHeight.toPx(),
            )
        }
    }
    LaunchedEffect(layout) { layout?.let(onLayout) }
    val textMeasurer = rememberTextMeasurer()

    Box(modifier.onSizeChanged { size = it }.clipToBounds()) {
        Canvas(Modifier.fillMaxSize()) {
            drawStage(colors)
            val l = layout ?: return@Canvas
            val vp = RollViewport(l, time(), windowSeconds())
            drawOctaveLines(l, colors)
            underNotes?.invoke(this, vp)
            drawNotes(vp, notes, colors, style)
            underKeyboard?.invoke(this, vp)
            drawHitGlow(l, colors)
            drawKeyboard(l, colors, textMeasurer, keyPaint)
            overlay?.invoke(this, vp)
        }
    }
}
