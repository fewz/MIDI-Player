package com.fewz.midiplayer.practice

import kotlin.math.abs

/** Speed in percent: 25..150 in steps of 5 (spec 2.2). */
object Speed {
    const val MIN = 25
    const val MAX = 150
    const val STEP = 5
    const val DEFAULT = 100

    /** Nearest allowed value to [percent]. */
    fun snap(percent: Float): Int =
        (Math.round(percent / STEP) * STEP).coerceIn(MIN, MAX)

    fun factor(percent: Int): Double = percent / 100.0
}

/** Time arithmetic of the player; no state, so it can be tested. All times in song seconds. */
object ClockMath {
    /** [time] after [dt] real seconds at [speed] x, never past [duration]. */
    fun advance(time: Double, dt: Double, speed: Double, duration: Double): Double =
        (time + dt * speed).coerceIn(0.0, duration)

    /**
     * Pulls the frame clock ([clock]) towards the position the audio player reports ([audio]). The
     * audio position moves in coarse steps, so a small difference is closed slowly ([slew] of it per
     * frame) and only a big one ([hardLimit] seconds) jumps.
     */
    fun reconcile(clock: Double, audio: Double, hardLimit: Double = 0.15, slew: Double = 0.1): Double {
        val diff = audio - clock
        return if (abs(diff) > hardLimit) audio else clock + diff * slew
    }

    /**
     * Time after dragging a finger [dy] px (down is positive) on the stage, [pxPerSecond] of zoom.
     * With [upIsForward] (the spec: "up = forward") a drag up moves the song forward.
     */
    fun scrub(time: Double, dy: Float, pxPerSecond: Float, duration: Double, upIsForward: Boolean = true): Double {
        val sign = if (upIsForward) -1.0 else 1.0
        return (time + sign * dy / pxPerSecond).coerceIn(0.0, duration)
    }

    /** New visible window after a pinch with [zoom] (> 1 = fingers apart = fewer seconds visible). */
    fun zoomWindow(window: Double, zoom: Float, min: Double, max: Double): Double =
        (window / zoom).coerceIn(min, max)
}

/** Which notes the app plays itself, and how strongly the renderer draws a hand (spec 2.2 "practice dimming"). */
object PracticeLook {
    /** 0.5 for the hand the app plays when the user plays exactly one hand, else 1. */
    fun noteAlpha(userHands: UserHands, hand: com.fewz.midi.Hand): Float = when (userHands) {
        UserHands.RIGHT -> if (hand == com.fewz.midi.Hand.LEFT) 0.5f else 1f
        UserHands.LEFT -> if (hand == com.fewz.midi.Hand.RIGHT) 0.5f else 1f
        else -> 1f
    }
}
