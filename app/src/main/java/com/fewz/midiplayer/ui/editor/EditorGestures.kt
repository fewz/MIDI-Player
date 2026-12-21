package com.fewz.midiplayer.ui.editor

import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.gestures.awaitFirstDown
import com.fewz.midiplayer.editor.AutoScroll
import com.fewz.midiplayer.editor.DragKind
import com.fewz.midiplayer.editor.DragLabels
import com.fewz.midiplayer.editor.EditorHit
import com.fewz.midiplayer.editor.EditorHitTest
import com.fewz.midiplayer.editor.EditorRange
import com.fewz.midiplayer.editor.GestureRules
import com.fewz.midiplayer.editor.PitchTracking
import com.fewz.midiplayer.editor.ScrollMath
import com.fewz.midiplayer.editor.TapKind
import com.fewz.midiplayer.roll.RollLayout
import com.fewz.midiplayer.roll.RollViewport
import com.fewz.midiplayer.ui.theme.Dimens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/** Everything the touch handlers need; remembered by the screen. */
class GestureCtx(
    val vm: EditorViewModel,
    val ui: EditorGestureUi,
    val scope: CoroutineScope,
    val layout: () -> RollLayout?,
    /** Pixels per dp. */
    val density: Float,
    val slop: Float,
    val longPressMs: Long,
    val doubleTapMs: Long,
    val haptic: HapticFeedback,
    val onZoom: () -> Unit,
) {
    var pendingClear: Job? = null
    var lastEmptyUp = 0L
    var lastEmptyPos = Offset.Zero
    private var fling: Job? = null

    fun cancelPendingClear() {
        pendingClear?.cancel()
        pendingClear = null
    }

    fun stopFling() {
        fling?.cancel()
        fling = null
    }

    fun pixelsPerSecond(): Float {
        val l = layout() ?: return 1f
        return l.fallHeight / vm.windowSeconds.toFloat()
    }

    /** Lets the playhead glide on after a scroll; [vyPx] is the finger velocity in px/s (down positive). */
    fun startFling(vyPx: Float) {
        stopFling()
        var v = ScrollMath.timeDelta(vyPx, pixelsPerSecond())
        fling = scope.launch {
            var last = 0L
            while (abs(v) * pixelsPerSecond() > FLING_STOP_PX_PER_SECOND) {
                withFrameNanos { n ->
                    if (last != 0L) {
                        val dt = ((n - last) / 1e9).coerceAtMost(0.05)
                        if (!vm.scrollTime(v * dt)) v = 0.0
                        v *= exp(-FLING_FRICTION * dt)
                    }
                    last = n
                }
            }
        }
    }

    companion object {
        const val FLING_FRICTION = 3.0
        const val FLING_STOP_PX_PER_SECOND = 30f
        const val FLING_MIN_PX_PER_SECOND = 200f
        const val DOUBLE_TAP_SLOP_DP = 40f
    }
}

private enum class Outcome { UP, MOVED, MULTI }

private enum class Mode { MOVE, RESIZE_END, RESIZE_START, BOX, SCROLL, SCROLL_ZOOM, IGNORE }

private fun Mode.isScroll() = this == Mode.SCROLL || this == Mode.SCROLL_ZOOM

/**
 * One touch gesture on the notes canvas (spec 3.1, 3.2). Decides on the first touch what it can become:
 * tap, drag of a selected note / handle, long-press box, scroll, or (a second finger) scroll + pinch.
 * A second finger during a one-finger edit cancels it.
 */
