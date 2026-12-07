package ab.systema.offlinedynamicisland.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class IslandPet(
    private val host: View
) {

    private enum class Mood {
        AWAKE,
        BLINK,
        SLEEP,
        HAPPY
    }

    companion object {

        private const val BLINK_INTERVAL = 4000L
        private const val BLINK_DURATION = 150L
        private const val SLEEP_AFTER = 35000L
        private const val HAPPY_DURATION = 1500L


    }

    private val context =
        host.context.applicationContext

    private val paint = Paint().apply {
        isAntiAlias = false
    }

    private var mood = Mood.AWAKE

    private var attached = false
    private var interactive = false
    private var idle = true

    private var settings =
        IslandGeometryState.petSettings.value

    private var settingsJob: Job? = null

    private var awakeSince = 0L
    private var nextBlink = 0L
    private var blinkUntil = 0L
    private var happyUntil = 0L

    private val tick = Runnable {
        refresh()
    }

    private val screenReceiver =
        object : BroadcastReceiver() {

            override fun onReceive(
                context: Context?,
                intent: Intent?
            ) {

                when (intent?.action) {

                    Intent.ACTION_SCREEN_ON -> {
                        interactive = true
                        wake()
                    }

                    Intent.ACTION_SCREEN_OFF -> {
                        interactive = false
                        host.removeCallbacks(tick)
                    }
                }
            }
        }

    @Suppress("DEPRECATION")
    fun attach() {

        if (attached) return

        val power = context.getSystemService(
            Context.POWER_SERVICE
        ) as PowerManager

        interactive = power.isInteractive

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }

        if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.TIRAMISU
        ) {
            context.registerReceiver(
                screenReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            context.registerReceiver(
                screenReceiver,
                filter
            )
        }

        attached = true

        settings =
            IslandGeometryState.petSettings.value

        settingsJob = CoroutineScope(
            Dispatchers.Main.immediate
        ).launch {

            IslandGeometryState.petSettings.collect { updated ->

                if (settings != updated) {

                    settings = updated

                    if (settings.enabled) {

                        wake()

                    } else {

                        host.removeCallbacks(tick)
                    }

                    host.invalidate()
                }
            }
        }

        wake()
    }

    fun detach() {

        settingsJob?.cancel()
        settingsJob = null

        host.removeCallbacks(tick)

        if (!attached) return

        attached = false

        context.unregisterReceiver(screenReceiver)
    }

    fun setIdle(value: Boolean) {

        if (idle == value) return

        idle = value

        if (idle) {

            wake(happy = true)

        } else {

            host.removeCallbacks(tick)
        }
    }

    private fun wake(happy: Boolean = false) {

        val now = SystemClock.uptimeMillis()

        awakeSince = now
        nextBlink = now + BLINK_INTERVAL
        blinkUntil = 0L

        happyUntil = if (happy) {
            now + HAPPY_DURATION
        } else {
            0L
        }

        refresh()
    }

    private fun refresh() {

        host.removeCallbacks(tick)

        if (
            !attached ||
            !interactive ||
            !idle ||
            !settings.enabled
        ) {
            return
        }

        val now = SystemClock.uptimeMillis()

        val sleepAt = awakeSince + SLEEP_AFTER

        val delay: Long? = when {

            now < happyUntil -> {

                setMood(Mood.HAPPY)

                happyUntil - now
            }

            now >= sleepAt -> {

                setMood(Mood.SLEEP)

                null
            }

            now < blinkUntil -> {

                setMood(Mood.BLINK)

                blinkUntil - now
            }

            now >= nextBlink -> {

                blinkUntil = now + BLINK_DURATION
                nextBlink = now + BLINK_INTERVAL

                setMood(Mood.BLINK)

                BLINK_DURATION
            }

            else -> {

                setMood(Mood.AWAKE)

                minOf(
                    nextBlink - now,
                    sleepAt - now
                )
            }
        }

        if (delay != null) {

            host.postDelayed(
                tick,
                delay.coerceAtLeast(1L)
            )
        }
    }

    private fun setMood(value: Mood) {

        if (mood == value) return

        mood = value

        host.invalidate()
    }

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int
    ) {

        if (!settings.enabled) return

        val density =
            host.resources.displayMetrics.density

        val slotWidth =
            width / 2f - 12f * density

        if (slotWidth <= 0f) return

        val pixel = minOf(
            density * 1.8f,
            height / 18f,
            slotWidth / 18f
        )

        if (pixel < 0.8f) return

        val originX =
            (slotWidth - 16f * pixel) / 2f

        val originY =
            (height - 16f * pixel) / 2f

        fun rect(
            x: Int,
            y: Int,
            w: Int,
            h: Int,
            color: Int
        ) {

            paint.color = color

            canvas.drawRect(
                originX + x * pixel,
                originY + y * pixel,
                originX + (x + w) * pixel,
                originY + (y + h) * pixel,
                paint
            )
        }

        val outline = Color.rgb(112, 112, 112)
        val fur = Color.rgb(220, 220, 220)
        val shadow = Color.rgb(165, 165, 165)
        val light = Color.rgb(245, 245, 245)
        val eye = Color.rgb(25, 25, 25)
        val nose = Color.rgb(95, 95, 95)

        when (settings.kind) {

            IslandPetKind.CAT -> {

                // Pointed ears.

                rect(1, 0, 4, 6, outline)
                rect(11, 0, 4, 6, outline)

                rect(2, 1, 2, 4, fur)
                rect(12, 1, 2, 4, fur)

                rect(3, 3, 3, 4, shadow)
                rect(10, 3, 3, 4, shadow)

                // Face silhouette.

                rect(2, 4, 12, 10, outline)
                rect(1, 6, 14, 6, outline)
                rect(4, 13, 8, 2, outline)

                // Face lighting.

                rect(3, 4, 10, 9, fur)
                rect(2, 6, 12, 5, fur)
                rect(4, 13, 8, 1, shadow)

                rect(4, 5, 8, 1, light)

                // Cheeks and whiskers.

                rect(2, 10, 3, 2, shadow)
                rect(11, 10, 3, 2, shadow)

                rect(2, 9, 2, 1, outline)
                rect(12, 9, 2, 1, outline)

                rect(2, 12, 2, 1, outline)
                rect(12, 12, 2, 1, outline)
            }

            IslandPetKind.DOG -> {

                // Head and hanging ears.

                rect(4, 1, 8, 3, outline)
                rect(2, 3, 12, 10, outline)

                rect(0, 4, 4, 9, outline)
                rect(12, 4, 4, 9, outline)

                rect(1, 4, 3, 8, shadow)
                rect(12, 4, 3, 8, shadow)

                rect(1, 5, 1, 5, fur)
                rect(14, 5, 1, 5, fur)

                // Face.

                rect(5, 2, 6, 3, fur)
                rect(4, 4, 8, 10, fur)
                rect(5, 14, 6, 1, shadow)

                // Spot around one eye.

                rect(9, 4, 3, 5, shadow)

                rect(5, 3, 4, 1, light)
            }
        }

        // Muzzle.

        rect(5, 10, 6, 3, light)
        rect(7, 10, 2, 1, nose)

        // Animated eyes.

        when (mood) {

            Mood.AWAKE -> {

                rect(4, 7, 2, 3, eye)
                rect(10, 7, 2, 3, eye)

                rect(4, 7, 1, 1, light)
                rect(10, 7, 1, 1, light)
            }

            Mood.BLINK,
            Mood.SLEEP -> {

                rect(4, 8, 3, 1, eye)
                rect(9, 8, 3, 1, eye)
            }

            Mood.HAPPY -> {

                rect(4, 8, 1, 1, eye)
                rect(5, 7, 1, 1, eye)
                rect(6, 8, 1, 1, eye)

                rect(9, 8, 1, 1, eye)
                rect(10, 7, 1, 1, eye)
                rect(11, 8, 1, 1, eye)
            }
        }

        // Mouth and individual reaction.

        rect(7, 12, 2, 1, nose)

        if (
            settings.kind == IslandPetKind.DOG &&
            mood == Mood.HAPPY
        ) {

            rect(7, 13, 2, 2, shadow)
        }

        drawReaction(
            canvas,
            width,
            height,
            density
        )
    }

    private fun drawReaction(
        canvas: Canvas,
        width: Int,
        height: Int,
        density: Float
    ) {

        if (width < 100f * density) return

        val symbol = when (mood) {

            Mood.SLEEP -> "zZ"

            Mood.HAPPY -> "♡"

            else -> return
        }

        paint.isAntiAlias = true
        paint.color = Color.LTGRAY
        paint.textAlign = Paint.Align.CENTER

        paint.textSize = minOf(
            12f * density,
            height * 0.45f
        )

        canvas.drawText(
            symbol,
            width * 0.78f,
            height / 2f -
                (paint.ascent() + paint.descent()) / 2f,
            paint
        )

        paint.isAntiAlias = false
    }
}
