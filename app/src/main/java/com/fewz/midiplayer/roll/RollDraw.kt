package com.fewz.midiplayer.roll

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import com.fewz.midi.Hand
import com.fewz.midiplayer.ui.theme.Dimens
import com.fewz.midiplayer.ui.theme.MidiPlayerColors
import com.fewz.midiplayer.ui.theme.MidiPlayerTextStyles
import kotlin.math.max
import kotlin.math.min

/** What the player varies in the picture: dimming per hand, white flash on notes being played right. */
class RollStyle(
    val noteAlpha: (Hand) -> Float = { 1f },
    val noteFlash: (pitch: Int) -> Float = { 0f },
    /** Notes starting before this time are not drawn (the player's silent lead-in before a checkpoint). */
    val hideBefore: () -> Double = { Double.NEGATIVE_INFINITY },
    /** Minimum bar height including the 1 dp gap above it; null = the player's 3 dp. */
    val minHeight: Dp? = null,
)

/**
 * Drawing functions of the falling-notes view, in the order [FallingRoll] calls them. They are plain
 * `DrawScope` extensions taking a [RollViewport], so the editor can draw its own marks (selection,
 * ghosts, handles, time grid) between or after them with the same coordinate mapping.
 */
fun DrawScope.drawStage(colors: MidiPlayerColors) {
    drawRect(colors.stage)
}

/** 1 dp line at every C, full height of the falling area. */
fun DrawScope.drawOctaveLines(layout: RollLayout, colors: MidiPlayerColors) {
    val w = Dimens.octaveLine.toPx()
    for (p in layout.range.lo..layout.range.hi) {
        if (p % 12 == 0) {
            drawRect(colors.octaveLine, Offset(layout.keys.x(p), 0f), Size(w, layout.fallHeight))
        }
    }
}

/**
 * The notes in the visible window: white-key notes first, black-key notes on top. A note is a rounded
 * bar from its end (top) to its start (bottom), cut at the hit line.
 */
fun DrawScope.drawNotes(vp: RollViewport, source: RollNoteSource, colors: MidiPlayerColors, style: RollStyle) {
    val layout = vp.layout
    val gap = Dimens.noteGapTop.toPx()
    val minH = (style.minHeight ?: Dimens.noteMinHeight).toPx()
    val padMin = Dimens.notePadMin.toPx()
    val cornerMax = Dimens.noteCornerMax.toPx()
    val cut = style.hideBefore() - 1e-6
    for (black in booleanArrayOf(false, true)) {
        source.forEachInWindow(vp.fromTime, vp.toTime) { n ->
            if (isBlackKey(n.pitch) != black || !layout.keys.has(n.pitch) || n.start < cut) return@forEachInWindow
            val kx = layout.keys.x(n.pitch)
            val kw = layout.keys.keyWidth(n.pitch)
            val bottom = min(layout.fallHeight, vp.yOfTime(n.start))
            var top = max(0f, vp.yOfTime(n.end))
            if (bottom <= 0f) return@forEachInWindow
            var h = bottom - top - gap
            if (h < minH) h = minH
            top = bottom - h
            val pad = max(padMin, kw * Dimens.NOTE_PAD_FRACTION)
            val tl = Offset(kx + pad, top + gap)
            val size = Size(max(1f, kw - pad * 2), max(1f, h - gap).coerceAtLeast(1f))
            val radius = CornerRadius(min(cornerMax, kw / 4))
            val base = colors.hand(n.hand == Hand.RIGHT, black)
            drawRoundRect(base, tl, size, radius, alpha = style.noteAlpha(n.hand))
            val flash = style.noteFlash(n.pitch)
            if (flash > 0f && n.start <= vp.time && n.end > vp.time) {
                drawRoundRect(colors.correctFlash, tl, size, radius, alpha = flash * FLASH_ALPHA)
            }
        }
    }
}

/** The glow above the hit line: [MidiPlayerColors.hitGlow] at the line fading to nothing 12 dp up. */
fun DrawScope.drawHitGlow(layout: RollLayout, colors: MidiPlayerColors) {
    val g = Dimens.hitGlow.toPx()
    val top = layout.fallHeight - g
    drawRect(
        Brush.verticalGradient(listOf(colors.hitGlowEnd, colors.hitGlow), startY = top, endY = layout.fallHeight),
        Offset(0f, top), Size(layout.width, g),
    )
}

/**
 * The keyboard below the falling area: white keys, black keys, `C` labels, then the hit line.
 * [paintOf] gives the colour of a lit key; null = idle.
 */
fun DrawScope.drawKeyboard(
    layout: RollLayout,
    colors: MidiPlayerColors,
    textMeasurer: TextMeasurer,
    paintOf: (pitch: Int) -> KeyPaint?,
) {
    val kbY = layout.fallHeight
    val kbH = layout.keyboardHeight
    val keys = layout.keys
    val hairline = 0.5f
    for (p in layout.range.lo..layout.range.hi) {
        if (isBlackKey(p)) continue
        val x = keys.x(p)
        val paint = paintOf(p)
        drawRect(paint?.color ?: colors.whiteKey, Offset(x + hairline, kbY), Size(keys.whiteWidth - 2 * hairline, kbH))
        if (paint != null && paint.flash > 0f) {
            drawRect(colors.correctFlash, Offset(x + hairline, kbY), Size(keys.whiteWidth - 2 * hairline, kbH), alpha = paint.flash * FLASH_ALPHA)
        }
        if (p % 12 == 0 && keys.whiteWidth > Dimens.keyLabelMinWhiteKey.toPx()) {
            val sizePx = min(Dimens.keyLabelMaxSize.toPx(), keys.whiteWidth * Dimens.KEY_LABEL_SIZE_PER_WHITE_KEY)
            val style = MidiPlayerTextStyles.keyLabel.copy(fontSize = sizePx.toSp(), color = colors.keyLabel)
            val text = textMeasurer.measure("C${p / 12 - 1}", style)
            val tx = x + (keys.whiteWidth - text.size.width) / 2
            val ty = kbY + kbH - Dimens.keyLabelBaselineFromBottom.toPx() - text.size.height
            drawText(text, topLeft = Offset(tx, ty))
        }
    }
    for (p in layout.range.lo..layout.range.hi) {
        if (!isBlackKey(p)) continue
        val paint = paintOf(p)
        val h = kbH * KeyLayout.BLACK_HEIGHT
        drawRect(paint?.color ?: colors.blackKey, Offset(keys.x(p), kbY), Size(keys.blackWidth, h))
        if (paint != null && paint.flash > 0f) {
            drawRect(colors.correctFlash, Offset(keys.x(p), kbY), Size(keys.blackWidth, h), alpha = paint.flash * FLASH_ALPHA)
        }
    }
    drawRect(colors.hitLine, Offset(0f, kbY), Size(layout.width, Dimens.hitLine.toPx()))
}

