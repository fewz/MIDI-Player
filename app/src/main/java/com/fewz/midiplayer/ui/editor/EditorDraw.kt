package com.fewz.midiplayer.ui.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import com.fewz.midi.Hand
import com.fewz.midiplayer.editor.EditorState
import com.fewz.midiplayer.editor.HandleGeometry
import com.fewz.midiplayer.editor.NoteBars
import com.fewz.midiplayer.editor.Ruler
import com.fewz.midiplayer.roll.RollViewport
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerColors
import kotlin.math.max
import kotlin.math.min

/** The box being dragged: anchored in time and x, so auto-scroll stretches it. */
data class BoxMark(val anchorTime: Double, val anchorX: Float, val x: Float, val y: Float)

data class LabelMark(val text: String, val x: Float, val y: Float)

data class ActiveHandle(val noteId: Long, val top: Boolean)

/** What a running gesture shows (read while drawing, so a change redraws only the canvas). */
@Stable
class EditorGestureUi {
    var box by mutableStateOf<BoxMark?>(null)
    var label by mutableStateOf<LabelMark?>(null)

    /** A move is going on: ghosts at the old places, no handles. */
    var moving by mutableStateOf(false)
    var activeHandle by mutableStateOf<ActiveHandle?>(null)

    /** The key under the grabbed note while moving, lit in its hand colour. */
    var targetKey by mutableStateOf<Pair<Int, Hand>?>(null)

    fun clear() {
        box = null
        label = null
        moving = false
        activeHandle = null
        targetKey = null
    }
}

/** 1 dp lines at every major ruler tick, under the notes. */
fun DrawScope.drawTimeGrid(vp: RollViewport, colors: MidiPlayerColors) {
    val step = Ruler.step(vp.pixelsPerSecond, Dimens.rulerMinTickSpacing.toPx())
    val w = Dimens.timeGridLine.toPx()
    for (t in Ruler.ticks(vp.fromTime, vp.toTime, step)) {
        if (!t.major) continue
        val y = vp.yOfTime(t.time)
        if (y < 0f || y > vp.layout.fallHeight) continue
        drawRect(colors.timeGrid, Offset(0f, y - w), Size(vp.layout.width, w))
    }
}

/**
 * Selected notes (tint, inner white stroke, outer separator), ghosts at the old places of a move, and
 * the paste / add flash ([flashIds] with [flashAlpha] 0..0.55).
 */
