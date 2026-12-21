package com.fewz.midiplayer.editor

import com.fewz.midiplayer.roll.RollViewport
import com.fewz.midiplayer.ui.theme.Dimens
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Where a note bar is on screen, in px. Mirrors `drawNotes` of the roll (same gap, padding and minimum
 * height), so selection marks and hit tests sit exactly on the drawn bar.
 * [topVisible] / [bottomVisible]: the end / start of the note is inside the falling area (its handle can be shown).
 */
class BarRect(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
    val topVisible: Boolean,
    val bottomVisible: Boolean,
) {
    val centerX: Float get() = (left + right) / 2
    val height: Float get() = bottom - top
}

object NoteBars {
    /** Editor bars are drawn at least 4 dp tall (spec 2.3); the roll's minimum includes the 1 dp gap above. */
    val minHeightDp = Dimens.noteMinHeightEditor + Dimens.noteGapTop

    /** The bar of a note, or null when its pitch is off the keyboard or it is entirely above the view. */
    fun rect(vp: RollViewport, pitch: Int, start: Double, end: Double, dp: Float): BarRect? {
        val keys = vp.layout.keys
        if (!keys.has(pitch)) return null
        val gap = Dimens.noteGapTop.value * dp
        val minH = minHeightDp.value * dp
        val bottom = min(vp.layout.fallHeight, vp.yOfTime(start))
        val topClip = max(0f, vp.yOfTime(end))
        if (bottom <= 0f) return null
        var h = bottom - topClip - gap
        if (h < minH) h = minH
        val top = bottom - h + gap
        val kx = keys.x(pitch)
        val kw = keys.keyWidth(pitch)
        val pad = max(Dimens.notePadMin.value * dp, kw * Dimens.NOTE_PAD_FRACTION)
        return BarRect(
            left = kx + pad, right = kx + pad + max(1f, kw - pad * 2), top = top, bottom = bottom,
            topVisible = vp.yOfTime(end) >= 0f,
            bottomVisible = vp.yOfTime(start) <= vp.layout.fallHeight + 0.5f,
        )
    }

    fun rect(vp: RollViewport, n: EditorNote, dp: Float): BarRect? = rect(vp, n.pitch, n.start, n.end, dp)
}

/** Handle positions and touch areas of one selected note bar (spec 3.3), all in px. */
class HandleSpec(
    val topCenterY: Float,
    val bottomCenterY: Float,
    val topHit: ClosedFloatingPointRange<Float>,
    val bottomHit: ClosedFloatingPointRange<Float>,
)

object HandleGeometry {
    /** Bars at least this tall (dp) keep the handles inside; shorter ones put them outside. */
    const val TALL_BAR_DP = 48f

    /** [barTop] / [barBottom] are the drawn bar edges; [dp] = pixels per dp. */
    fun of(barTop: Float, barBottom: Float, dp: Float): HandleSpec =
        if (barBottom - barTop >= TALL_BAR_DP * dp) {
            HandleSpec(
                topCenterY = barTop + Dimens.handleInset.value * dp,
                bottomCenterY = barBottom - Dimens.handleInset.value * dp,
                topHit = (barTop - 16 * dp)..(barTop + 24 * dp),
                bottomHit = (barBottom - 24 * dp)..(barBottom + 16 * dp),
            )
        } else {
            HandleSpec(
                topCenterY = barTop - Dimens.handleOutset.value * dp,
                bottomCenterY = barBottom + Dimens.handleOutset.value * dp,
                topHit = (barTop - 40 * dp)..(barTop + 2 * dp),
                bottomHit = (barBottom - 2 * dp)..(barBottom + 40 * dp),
            )
        }

    /** Half the width of the touch area: 48 dp wide. */
    fun halfHitWidth(dp: Float): Float = Dimens.handleHitSize.value * dp / 2
}

/** What a touch lands on. */
sealed interface EditorHit {
    data class Handle(val noteId: Long, val top: Boolean) : EditorHit
    data class SelectedNote(val noteId: Long) : EditorHit
    data class UnselectedNote(val noteId: Long) : EditorHit
    data object Empty : EditorHit
    data object Keyboard : EditorHit
}