suspend fun AwaitPointerEventScope.editorGesture(c: GestureCtx) {
    val down = awaitFirstDown(requireUnconsumed = false)
    c.stopFling()
    val vm = c.vm
    val layout = c.layout() ?: return
    if (vm.ui.value.load !is EditorLoad.Ready) return
    if (!vm.canEdit) return
    var playing = vm.isPlaying
    // a touch on a note while practising pauses, then the gesture is the same as when paused
    if (playing && GestureRules.pausesOnTouch(
            EditorHitTest.hit(down.position.x, down.position.y, RollViewport(layout, vm.time, vm.windowSeconds), vm.editor.value, c.density, handles = false),
        )
    ) {
        vm.pause()
        playing = false
    }
    val state0 = vm.editor.value
    val vp0 = RollViewport(layout, vm.time, vm.windowSeconds)
    val hit = EditorHitTest.hit(down.position.x, down.position.y, vp0, state0, c.density, handles = !playing)
    val kind = GestureRules.dragKind(hit, playing)
    val boxable = GestureRules.longPressBoxes(hit, playing)

    var upTime = down.uptimeMillis
    var lastPos = down.position
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)

    // ---- phase 1: tap, long press, or the first movement past the slop ----------------------
    val outcome: Outcome? = withTimeoutOrNull(if (boxable) c.longPressMs else Long.MAX_VALUE / 4) {
        var o: Outcome? = null
        while (o == null) {
            val ev = awaitPointerEvent()
            if (ev.changes.count { it.pressed } >= 2) {
                o = Outcome.MULTI
                continue
            }
            val ch = ev.changes.firstOrNull { it.id == down.id }
            if (ch == null || !ch.pressed) {
                if (ch != null) upTime = ch.uptimeMillis
                o = Outcome.UP
                continue
            }
            lastPos = ch.position
            tracker.addPosition(ch.uptimeMillis, ch.position)
            if ((ch.position - down.position).getDistance() > c.slop) o = Outcome.MOVED
        }
        o
    }

    if (outcome == Outcome.UP) {
        handleTap(c, hit, down, upTime, vp0, layout, playing)
        return
    }

    var mode: Mode = when {
        outcome == Outcome.MULTI -> Mode.SCROLL_ZOOM
        outcome == null -> Mode.BOX
        else -> when (kind) {
            DragKind.MOVE -> Mode.MOVE
            DragKind.RESIZE_END -> Mode.RESIZE_END
            DragKind.RESIZE_START -> Mode.RESIZE_START
            DragKind.SCROLL -> Mode.SCROLL
            DragKind.NONE -> Mode.IGNORE
        }
    }

    var editActive = false
    var ticker: Job? = null
    var apply: (Offset) -> Unit = {}

    try {
        // ---- start the mode ---------------------------------------------------------------
        when (mode) {
            Mode.MOVE -> {
                val id = checkNotNull(GestureRules.noteId(hit))
                val grab = state0.notes.first { it.id == id }
                val sel = state0.selectedNotes
                val selMin = sel.minOf { it.pitch }
                val selMax = sel.maxOf { it.pitch }
                val t0 = vp0.timeOfY(down.position.y)
                val others = state0.selection.size - 1
                var cur = grab.pitch
                c.cancelPendingClear()
                vm.beginGesture()
                editActive = true
                c.ui.moving = true
                apply = { pos ->
                    val l = c.layout() ?: layout
                    val vp = RollViewport(l, vm.time, vm.windowSeconds)
                    val p = PitchTracking.update(cur, pos.x, l.keys)
                    val semis = EditorRange.clampSemitones(p - grab.pitch, selMin, selMax, vm.range)
                    val np = grab.pitch + semis
                    if (np != cur) c.haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    cur = np
                    vm.moveSelection(semis, vp.timeOfY(pos.y) - t0)
                    val moved = vm.editor.value.notes.firstOrNull { it.id == id }
                    if (moved != null) {
                        c.ui.targetKey = moved.pitch to moved.hand
                        c.ui.label = LabelMark(DragLabels.move(moved.pitch, moved.start, others), pos.x, pos.y)
                    }
                }
            }

            Mode.RESIZE_END, Mode.RESIZE_START -> {
                val top = mode == Mode.RESIZE_END
                val id = checkNotNull(GestureRules.noteId(hit))
                val t0 = vp0.timeOfY(down.position.y)
                c.cancelPendingClear()
                vm.beginGesture()
                editActive = true
                c.ui.activeHandle = ActiveHandle(id, top)
                apply = { pos ->
                    val l = c.layout() ?: layout
                    val dt = RollViewport(l, vm.time, vm.windowSeconds).timeOfY(pos.y) - t0
                    if (top) vm.resizeEnd(dt) else vm.resizeStart(dt)
                    val n = vm.editor.value.notes.firstOrNull { it.id == id }
                    if (n != null) c.ui.label = LabelMark(DragLabels.resize(if (top) n.end else n.start, n.duration), pos.x, pos.y)
                }
            }

            Mode.BOX -> {
                c.haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                c.cancelPendingClear()
                val keep = if (vm.ui.value.multiSelect) state0.selection else emptySet()
                vm.beginGesture()
                editActive = true
                vm.setSelection(keep)
                val anchorTime = vp0.timeOfY(down.position.y)
                val ax = down.position.x
                var started = false
                c.ui.box = BoxMark(anchorTime, ax, ax, down.position.y)
                apply = { pos ->
                    val l = c.layout() ?: layout
                    val y = min(pos.y, l.fallHeight)
                    c.ui.box = BoxMark(anchorTime, ax, pos.x, y)
                    if (started || (pos - down.position).getDistance() > c.slop) {
                        started = true
                        val vp = RollViewport(l, vm.time, vm.windowSeconds)
                        val p0 = PitchTracking.position(min(ax, pos.x), l.keys)
                        val p1 = PitchTracking.position(maxOf(ax, pos.x), l.keys)
                        if (p0 != null && p1 != null) vm.boxSelect(anchorTime, vp.timeOfY(y), p0, p1, keep)
                    }
                }
            }

            Mode.SCROLL, Mode.SCROLL_ZOOM -> if (playing) vm.pause()
            Mode.IGNORE -> {}
        }

        if (editActive) {
            apply(lastPos)
            ticker = c.scope.launch {
                var last = 0L
                while (true) {
                    withFrameNanos { n ->
                        if (last != 0L) {
                            val dt = ((n - last) / 1e9).coerceAtMost(0.1)
                            val l = c.layout()
                            if (l != null) {
                                val v = AutoScroll.velocity(lastPos.y, l.fallHeight, Dimens.autoScrollZone.value * c.density, vm.windowSeconds)
                                if (v != 0.0 && vm.scrollTime(v * dt)) apply(lastPos)
                            }
                        }
                        last = n
                    }
                }
            }
        } else if (mode == Mode.SCROLL) {
            vm.scrollBy(lastPos.y - down.position.y, c.pixelsPerSecond())
        }

        // ---- phase 2: until every finger is up ---------------------------------------------
        var lastPressed = if (mode == Mode.SCROLL_ZOOM) 2 else 1
        var ev: androidx.compose.ui.input.pointer.PointerEvent
        do {
            ev = awaitPointerEvent()
            val pressed = ev.changes.count { it.pressed }
            if (pressed >= 2) {
                if (mode != Mode.SCROLL_ZOOM) {
                    if (editActive) {
                        vm.cancelGesture()
                        editActive = false
                        ticker?.cancel()
                        c.ui.clear()
                    }
                    if (vm.isPlaying) vm.pause()
                    mode = Mode.SCROLL_ZOOM
                }
                if (lastPressed != pressed) tracker.resetTracking()
                val zoom = ev.calculateZoom()
                val pan = ev.calculatePan()
                if (zoom != 1f) {
                    vm.zoomBy(zoom)
                    c.onZoom()
                }
                if (pan.y != 0f) vm.scrollBy(pan.y, c.pixelsPerSecond())
                tracker.addPosition(ev.changes.first().uptimeMillis, ev.calculateCentroid(useCurrent = true))
                ev.changes.forEach { if (it.positionChanged()) it.consume() }
            } else if (pressed == 1) {
                val ch = ev.changes.first { it.pressed }
                when {
                    mode.isScroll() -> {
                        if (lastPressed != 1) tracker.resetTracking()
                        vm.scrollBy(ch.position.y - ch.previousPosition.y, c.pixelsPerSecond())
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                        if (ch.positionChanged()) ch.consume()
                    }
                    editActive && ch.id == down.id -> {
                        lastPos = ch.position
                        apply(lastPos)
                        if (ch.positionChanged()) ch.consume()
                    }
                }
            }
            lastPressed = pressed
        } while (ev.changes.any { it.pressed })

        if (editActive) {
            vm.commitGesture()
            editActive = false
        }
        ticker?.cancel()
        c.ui.clear()
        if (mode.isScroll()) {
            val vy = tracker.calculateVelocity().y
            if (abs(vy) > GestureCtx.FLING_MIN_PX_PER_SECOND) c.startFling(vy)
        }
    } finally {
        if (editActive) vm.cancelGesture()
        ticker?.cancel()
        c.ui.clear()
    }
}

