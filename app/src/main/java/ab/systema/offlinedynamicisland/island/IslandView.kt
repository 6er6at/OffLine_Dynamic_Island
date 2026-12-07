package ab.systema.offlinedynamicisland.island

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.media.session.PlaybackState
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import ab.systema.offlinedynamicisland.music.MusicState
import kotlin.math.sin
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import ab.systema.offlinedynamicisland.devices.AudioAccessory
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import ab.systema.offlinedynamicisland.music.MusicTrack
import android.util.TypedValue
import android.view.View
import android.view.Surface
import kotlin.math.roundToInt

class IslandView(context: Context) : View(context) {

    private var state: IslandState = IslandState.Idle

    private val pet = IslandPet(this)

    private var phoneBatteryLevel: Int? = null

    private var accessories =
        emptyList<AudioAccessory>()

    fun updateAccessories(
        devices: List<AudioAccessory>
    ) {

        if (accessories == devices) return

        accessories = devices

        Log.d(
            "DynamicDevices",
            "IslandView accessories=" + devices.size
        )

        invalidate()
    }

    fun updatePhoneBattery(level: Int?) {

        if (phoneBatteryLevel == level) return

        phoneBatteryLevel = level

        invalidate()
    }

    private val musicPaint = Paint(
        Paint.ANTI_ALIAS_FLAG or
            Paint.FILTER_BITMAP_FLAG
    )

    private val artworkPath = Path()

    private val artworkRect = RectF()

    private val artworkSource = Rect()

