package ab.systema.offlinedynamicisland.music

import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.service.notification.NotificationListenerService
import kotlin.math.roundToInt

class MusicSessionListener :
    NotificationListenerService() {

    private lateinit var manager: MediaSessionManager

    private val handler = Handler(Looper.getMainLooper())

    private val controllers =
        linkedMapOf<MediaSession.Token, MediaController>()

    private val callbacks =
        mutableMapOf<MediaSession.Token, MediaController.Callback>()

    private var listening = false

    private var selectedToken: MediaSession.Token? = null

    private val component: ComponentName
        get() = ComponentName(
            this,
            MusicSessionListener::class.java
        )

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener {
            sessions ->
            updateSessions(sessions.orEmpty())
        }

    override fun onListenerConnected() {

        super.onListenerConnected()

        Log.d("DynamicMusic", "Listener connected")

        if (listening) return

        manager = getSystemService(
            MEDIA_SESSION_SERVICE
        ) as MediaSessionManager

        try {

            manager.addOnActiveSessionsChangedListener(
                sessionsListener,
                component,
                handler
            )

            listening = true

            MusicState.setConnected(true)

            updateSessions(
                manager.getActiveSessions(component)
            )

        } catch (e: SecurityException) {

            Log.e(
                "DynamicMusic",
                "Media session access denied",
                e
            )

            releaseSessions()
        }
    }

    private fun updateSessions(
        sessions: List<MediaController>
    ) {

        if (!listening) return

        Log.d(
            "DynamicMusic",
            "Active sessions: " + sessions.size
        )

        sessions.forEach { session ->

            Log.d(
                "DynamicMusic",
                "Package=" + session.packageName +
                    ", state=" + session.playbackState?.state +
                    ", metadata=" + (session.metadata != null)
            )
        }

        val tokens = sessions.map {
            it.sessionToken
        }.toSet()

        controllers.keys.toList().forEach { token ->

            if (token !in tokens) {
                removeController(token)
            }
        }

        sessions.forEach { controller ->

            val token = controller.sessionToken

            if (token !in controllers) {

                val callback =
                    object : MediaController.Callback() {

                        override fun onMetadataChanged(
                            metadata: MediaMetadata?
                        ) {
                            refresh()
                        }

                        override fun onPlaybackStateChanged(
                            state: PlaybackState?
                        ) {
                            refresh()
                        }

                        override fun onSessionDestroyed() {

                            removeController(token)

                            refresh()
                        }
                    }

                controllers[token] = controller

                callbacks[token] = callback

                controller.registerCallback(
                    callback,
                    handler
                )
            }
        }

        refresh()
    }

    private fun removeController(
        token: MediaSession.Token
    ) {

        val controller = controllers.remove(token)

        val callback = callbacks.remove(token)

        if (controller != null && callback != null) {
            controller.unregisterCallback(callback)
        }
    }

    private fun refresh() {

        if (!listening) return

        val available = controllers.values.filter {
            it.metadata != null
        }

        val controller = available.firstOrNull {

            it.playbackState?.state ==
                PlaybackState.STATE_PLAYING

        } ?: available.firstOrNull {

            // Keep the current session during pause,
            // buffering and other temporary states.

            it.sessionToken == selectedToken

        } ?: available.firstOrNull {

            it.playbackState?.state ==
                PlaybackState.STATE_PAUSED
        }

        Log.d(
            "DynamicMusic",
            "Selected controller: " +
                controller?.packageName
        )

        val metadata = controller?.metadata

        if (controller == null || metadata == null) {

            MusicState.update(null, null)

            return
        }

        val playback = controller.playbackState

        val artwork =
            metadata.getBitmap(
                MediaMetadata.METADATA_KEY_ALBUM_ART
            ) ?: metadata.getBitmap(
                MediaMetadata.METADATA_KEY_ART
            ) ?: metadata.getBitmap(
                MediaMetadata.METADATA_KEY_DISPLAY_ICON
            )

        val track = MusicTrack(

            packageName = controller.packageName,

            title = metadata.getString(
                MediaMetadata.METADATA_KEY_TITLE
            ) ?: metadata.description.title?.toString()
                ?: "Без названия",

            artist = metadata.getString(
                MediaMetadata.METADATA_KEY_ARTIST
            ) ?: "",

            album = metadata.getString(
                MediaMetadata.METADATA_KEY_ALBUM
            ) ?: "",

            artwork = artwork?.let {
                resizeArtwork(it)
            },

            playing = playback?.state ==
                PlaybackState.STATE_PLAYING,

            duration = metadata.getLong(
                MediaMetadata.METADATA_KEY_DURATION
            ),

            position = playback?.position
                ?.coerceAtLeast(0L) ?: 0L,

            actions = playback?.actions ?: 0L,

            positionUpdatedAt =
                playback?.lastPositionUpdateTime
                    ?.takeIf { it > 0L }
                    ?: SystemClock.elapsedRealtime(),

            playbackSpeed =
                playback?.playbackSpeed ?: 1f
        )

        selectedToken = controller.sessionToken

        MusicState.update(
            controller,
            track
        )

        Log.d(
            "DynamicMusic",
            "Track published: " + track.packageName +
                ", artwork=" + (track.artwork != null) +
                ", playing=" + track.playing
        )
    }

    private fun resizeArtwork(
        bitmap: Bitmap
    ): Bitmap {

        val maxSize = 256

        val largest =
            maxOf(bitmap.width, bitmap.height)

        if (largest <= maxSize) return bitmap

        val scale = maxSize.toFloat() / largest

        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale)
                .roundToInt().coerceAtLeast(1),
            (bitmap.height * scale)
                .roundToInt().coerceAtLeast(1),
            true
        )
    }

    private fun releaseSessions() {

        if (listening) {

            listening = false

            manager.removeOnActiveSessionsChangedListener(
                sessionsListener
            )
        }

        controllers.keys.toList().forEach {
            removeController(it)
        }

        selectedToken = null

        MusicState.update(null, null)
        MusicState.setConnected(false)
    }

    override fun onListenerDisconnected() {

        Log.d("DynamicMusic", "Listener disconnected")

        releaseSessions()

        super.onListenerDisconnected()
    }

    override fun onDestroy() {

        releaseSessions()

        super.onDestroy()
    }
}