object EditorHitTest {
    /**
     * Spec 3.1 / 3.3. Priority: a handle of a selected note (the nearest centre when two overlap) > the
     * keyboard > a note (the bar, else the nearest one within 12 dp across and 8 dp along the time axis;
     * ties as `EditorState.noteAt`) > empty space. [handles] false while playing.
     */
    fun hit(x: Float, y: Float, vp: RollViewport, state: EditorState, dp: Float, handles: Boolean): EditorHit {
        val layout = vp.layout
        if (handles && state.selection.isNotEmpty()) {
            var best: EditorHit.Handle? = null
            var bestDist = Float.MAX_VALUE
            val margin = 48f * dp / vp.pixelsPerSecond
            for (n in state.notesInWindow(vp.fromTime - margin, vp.toTime + margin)) {
                if (n.id !in state.selection) continue
                val r = NoteBars.rect(vp, n, dp) ?: continue
                if (abs(x - r.centerX) > HandleGeometry.halfHitWidth(dp)) continue
                val spec = HandleGeometry.of(r.top, r.bottom, dp)
                if (r.topVisible && y in spec.topHit) {
                    val d = abs(y - spec.topCenterY)
                    if (d < bestDist) { bestDist = d; best = EditorHit.Handle(n.id, top = true) }
                }
                if (r.bottomVisible && y in spec.bottomHit) {
                    val d = abs(y - spec.bottomCenterY)
                    if (d < bestDist) { bestDist = d; best = EditorHit.Handle(n.id, top = false) }
                }
            }
            if (best != null) return best
        }
        if (layout.isOnKeyboard(y)) return EditorHit.Keyboard
        val pos = PitchTracking.position(x, layout.keys) ?: return EditorHit.Empty
        val finger = layout.keys.pitchAt(x.coerceIn(0f, layout.width - 0.001f), blackZone = true) ?: return EditorHit.Empty
        val timeTol = Dimens.noteHitSlopY.value * dp / vp.pixelsPerSecond.toDouble()
        val pitchTol = Dimens.noteHitSlopX.value * dp / layout.keys.keyWidth(finger).toDouble()
        val n = state.noteAt(vp.timeOfY(y), pos, timeTol, pitchTol) ?: return EditorHit.Empty
        return if (n.id in state.selection) EditorHit.SelectedNote(n.id) else EditorHit.UnselectedNote(n.id)
    }
}

/** What a finger that moved past the touch slop does, by where it went down (spec 3.2). */
enum class DragKind { RESIZE_END, RESIZE_START, MOVE, SCROLL, NONE }

enum class TapKind { PAUSE, PLAY_KEY, NOTE, EMPTY, NONE }

object GestureRules {
    fun dragKind(hit: EditorHit, playing: Boolean): DragKind = when {
        hit is EditorHit.Keyboard -> DragKind.NONE
        playing -> DragKind.SCROLL
        hit is EditorHit.Handle -> if (hit.top) DragKind.RESIZE_END else DragKind.RESIZE_START
        hit is EditorHit.SelectedNote -> DragKind.MOVE
        else -> DragKind.SCROLL
    }

    /** Long-press then drag = box selection: on empty space or an unselected note, not while playing. */
    fun longPressBoxes(hit: EditorHit, playing: Boolean): Boolean =
        !playing && (hit is EditorHit.Empty || hit is EditorHit.UnselectedNote)

    /** While playing, a touch on a note pauses first so it can be selected or dragged; empty space keeps playing until a tap or scroll. */
    fun pausesOnTouch(hit: EditorHit): Boolean = hit is EditorHit.SelectedNote || hit is EditorHit.UnselectedNote

    fun tapKind(hit: EditorHit, playing: Boolean): TapKind = when {
        hit is EditorHit.Keyboard -> TapKind.PLAY_KEY
        playing -> TapKind.PAUSE
        hit is EditorHit.Handle -> TapKind.NONE
        hit is EditorHit.SelectedNote || hit is EditorHit.UnselectedNote -> TapKind.NOTE
        else -> TapKind.EMPTY
    }

    fun noteId(hit: EditorHit): Long? = when (hit) {
        is EditorHit.Handle -> hit.noteId
        is EditorHit.SelectedNote -> hit.noteId
        is EditorHit.UnselectedNote -> hit.noteId
        else -> null
    }
}