    private val playerTextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG)

    private val powerManager =
        context.getSystemService(
            Context.POWER_SERVICE
        ) as PowerManager

    private val frameTick = Runnable {

        if (
            state is IslandState.Music &&
            isShown &&
            powerManager.isInteractive
        ) {
            invalidate()
        }
    }

    var onMusicScreenOff: (() -> Unit)? = null

    private var screenReceiverRegistered = false

    private val screenReceiver =
        object : BroadcastReceiver() {

            override fun onReceive(
                context: Context?,
                intent: Intent?
            ) {

                when (intent?.action) {

                    Intent.ACTION_SCREEN_OFF -> {

                        removeCallbacks(frameTick)

                        onMusicScreenOff?.invoke()
                    }

                    Intent.ACTION_SCREEN_ON -> {
                        invalidate()
                    }
                }
            }
        }

    private var musicTouch = 0

    private var seekPreview: Long? = null

    private var pendingSeek: Long? = null

    private var pendingSeekUntil = 0L

    private data class PlayerLayout(
        val top: Float,
        val artworkSize: Float,
        val seekY: Float,
        val controlsY: Float,
        val left: Float,
        val right: Float,
        val center: Float,
        val buttonSpacing: Float
    )

    private var displayRotation = Surface.ROTATION_0

    private val drawingWidth: Int
        get() = if (
            IslandRotation.swapsAxes(displayRotation)
        ) height else width

    private val drawingHeight: Int
        get() = if (
            IslandRotation.swapsAxes(displayRotation)
        ) width else height

    fun setPhysicalRotation(rotation: Int) {

        if (displayRotation == rotation) return

        displayRotation = rotation

        invalidate()
    }

    var contentOpacity = 0f
        private set

    private val paint = Paint(
        Paint.ANTI_ALIAS_FLAG
    )

    fun showState(newState: IslandState) {

        val oldMusic = state as? IslandState.Music

        val newMusic = newState as? IslandState.Music

        if (
            newMusic == null ||
            !newMusic.expanded ||
            oldMusic == null ||
            oldMusic.track.packageName !=
                newMusic.track.packageName ||
            oldMusic.track.title !=
                newMusic.track.title ||
            oldMusic.track.artist !=
                newMusic.track.artist
        ) {

            musicTouch = 0
            seekPreview = null
            pendingSeek = null
            pendingSeekUntil = 0L
        }

        removeCallbacks(frameTick)

        state = newState

        pet.setIdle(newState == IslandState.Idle)

        contentDescription = when (newState) {

            is IslandState.Music ->
                newState.track.title +
                    ", " + newState.track.artist

            IslandState.Idle ->
                "Dynamic Island. Открыть панель устройств"

            is IslandState.BatteryDetails ->
                newState.batteryLevel?.let { "Аккумулятор: $it%" } ?: "Аккумулятор: нет данных"

            is IslandState.Charging ->
                "Зарядка ${newState.batteryLevel}%"
        }

        invalidate()
    }

    fun setContentOpacity(value: Float) {

        contentOpacity = value.coerceIn(0f, 1f)

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {

        super.onDraw(canvas)

        if (
            contentOpacity <= 0f &&
            state != IslandState.Idle
        ) return

        val checkpoint = canvas.save()

        when (displayRotation) {

            Surface.ROTATION_90 -> {

                canvas.translate(0f, height.toFloat())
                canvas.rotate(-90f)
            }

            Surface.ROTATION_180 -> {

                canvas.translate(
                    width.toFloat(),
                    height.toFloat()
                )

                canvas.rotate(180f)
            }

            Surface.ROTATION_270 -> {

                canvas.translate(width.toFloat(), 0f)
                canvas.rotate(90f)
            }
        }

        when (val current = state) {

            is IslandState.Music -> {

                if (
                    current.expanded &&
                    playerLayout(current) != null
                ) {

                    drawExpandedMusic(canvas, current)

                } else {

                    drawMusic(canvas, current.track)
                }
            }

            IslandState.Idle -> {

                pet.draw(
                    canvas,
                    drawingWidth,
                    drawingHeight
                )
            }

            is IslandState.BatteryDetails -> {
                drawBatteryDetails(canvas, current)
            }

            is IslandState.Charging -> {
                drawCharging(
                    canvas,
                    current.batteryLevel
                )
            }
        }

        canvas.restoreToCount(checkpoint)

        removeCallbacks(frameTick)

        val music = state as? IslandState.Music

        if (
            music?.track?.playing == true &&
            isShown &&
            windowVisibility == View.VISIBLE &&
            powerManager.isInteractive
        ) {

            postDelayed(frameTick, 83L)
        }
    }

    private fun drawMusic(
        canvas: Canvas,
        track: MusicTrack,
        w: Float = drawingWidth.toFloat(),
        h: Float = drawingHeight.toFloat()
    ) {

        val density = resources.displayMetrics.density

        val cameraGap = 12f * density

        val slotWidth = w / 2f - cameraGap

        val size = minOf(
            h - 8f * density,
            slotWidth - 6f * density,
            32f * density
        )

        if (size < 4f * density) return

        val opacity =
            (contentOpacity * 255).roundToInt()

        // Left side: real album artwork.

        val left = (slotWidth - size) / 2f
        val top = (h - size) / 2f

        artworkRect.set(
            left,
            top,
            left + size,
            top + size
        )

        drawMusicArtwork(
            canvas,
            track,
            opacity
        )

        // Right side: playback indicator.

        val centerX = w - slotWidth / 2f

        val step = minOf(
            4f * density,
            slotWidth / 7f
        )

        val barWidth = step * 0.56f

        musicPaint.color = Color.LTGRAY
        musicPaint.alpha = opacity

        for (index in 0 until 5) {

            val phase =
                (SystemClock.uptimeMillis() % 1800L) /
                    1800.0 * Math.PI * 2.0

            val wave = sin(
                phase * 2.0 + index * 1.35
            )

            val fraction = if (track.playing) {

                (0.58 + wave * 0.36).toFloat()

            } else {

                0.18f
            }

            val barHeight = size * 0.75f * fraction

            val x = centerX + (index - 2) * step

            canvas.drawRoundRect(
                x - barWidth / 2f,
                (h - barHeight) / 2f,
                x + barWidth / 2f,
                (h + barHeight) / 2f,
                barWidth / 2f,
                barWidth / 2f,
                musicPaint
            )
        }
    }

    private fun drawMusicArtwork(
        canvas: Canvas,
        track: MusicTrack,
        opacity: Int
    ) {

        val size = artworkRect.width()

        val radius = size * 0.22f

        val artwork = track.artwork

        if (artwork != null && !artwork.isRecycled) {

            val crop = minOf(
                artwork.width,
                artwork.height
            )

            val sourceX =
                (artwork.width - crop) / 2

            val sourceY =
                (artwork.height - crop) / 2

            artworkSource.set(
                sourceX,
                sourceY,
                sourceX + crop,
                sourceY + crop
            )

            artworkPath.reset()

            artworkPath.addRoundRect(
                artworkRect,
                radius,
                radius,
                Path.Direction.CW
            )

            val checkpoint = canvas.save()

            canvas.clipPath(artworkPath)

            musicPaint.color = Color.WHITE
            musicPaint.alpha = opacity

            canvas.drawBitmap(
                artwork,
                artworkSource,
                artworkRect,
                musicPaint
            )

            canvas.restoreToCount(checkpoint)

        } else {

            musicPaint.color =
                Color.rgb(55, 55, 55)

            musicPaint.alpha = opacity

            canvas.drawRoundRect(
                artworkRect,
                radius,
                radius,
                musicPaint
            )

            musicPaint.color = Color.WHITE
            musicPaint.alpha = opacity
            musicPaint.textAlign = Paint.Align.CENTER
            musicPaint.textSize = size * 0.65f

            canvas.drawText(
                "♪",
                artworkRect.centerX(),
                artworkRect.centerY() -
                    (musicPaint.ascent() +
                        musicPaint.descent()) / 2f,
                musicPaint
            )
        }
    }

    private fun playerLayout(
        music: IslandState.Music
    ): PlayerLayout? {

        val d = resources.displayMetrics.density

        val w = drawingWidth.toFloat()
        val h = drawingHeight.toFloat()

        val reserved =
            music.reservedHeight * d

        val top = if (music.opensUp) {
            10f * d
        } else {
            reserved + 5f * d
        }

        val bottom = if (music.opensUp) {
            h - reserved - 5f * d
        } else {
            h - 10f * d
        }

        val available = bottom - top

        if (
            w < 210f * d ||
            available < 157f * d
        ) return null

        val art = minOf(
            48f * d,
            available * 0.36f
        )

        return PlayerLayout(
            top = top,
            artworkSize = art,
            seekY = top + art + 17f * d,
            controlsY = bottom - 56f * d,
            left = 18f * d,
            right = w - 18f * d,
            center = w / 2f,
            buttonSpacing = minOf(
                68f * d,
                w / 4f
            )
        )
    }

    private fun drawExpandedMusic(
        canvas: Canvas,
        music: IslandState.Music
    ) {

        val layout = playerLayout(music) ?: return

        val track = music.track

        val d = resources.displayMetrics.density

        val w = drawingWidth.toFloat()
        val h = drawingHeight.toFloat()

        val opacity =
            (contentOpacity * 255).roundToInt()

        // Keep the physical camera area empty.
        // Do not render the compact player here.

        // Album artwork.

        artworkRect.set(
            layout.left,
            layout.top,
            layout.left + layout.artworkSize,
            layout.top + layout.artworkSize
        )

        drawMusicArtwork(
            canvas,
            track,
            opacity
        )

        val textX =
            artworkRect.right + 11f * d

        val textWidth =
            layout.right - textX

        drawPlayerText(
            canvas,
            track.title,
            textX,
            layout.top + 18f * d,
            textWidth,
            15f * d,
            Color.WHITE,
            true
        )

        drawPlayerText(
            canvas,
            track.artist.ifBlank { "Исполнитель" },
            textX,
            layout.top + 36f * d,
            textWidth,
            12f * d,
            Color.LTGRAY
        )

        // Playback progress.

        val now = SystemClock.elapsedRealtime()

        val position = seekPreview
            ?: pendingSeek?.takeIf {
                now < pendingSeekUntil
            }
            ?: track.estimatedPosition()

        val ratio = if (track.duration > 0L) {

            (
                position.toDouble() /
                    track.duration
            ).toFloat().coerceIn(0f, 1f)

        } else {

            0f
        }

        val progressX = layout.left +
            (layout.right - layout.left) * ratio

        musicPaint.color =
            Color.rgb(65, 65, 65)

        musicPaint.alpha = opacity

        canvas.drawRoundRect(
            layout.left,
            layout.seekY - 2f * d,
            layout.right,
            layout.seekY + 2f * d,
            2f * d,
            2f * d,
            musicPaint
        )

        musicPaint.color = Color.WHITE
        musicPaint.alpha = opacity

        canvas.drawRoundRect(
            layout.left,
            layout.seekY - 2f * d,
            progressX,
            layout.seekY + 2f * d,
            2f * d,
            2f * d,
            musicPaint
        )

        if (
            track.duration > 0L &&
            track.supports(
                PlaybackState.ACTION_SEEK_TO
            )
        ) {

            canvas.drawCircle(
                progressX,
                layout.seekY,
                4.5f * d,
                musicPaint
            )
        }

        drawPlayerText(
            canvas,
            formatTime(position),
            layout.left,
            layout.seekY + 17f * d,
            90f * d,
            10f * d,
            Color.LTGRAY
        )

        val duration = if (track.duration > 0) {
            formatTime(track.duration)
        } else {
            "—"
        }

        playerTextPaint.textSize = 10f * d
        playerTextPaint.isFakeBoldText = false

        drawPlayerText(
            canvas,
            duration,
            layout.right -
                playerTextPaint.measureText(duration),
            layout.seekY + 17f * d,
            90f * d,
            10f * d,
            Color.LTGRAY
        )

        // Previous, play/pause, next.

        drawTransportButton(
            canvas,
            layout.center - layout.buttonSpacing,
            layout.controlsY,
            0,
            track.supports(
                PlaybackState.ACTION_SKIP_TO_PREVIOUS
            ),
            track.playing
        )

        val canToggle = track.supports(
            if (track.playing) {
                PlaybackState.ACTION_PAUSE
            } else {
                PlaybackState.ACTION_PLAY
            }
        ) || track.supports(
            PlaybackState.ACTION_PLAY_PAUSE
        )

        drawTransportButton(
            canvas,
            layout.center,
            layout.controlsY,
            1,
            canToggle,
            track.playing
        )

        drawTransportButton(
            canvas,
            layout.center + layout.buttonSpacing,
            layout.controlsY,
            2,
            track.supports(
                PlaybackState.ACTION_SKIP_TO_NEXT
            ),
            track.playing
        )
        // Device battery footer.

        val footerY =
            layout.controlsY + 32f * d

        musicPaint.color = Color.rgb(55, 55, 55)
        musicPaint.alpha = opacity

        musicPaint.strokeWidth = d

        canvas.drawLine(
            layout.left,
            footerY,
            layout.right,
            footerY,
            musicPaint
        )

        val phone = phoneBatteryLevel
            ?.let { "$it%" } ?: "—"

        val accessory = accessories.firstOrNull()

        val columnWidth =
            (layout.right - layout.left) / 2f

        drawPlayerText(
            canvas,
            "Телефон $phone",
            layout.left,
            footerY + 16f * d,
            columnWidth - 5f * d,
            11f * d,
            Color.LTGRAY
        )

        if (accessory != null) {

            val level = accessory.battery
                ?.let {
                    if (accessory.approximate) {
                        "≈$it%"
                    } else {
                        "$it%"
                    }
                } ?: "—"

            drawPlayerText(
                canvas,
                "${accessory.name} $level",
                layout.left + columnWidth,
                footerY + 16f * d,
                columnWidth,
                11f * d,
                Color.WHITE
            )
        }

    }

    private fun drawPlayerText(
        canvas: Canvas,
        text: String,
        x: Float,
        baseline: Float,
        availableWidth: Float,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) {

        if (availableWidth <= 0f) return

        playerTextPaint.textSize = size
        playerTextPaint.color = color
        playerTextPaint.isFakeBoldText = bold

        playerTextPaint.alpha =
            (contentOpacity * 255).roundToInt()

        val trimmed = TextUtils.ellipsize(
            text,
            playerTextPaint,
            availableWidth,
            TextUtils.TruncateAt.END
        ).toString()

        canvas.drawText(
            trimmed,
            x,
            baseline,
            playerTextPaint
        )
    }

    private fun formatTime(
        milliseconds: Long
    ): String {

        val seconds =
            milliseconds.coerceAtLeast(0L) / 1000L

        val minutes = seconds / 60L

        return "$minutes:" +
            (seconds % 60L)
                .toString()
                .padStart(2, '0')
    }

    private fun drawTransportButton(
        canvas: Canvas,
        x: Float,
        y: Float,
        type: Int,
        enabled: Boolean,
        playing: Boolean
    ) {

        val d = resources.displayMetrics.density

        val alpha = (
            contentOpacity *
                if (enabled) 255f else 75f
        ).roundToInt()

        musicPaint.color = Color.WHITE
        musicPaint.alpha = alpha

        if (type == 1) {

            canvas.drawCircle(
                x,
                y,
                21f * d,
                musicPaint
            )

            musicPaint.color = Color.BLACK
            musicPaint.alpha = alpha

            if (playing) {

                canvas.drawRoundRect(
                    x - 6f * d,
                    y - 8f * d,
                    x - 2f * d,
                    y + 8f * d,
                    d,
                    d,
                    musicPaint
                )

                canvas.drawRoundRect(
                    x + 2f * d,
                    y - 8f * d,
                    x + 6f * d,
                    y + 8f * d,
                    d,
                    d,
                    musicPaint
                )

                return
            }
        }

        val direction = if (type == 0) {
            -1f
        } else {
            1f
        }

        artworkPath.reset()

        artworkPath.moveTo(
            x - 6f * d * direction,
            y - 8f * d
        )

        artworkPath.lineTo(
            x + 7f * d * direction,
            y
        )

        artworkPath.lineTo(
            x - 6f * d * direction,
            y + 8f * d
        )

        artworkPath.close()

        canvas.drawPath(
            artworkPath,
            musicPaint
        )

        if (type != 1) {

            val barX =
                x + 9f * d * direction

            canvas.drawRoundRect(
                barX - 1.5f * d,
                y - 8f * d,
                barX + 1.5f * d,
                y + 8f * d,
                d,
                d,
                musicPaint
            )
        }
    }

    fun handleMusicTouch(
        event: MotionEvent
    ): Boolean {

        val music = state as? IslandState.Music
            ?: return false

        if (!music.expanded) return false

        val layout = playerLayout(music)
            ?: return false

        val d = resources.displayMetrics.density

        // Convert screen-local touch into
        // physical island coordinates.

        val (x, y) = when (displayRotation) {

            Surface.ROTATION_90 ->
                (height - event.y) to event.x

            Surface.ROTATION_180 ->
                (width - event.x) to
                    (height - event.y)

            Surface.ROTATION_270 ->
                event.y to (width - event.x)

            else -> event.x to event.y
        }

        val track = music.track

        val canSeek =
            track.duration > 0L &&
                track.supports(
                    PlaybackState.ACTION_SEEK_TO
                )

        fun targetAt(): Int {

            if (
                canSeek &&
                kotlin.math.abs(
                    y - layout.seekY
                ) <= 12f * d &&
                x >= layout.left - 8f * d &&
                x <= layout.right + 8f * d
            ) return 2

            if (
                kotlin.math.abs(
                    y - layout.controlsY
                ) <= 24f * d
            ) {

                if (
                    kotlin.math.abs(
                        x - layout.center
                    ) <= 24f * d
                ) return 4

                if (
                    kotlin.math.abs(
                        x - (
                            layout.center -
                                layout.buttonSpacing
                            )
                    ) <= 24f * d
                ) return 3

                if (
                    kotlin.math.abs(
                        x - (
                            layout.center +
                                layout.buttonSpacing
                            )
                    ) <= 24f * d
                ) return 5
            }

            return 1
        }

        fun positionAt(): Long {

            val ratio = (
                (x - layout.left) /
                    (layout.right - layout.left)
            ).coerceIn(0f, 1f)

            return (
                track.duration * ratio.toDouble()
            ).toLong()
        }

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {

                musicTouch = targetAt()

                if (musicTouch == 2) {

                    seekPreview = positionAt()

                    invalidate()
                }

                return true
            }

            MotionEvent.ACTION_MOVE -> {

                if (musicTouch == 2 && canSeek) {

                    seekPreview = positionAt()

                    invalidate()
                }

                return true
            }

            MotionEvent.ACTION_UP -> {

                val target = musicTouch

                musicTouch = 0

                if (target == 2 && canSeek) {

                    val position = positionAt()

                    pendingSeek = position

                    pendingSeekUntil =
                        SystemClock.elapsedRealtime() +
                            1500L

                    MusicState.seekTo(position)

                    postInvalidateDelayed(1500L)

                } else if (target == targetAt()) {

                    when (target) {

                        1 -> performClick()

                        3 -> MusicState.previous()

                        4 -> MusicState.togglePlayback()

                        5 -> MusicState.next()
                    }
                }

                seekPreview = null

                invalidate()

                return true
            }

            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_POINTER_DOWN -> {

                musicTouch = 0
                seekPreview = null

                invalidate()

                return true
            }

            else -> return true
        }
    }

    private fun drawCharging(
        canvas: Canvas,
        batteryLevel: Int
    ) {

        val density = resources.displayMetrics.density

        val padding = 14f * density
        val centerGap = 30f * density

        val leftText = "Зарядка"
        val rightText = "$batteryLevel%"

        paint.textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            12f,
            resources.displayMetrics
        )

        val requiredWidth =
            paint.measureText(leftText) +
            paint.measureText(rightText) +
            padding * 2 +
            centerGap

        if (drawingWidth < requiredWidth) return

        val baseline = drawingHeight / 2f -
            (paint.ascent() + paint.descent()) / 2f

        paint.color = Color.WHITE
        paint.alpha = (contentOpacity * 255).roundToInt()

        paint.textAlign = Paint.Align.LEFT

        canvas.drawText(
            leftText,
            padding,
            baseline,
            paint
        )

        paint.color = Color.rgb(52, 199, 89)
        paint.alpha = (contentOpacity * 255).roundToInt()

        paint.textAlign = Paint.Align.RIGHT

        canvas.drawText(
            rightText,
            drawingWidth - padding,
            baseline,
            paint
        )
    }

    private fun drawBatteryDetails(
        canvas: Canvas,
        details: IslandState.BatteryDetails
    ) {

        val density = resources.displayMetrics.density

        if (drawingHeight < 80f * density ||
            drawingWidth < 140f * density
        ) return

        val padding = 18f * density

        val accessory = accessories.firstOrNull()

        val panelHeight = if (accessory != null) {
            drawingHeight - 28f * density
        } else {
            drawingHeight.toFloat()
        }

        val opacity =
            (contentOpacity * 255).roundToInt()

        val percent = details.batteryLevel
            ?.let { "$it%" } ?: "—"

        val status = when (details.plugged) {

            true -> "От сети"

            false -> "От батареи"

            null -> "Нет данных"
        }

        paint.textAlign = Paint.Align.LEFT

        paint.textSize = 12f * density
        paint.color = Color.LTGRAY
        paint.alpha = opacity

        canvas.drawText(
            "Аккумулятор",
            padding,
            panelHeight * 0.46f,
            paint
        )

        paint.textSize = 32f * density
        paint.color = Color.WHITE
        paint.alpha = opacity

        canvas.drawText(
            percent,
            padding,
            panelHeight * 0.82f,
            paint
        )

        val percentWidth = paint.measureText(percent)

        paint.textSize = 12f * density

        if (
            percentWidth +
            paint.measureText(status) +
            padding * 3 < drawingWidth
        ) {

            paint.textAlign = Paint.Align.RIGHT

            paint.color = if (details.plugged == true) {
                Color.rgb(52, 199, 89)
            } else {
                Color.LTGRAY
            }

            paint.alpha = opacity

            canvas.drawText(
                status,
                drawingWidth - padding,
                panelHeight * 0.82f,
                paint
            )
        }
        if (accessory != null) {

            val level = accessory.battery
                ?.let {
                    if (accessory.approximate) {
                        "≈$it%"
                    } else {
                        "$it%"
                    }
                } ?: "—"

            drawPlayerText(
                canvas,
                "${accessory.name} $level",
                padding,
                drawingHeight - 12f * density,
                drawingWidth - padding * 2,
                12f * density,
                Color.WHITE
            )
        }
    }

    override fun onAttachedToWindow() {

        super.onAttachedToWindow()

        pet.attach()

        if (!screenReceiverRegistered) {

            val filter = IntentFilter().apply {

                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }

            if (
                Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.TIRAMISU
            ) {

                context.registerReceiver(
                    screenReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                )

            } else {

                @Suppress("DEPRECATION")
                context.registerReceiver(
                    screenReceiver,
                    filter
                )
            }

            screenReceiverRegistered = true
        }
    }

    override fun onDetachedFromWindow() {

        removeCallbacks(frameTick)

        if (screenReceiverRegistered) {

            context.unregisterReceiver(
                screenReceiver
            )

            screenReceiverRegistered = false
        }

        onMusicScreenOff = null

        pet.detach()

        super.onDetachedFromWindow()
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }
}
