package com.fewz.midiplayer.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import com.fewz.midi.Song
import com.fewz.midi.SmfWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * Sound without a keyboard: the notes the app plays are written to a temporary `.mid` and played by
 * Android's [MediaPlayer] (system synth). Song time = the file's time, so [positionSeconds] is the song
 * time. Main-thread only, except [load] which does the file work off the main thread.
 *
 * Note: on [MediaPlayer], setting playback params with a speed != 0 *starts* playback, so speed is only
 * applied inside [start].
 */
class FallbackPlayer(context: Context) {
    private val dir = File(context.cacheDir, "playback").apply { mkdirs() }
    private var mp: MediaPlayer? = null
    private var ready = false
    private var loadedKey: Any? = null
    private var completed = false

    /** False after the system refused a speed change: the speed slider is then disabled. */
    var speedSupported: Boolean = true
        private set

    /** The player reached the end of the file (reset by [start]). */
    val isCompleted: Boolean get() = completed
    val isPlaying: Boolean get() = ready && (mp?.isPlaying == true)

    var onError: (() -> Unit)? = null

    val positionSeconds: Double
        get() = if (ready) (mp?.currentPosition ?: 0) / 1000.0 else 0.0

    /** True when [key] is the content already prepared (so [load] can be skipped). */
    fun isLoaded(key: Any) = ready && key == loadedKey

    /** Writes [song] to a temp file and prepares it. @return false when the system cannot play it. */
    suspend fun load(song: Song, key: Any): Boolean {
        release()
        val file = withContext(Dispatchers.IO) {
            File(dir, "play.mid").also { it.writeBytes(SmfWriter.write(song)) }
        }
        val player = MediaPlayer()
        mp = player
        completed = false
        player.setOnCompletionListener { completed = true }
        val ok = suspendCancellableCoroutine { cont ->
            player.setOnPreparedListener { if (cont.isActive) cont.resume(true) }
            player.setOnErrorListener { _, _, _ ->
                if (cont.isActive) cont.resume(false) else {
                    ready = false
                    onError?.invoke()
                }
                true
            }
            cont.invokeOnCancellation { player.release() }
            try {
                player.setDataSource(file.path)
                player.prepareAsync()
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(false)
            }
        }
        if (!ok || mp !== player) {
            if (mp === player) release()
            return false
        }
        ready = true
        loadedKey = key
        return true
    }

    /** Starts at [fromSeconds] with [speed] (1.0 = normal). @return false when it could not start. */
    fun start(fromSeconds: Double, speed: Float): Boolean {
        val player = mp ?: return false
        if (!ready) return false
        completed = false
        try {
            player.seekTo((fromSeconds * 1000).toInt())
            if (speedSupported) {
                try {
                    player.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
                    return true // this call also starts playback
                } catch (_: Exception) {
                    speedSupported = false
                }
            }
            player.start()
            return true
        } catch (_: Exception) {
            return false
        }
    }

    /** Changes the speed while playing. @return false when not supported (the caller falls back to 1.0). */
    fun setSpeed(speed: Float): Boolean {
        val player = mp ?: return false
        if (!speedSupported) return false
        return try {
            if (player.isPlaying) player.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
            true
        } catch (_: Exception) {
            speedSupported = false
            false
        }
    }

    fun pause() {
        try {
            if (ready && mp?.isPlaying == true) mp?.pause()
        } catch (_: Exception) {
        }
    }

    fun seekTo(seconds: Double) {
        try {
            if (ready) mp?.seekTo((seconds * 1000).toInt())
        } catch (_: Exception) {
        }
    }

    /** Forgets the prepared content (the notes changed); the next [load] starts from scratch. */
    fun release() {
        ready = false
        loadedKey = null
        completed = false
        try {
            mp?.release()
        } catch (_: Exception) {
        }
        mp = null
    }
}