private fun handleTap(
    c: GestureCtx, hit: EditorHit, down: PointerInputChange, upTime: Long, vp: RollViewport, layout: RollLayout, playing: Boolean,
) {
    val vm = c.vm
    when (GestureRules.tapKind(hit, playing)) {
        TapKind.PAUSE -> vm.pause()
        TapKind.PLAY_KEY -> layout.keyAt(down.position.x, down.position.y)?.let(vm::tapKey)
        TapKind.NOTE -> {
            c.cancelPendingClear()
            c.lastEmptyUp = 0L
            GestureRules.noteId(hit)?.let(vm::tapNote)
        }
        TapKind.EMPTY -> {
            val near = (down.position - c.lastEmptyPos).getDistance() <= GestureCtx.DOUBLE_TAP_SLOP_DP * c.density
            val isDouble = c.lastEmptyUp != 0L && down.uptimeMillis - c.lastEmptyUp <= c.doubleTapMs && near
            c.cancelPendingClear()
            if (isDouble) {
                c.lastEmptyUp = 0L
                val pitch = layout.keys.pitchAt(down.position.x, blackZone = true)
                if (pitch != null) vm.addNote(vp.timeOfY(down.position.y), pitch)
            } else {
                c.lastEmptyUp = upTime
                c.lastEmptyPos = down.position
                // an empty tap clears the selection, but only after the double-tap time has passed
                if (!vm.ui.value.multiSelect) {
                    c.pendingClear = c.scope.launch {
                        delay(c.doubleTapMs)
                        vm.clearSelection()
                    }
                }
            }
        }
        TapKind.NONE -> {}
    }
}

/** The ruler: a one-finger drag scrolls the time (with fling); a tap does nothing. */
suspend fun AwaitPointerEventScope.scrollOnlyGesture(c: GestureCtx) {
    val down = awaitFirstDown(requireUnconsumed = false)
    c.stopFling()
    if (c.layout() == null || c.vm.ui.value.load !is EditorLoad.Ready) return
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    var scrolling = false
    do {
        val ev = awaitPointerEvent()
        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
        if (!ch.pressed) break
        if (!scrolling && (ch.position - down.position).getDistance() > c.slop) {
            scrolling = true
            if (c.vm.isPlaying) c.vm.pause()
            c.vm.scrollBy(ch.position.y - down.position.y, c.pixelsPerSecond())
        } else if (scrolling) {
            c.vm.scrollBy(ch.position.y - ch.previousPosition.y, c.pixelsPerSecond())
        }
        tracker.addPosition(ch.uptimeMillis, ch.position)
        if (scrolling && ch.positionChanged()) ch.consume()
    } while (ev.changes.any { it.pressed })
    if (scrolling) {
        val vy = tracker.calculateVelocity().y
        if (abs(vy) > GestureCtx.FLING_MIN_PX_PER_SECOND) c.startFling(vy)
    }
}