fun DrawScope.drawSelectionMarks(
    vp: RollViewport,
    state: EditorState,
    colors: MidiPlayerColors,
    ghosts: Boolean,
    flashIds: Set<Long>,
    flashAlpha: Float,
) {
    val dp = density
    val cornerMax = Dimens.noteCornerMax.toPx()
    val sel = state.selection
    if (sel.isNotEmpty()) {
        val inner = Dimens.selectStroke.toPx()
        val outer = Dimens.selectSeparator.toPx()
        for (n in state.notesInWindow(vp.fromTime, vp.toTime)) {
            if (n.id !in sel) continue
            val r = NoteBars.rect(vp, n, dp) ?: continue
            val kw = vp.layout.keys.keyWidth(n.pitch)
            val radius = CornerRadius(min(cornerMax, kw / 4))
            val tl = Offset(r.left, r.top)
            val size = Size(r.right - r.left, r.bottom - r.top)
            drawRoundRect(colors.selectTint, tl, size, radius)
            // outer separator, 1 dp, just outside the bar
            drawRoundRect(
                colors.selectSeparator, Offset(tl.x - outer / 2, tl.y - outer / 2), Size(size.width + outer, size.height + outer),
                radius, style = Stroke(outer),
            )
            // inner stroke, 2 dp, fully inside the bar
            if (size.width > inner && size.height > inner) {
                drawRoundRect(
                    colors.selectStroke, Offset(tl.x + inner / 2, tl.y + inner / 2), Size(size.width - inner, size.height - inner),
                    radius, style = Stroke(inner),
                )
            }
        }
    }
    if (ghosts) {
        val g = state.gesture
        if (g != null) {
            val dash = Dimens.ghostDash.toPx()
            val stroke = Stroke(Dimens.border.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
            for (n in g.notes) {
                if (n.id !in g.selection) continue
                val r = NoteBars.rect(vp, n, dp) ?: continue
                if (r.bottom <= 0f) continue
                val radius = CornerRadius(min(cornerMax, vp.layout.keys.keyWidth(n.pitch) / 4))
                drawRoundRect(colors.ghost, Offset(r.left, r.top), Size(r.right - r.left, r.bottom - r.top), radius, style = stroke)
            }
        }
    }
    if (flashAlpha > 0f && flashIds.isNotEmpty()) {
        for (n in state.notesInWindow(vp.fromTime, vp.toTime)) {
            if (n.id !in flashIds) continue
            val r = NoteBars.rect(vp, n, dp) ?: continue
            val radius = CornerRadius(min(cornerMax, vp.layout.keys.keyWidth(n.pitch) / 4))
            drawRoundRect(colors.pasteFlash, Offset(r.left, r.top), Size(r.right - r.left, r.bottom - r.top), radius, alpha = flashAlpha)
        }
    }
}

/** Resize handles of the selected notes, white pills; the grabbed one grows to 28 x 10 dp. */
fun DrawScope.drawHandles(vp: RollViewport, state: EditorState, colors: MidiPlayerColors, active: ActiveHandle?) {
    val dp = density
    val w0 = Dimens.handleWidth.toPx()
    val h0 = Dimens.handleHeight.toPx()
    val w1 = Dimens.handleWidthActive.toPx()
    val h1 = Dimens.handleHeightActive.toPx()
    val radius = Dimens.handleRadius.toPx()
    val strokeW = Dimens.handleStroke.toPx()
    for (n in state.notesInWindow(vp.fromTime - 1.0, vp.toTime + 1.0)) {
        if (n.id !in state.selection) continue
        val r = NoteBars.rect(vp, n, dp) ?: continue
        val spec = HandleGeometry.of(r.top, r.bottom, dp)
        if (r.topVisible) pill(r.centerX, spec.topCenterY, active?.noteId == n.id && active.top, w0, h0, w1, h1, radius, strokeW, colors)
        if (r.bottomVisible) pill(r.centerX, spec.bottomCenterY, active?.noteId == n.id && !active.top, w0, h0, w1, h1, radius, strokeW, colors)
    }
}

private fun DrawScope.pill(
    cx: Float, cy: Float, active: Boolean, w0: Float, h0: Float, w1: Float, h1: Float, radius: Float, strokeW: Float,
    colors: MidiPlayerColors,
) {
    val w = if (active) w1 else w0
    val h = if (active) h1 else h0
    val tl = Offset(cx - w / 2, cy - h / 2)
    drawRoundRect(colors.handle, tl, Size(w, h), CornerRadius(radius))
    drawRoundRect(colors.handleStroke, tl, Size(w, h), CornerRadius(radius), style = Stroke(strokeW))
}

/** The selection box: translucent fill, dashed accent border and a dot at the anchor. */
fun DrawScope.drawSelectionBox(vp: RollViewport, box: BoxMark, colors: MidiPlayerColors) {
    val ay = vp.yOfTime(box.anchorTime)
    val x0 = min(box.anchorX, box.x)
    val x1 = max(box.anchorX, box.x)
    val y0 = min(ay, box.y)
    val y1 = max(ay, box.y)
    drawRect(colors.selBoxFill, Offset(x0, y0), Size(x1 - x0, y1 - y0))
    val dash = Dimens.selBoxDash.toPx()
    val gap = Dimens.selBoxGap.toPx()
    drawRect(
        colors.selBoxStroke, Offset(x0, y0), Size(x1 - x0, y1 - y0),
        style = Stroke(Dimens.border.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap))),
    )
    drawCircle(colors.selBoxStroke, Dimens.boxAnchorDot.toPx() / 2, Offset(box.anchorX, ay))
}

/** The drag label, 56 dp above the finger (below it when there is no room), kept inside the canvas. */
fun DrawScope.drawDragLabel(label: LabelMark, colors: MidiPlayerColors, measurer: TextMeasurer, style: TextStyle) {
    val text = measurer.measure(label.text, style.copy(color = colors.labelText))
    val padH = Dimens.dragLabelPaddingH.toPx()
    val padV = Dimens.dragLabelPaddingV.toPx()
    val w = text.size.width + padH * 2
    val h = text.size.height + padV * 2
    val offset = Dimens.dragLabelOffset.toPx()
    val x = (label.x - w / 2).coerceIn(0f, max(0f, size.width - w))
    var y = label.y - offset - h
    if (y < 0f) y = label.y + offset
    y = y.coerceIn(0f, max(0f, size.height - h))
    val radius = CornerRadius(Dimens.radiusDragLabel.toPx())
    drawRoundRect(colors.labelBg, Offset(x, y), Size(w, h), radius)
    drawRoundRect(colors.labelBorder, Offset(x, y), Size(w, h), radius, style = Stroke(Dimens.border.toPx()))
    drawText(text, topLeft = Offset(x + padH, y + padV))
}

/** Alpha of the paste flash for [progress] 0..1 (0.55 -> 0). */
fun flashAlphaOf(progress: Float): Float = MidiPlayerAlpha.FLASH_START * (1f - progress).coerceIn(0f, 1f)
