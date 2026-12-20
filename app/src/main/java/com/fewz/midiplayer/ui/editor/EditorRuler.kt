package com.fewz.midiplayer.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import com.fewz.midiplayer.editor.Ruler
import com.fewz.midiplayer.roll.RollLayout
import com.fewz.midiplayer.roll.RollViewport
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerTextStyles
import kotlin.math.max

/**
 * The 40 dp time ruler left of the notes (spec 2.3): ticks and labels over the falling area, the playhead
 * pill on the hit line. [layout], [time] and [window] are read while drawing.
 */
@Composable
fun EditorRuler(
    layout: () -> RollLayout?,
    time: () -> Double,
    window: () -> Double,
    modifier: Modifier = Modifier,
) {
    val bg = MaterialTheme.colorScheme.surfaceContainer
    val edge = MaterialTheme.colorScheme.outline
    val major = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val measurer = rememberTextMeasurer()
    val labelStyle = MidiPlayerTextStyles.rulerLabel.copy(color = major)
    val pillStyle = MidiPlayerTextStyles.playheadPill.copy(color = onPrimary)

    Canvas(modifier.fillMaxSize()) {
        drawRect(bg)
        val l = layout() ?: return@Canvas
        val t = time()
        val vp = RollViewport(l, t, window())
        val step = Ruler.step(vp.pixelsPerSecond, Dimens.rulerMinTickSpacing.toPx())
        val right = size.width - Dimens.border.toPx()
        val line = Dimens.border.toPx()
        val gap = Dimens.rulerLabelGap.toPx()
        for (tick in Ruler.ticks(vp.fromTime, vp.toTime, step)) {
            val y = vp.yOfTime(tick.time)
            if (y < 0f || y > l.fallHeight) continue
            val len = (if (tick.major) Dimens.rulerMajorTick else Dimens.rulerMinorTick).toPx()
            drawRect(if (tick.major) major else edge, Offset(right - len, y - line / 2), Size(len, line))
            if (tick.major) {
                val label = measurer.measure(if (step < 1.0) Format.timeTenths(tick.time) else Format.time(tick.time), labelStyle)
                val ly = (y - label.size.height / 2f).coerceIn(0f, max(0f, l.fallHeight - label.size.height))
                drawText(label, topLeft = Offset(right - len - gap - label.size.width, ly))
            }
        }
        // the playhead pill on the hit line
        val pill = measurer.measure(Format.timeTenths(t), pillStyle)
        val padH = Dimens.playheadPillPaddingH.toPx()
        val h = Dimens.playheadPillHeight.toPx()
        val w = pill.size.width + padH * 2
        val x = right - Dimens.playheadPillEndGap.toPx() - w
        val y = l.fallHeight - h / 2
        drawRoundRect(primary, Offset(max(0f, x), y), Size(w, h), CornerRadius(Dimens.radiusExtraSmall.toPx()))
        drawText(pill, topLeft = Offset(max(0f, x) + padH, y + (h - pill.size.height) / 2))
        drawRect(edge, Offset(right, 0f), Size(line, size.height))
    }
}
