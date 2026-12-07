package ab.systema.offlinedynamicisland.music

import android.graphics.Bitmap
import android.os.SystemClock
import android.media.session.MediaController
import android.media.session.PlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MusicTrack(
    val packageName: String,
    val title: String,
    val artist: String,
    val album: String,
    val artwork: Bitmap?,
    val playing: Boolean,
    val duration: Long,
    val position: Long,
    val actions: Long,
    val positionUpdatedAt: Long =
        SystemClock.elapsedRealtime(),
    val playbackSpeed: Float = 1f
) {

    fun estimatedPosition(): Long {

        val elapsed = (
            SystemClock.elapsedRealtime() -
                positionUpdatedAt
        ).coerceAtLeast(0L)

        val estimated = if (playing) {
            position + (
                elapsed * playbackSpeed.toDouble()
            ).toLong()
        } else {
            position
        }

        return if (duration > 0) {
            estimated.coerceIn(0L, duration)
        } else {
            estimated.coerceAtLeast(0L)
        }
    }

    fun supports(action: Long): Boolean {
        return actions and action != 0L
    }
}

object MusicState {

    private val _track =
        MutableStateFlow<MusicTrack?>(null)

    val track = _track.asStateFlow()

    private val _connected =
        MutableStateFlow(false)

    val connected = _connected.asStateFlow()

    private var controller: MediaController? = null

    internal fun setConnected(value: Boolean) {
        _connected.value = value
    }

    internal fun update(
        controller: MediaController?,
        track: MusicTrack?
    ) {
        this.controller = controller
        _track.value = track
    }

    fun togglePlayback() {

        val current = _track.value ?: return

        val controls =
            controller?.transportControls ?: return

        if (current.playing) {

            if (
                current.supports(PlaybackState.ACTION_PAUSE) ||
                current.supports(PlaybackState.ACTION_PLAY_PAUSE)
            ) {
                controls.pause()
            }

        } else {

            if (
                current.supports(PlaybackState.ACTION_PLAY) ||
                current.supports(PlaybackState.ACTION_PLAY_PAUSE)
            ) {
                controls.play()
            }
        }
    }

    fun next() {

        if (
            _track.value?.supports(
                PlaybackState.ACTION_SKIP_TO_NEXT
            ) == true
        ) {
            controller?.transportControls?.skipToNext()
        }
    }

    fun previous() {

        if (
            _track.value?.supports(
                PlaybackState.ACTION_SKIP_TO_PREVIOUS
            ) == true
        ) {
            controller?.transportControls?.skipToPrevious()
        }
    }

    fun seekTo(position: Long) {

        val current = _track.value ?: return

        if (
            current.duration > 0 &&
            current.supports(PlaybackState.ACTION_SEEK_TO)
        ) {
            controller?.transportControls?.seekTo(
                position.coerceIn(0L, current.duration)
            )
        }
    }
}
