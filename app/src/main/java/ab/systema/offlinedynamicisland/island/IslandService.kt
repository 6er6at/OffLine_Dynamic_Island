package ab.systema.offlinedynamicisland.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import ab.systema.offlinedynamicisland.devices.BluetoothAudioMonitor
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.media.AudioDeviceCallback
import ab.systema.offlinedynamicisland.devices.AudioAccessoryState
import ab.systema.offlinedynamicisland.devices.DeviceBatteryProbe
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.os.BatteryManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import ab.systema.offlinedynamicisland.MainActivity
import ab.systema.offlinedynamicisland.music.MusicState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlin.math.roundToInt

class IslandService : Service() {

    private lateinit var windowManager: WindowManager

    private var audioManager: AudioManager? = null

    private var bluetoothMonitor:
        BluetoothAudioMonitor? = null

    private val audioCallback =
        object : AudioDeviceCallback() {

            override fun onAudioDevicesAdded(
                addedDevices: Array<out AudioDeviceInfo>
            ) {

                AudioAccessoryState.refresh(
                    this@IslandService
                )
            }

            override fun onAudioDevicesRemoved(
                removedDevices: Array<out AudioDeviceInfo>
            ) {

                AudioAccessoryState.refresh(
                    this@IslandService
                )
            }
        }

    private lateinit var displayManager: DisplayManager

    private var screenRotation = Surface.ROTATION_0

    private val displayListener =
        object : DisplayManager.DisplayListener {

            override fun onDisplayAdded(displayId: Int) = Unit

            override fun onDisplayRemoved(displayId: Int) = Unit

            override fun onDisplayChanged(displayId: Int) {

                if (displayId != Display.DEFAULT_DISPLAY) return

                val rotation = IslandRotation.current(
                    this@IslandService
                )

                if (rotation == screenRotation) return

                screenRotation = rotation

                snapSession.reset()

                dragStartGeometry = null
                dragPreview = null

                resetPresentation(
                    IslandGeometryState.geometry.value
                )
            }
        }

    private var islandView: IslandView? = null

    private var overlayStarted = false

    private val animator = IslandAnimator()

    private var islandState: IslandState =
        IslandState.Idle

    private var renderedGeometry: IslandGeometry? = null

    private var collapseJob: Job? = null

    private var musicLossJob: Job? = null

    private var batteryReceiverRegistered = false

    private var wasPlugged: Boolean? = null

    private var batteryDetails =
        IslandState.BatteryDetails(
            batteryLevel = null,
            plugged = null
        )

    private val batteryReceiver = object : BroadcastReceiver() {

        override fun onReceive(
            context: Context?,
            intent: Intent?
        ) {

            if (intent?.action !=
                Intent.ACTION_BATTERY_CHANGED
            ) return

            val pluggedValue = intent.getIntExtra(
                BatteryManager.EXTRA_PLUGGED,
                -1
            )

            if (pluggedValue < 0) return

            val plugged = pluggedValue != 0

            val previous = wasPlugged

            wasPlugged = plugged

            val level = intent.getIntExtra(
                BatteryManager.EXTRA_LEVEL,
                -1
            )

            val scale = intent.getIntExtra(
                BatteryManager.EXTRA_SCALE,
                -1
            )

            val percent = if (level >= 0 && scale > 0) {

                (level * 100f / scale)
                    .roundToInt()
                    .coerceIn(0, 100)

            } else {

                batteryDetails.batteryLevel
            }

            batteryDetails = IslandState.BatteryDetails(
                batteryLevel = percent,
                plugged = plugged
            )

            islandView?.updatePhoneBattery(percent)

            if (islandState is IslandState.BatteryDetails) {

                islandState = batteryDetails

                islandView?.showState(batteryDetails)

                return
            }

            if (previous == null) return

            if (plugged && !previous && percent != null) {

                showCharging(percent)

            } else if (
                !plugged &&
                previous &&
                islandState is IslandState.Charging
            ) {

                collapseIsland()
            }
        }
    }

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main
    )

    private val snapSession = IslandSnapSession()

    private var touchStartX = 0f
    private var touchStartY = 0f

    private var dragStartGeometry: IslandGeometry? = null
    private var dragPreview: IslandGeometry? = null

    companion object {
        private const val CHANNEL_ID = "dynamic_island"
        private const val NOTIFICATION_ID = 1001
    }

    override fun onCreate() {
        super.onCreate()

        windowManager = getSystemService(
            WINDOW_SERVICE
        ) as WindowManager

        screenRotation = IslandRotation.current(this)

        displayManager = getSystemService(
            DISPLAY_SERVICE
        ) as DisplayManager

        displayManager.registerDisplayListener(
            displayListener,
            Handler(Looper.getMainLooper())
        )

        IslandGeometryState.initialize(applicationContext)

        audioManager = getSystemService(
            AudioManager::class.java
        )

        audioManager?.registerAudioDeviceCallback(
            audioCallback,
            Handler(Looper.getMainLooper())
        )

        AudioAccessoryState.refresh(this)

        bluetoothMonitor =
            BluetoothAudioMonitor(this).also {
                it.start()
            }

        serviceScope.launch {

            AudioAccessoryState.permission.collect {

                bluetoothMonitor?.refresh()
            }
        }

        serviceScope.launch {

            AudioAccessoryState.devices.collect { devices ->

                Log.d(
                    "DynamicDevices",
                    "Overlay received=" + devices.size +
                        ", view=" + (islandView != null)
                )

                islandView?.updateAccessories(devices)
            }
        }

        serviceScope.launch {

            AudioAccessoryState.devices
                .map { devices ->

                    devices.map { it.address }
                        .filter { it.isNotBlank() }
                        .sorted()
                }
                .distinctUntilChanged()
                .collectLatest { addresses ->

                    val paired =
                        DeviceBatteryProbe.pairedDevices(
                            this@IslandService
                        )

                    for (address in addresses) {

                        val device = paired.firstOrNull {

                            it.address.equals(
                                address,
                                ignoreCase = true
                            )

                        } ?: continue

                        AudioAccessoryState.read(
                            this@IslandService,
                            device
                        )
                    }
                }
        }

        serviceScope.launch {

            MusicState.track.collect { track ->

                musicLossJob?.cancel()
                musicLossJob = null

                if (!overlayStarted ||
                    IslandEditState.editing.value
                ) return@collect

                val next = restingState()

                when (val current = islandState) {

                    IslandState.Idle -> {

                        if (next is IslandState.Music) {

                            resetPresentation(
                                IslandGeometryState.geometry.value
                            )
                        }
                    }

                    is IslandState.Music -> {

                        if (current.expanded) {

                            if (track == null) {

                                // Ignore transient session loss
                                // during playback transitions.

                                musicLossJob = serviceScope.launch {

                                    delay(1000L)

                                    val expanded =
                                        (islandState as? IslandState.Music)
                                            ?.expanded == true

                                    if (
                                        expanded &&
                                        MusicState.track.value == null
                                    ) {

                                        Log.d(
                                            "DynamicMusic",
                                            "Media session ended"
                                        )

                                        collapseIsland()
                                    }
                                }

                            } else if (
                                track.packageName !=
                                    current.track.packageName
                            ) {

                                resetPresentation(
                                    IslandGeometryState.geometry.value
                                )

                            } else {

                                // PLAYING and PAUSED update
                                // the existing expanded player.

                                val updated = current.copy(
                                    track = track
                                )

                                islandState = updated

                                islandView?.showState(updated)
                            }

                        } else if (
                            next is IslandState.Music
                        ) {

                            islandState = next

                            islandView?.showState(next)

                        } else {

                            resetPresentation(
                                IslandGeometryState.geometry.value
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }

        serviceScope.launch {
            IslandGeometryState.geometry.collect { geometry ->
                resetPresentation(geometry)
            }
        }

        serviceScope.launch {
            IslandEditState.editing.collect {

                dragStartGeometry = null
                dragPreview = null

                resetPresentation(
                    IslandGeometryState.geometry.value
                )
            }
        }

        serviceScope.launch {

            IslandGeometryState.mode.collect {

                dragStartGeometry = null
                dragPreview = null

                resetPresentation(
                    IslandGeometryState.geometry.value
                )
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        val notification = createNotification()

        if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(
                NOTIFICATION_ID,
                notification
            )
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            overlayStarted = true

            resetPresentation(
                IslandGeometryState.geometry.value
            )

            startBatteryMonitoring()

            if (overlayStarted) {
                IslandRuntimeState.setStatus(
                    IslandRuntimeStatus.RUNNING
                )
            }
        } catch (e: RuntimeException) {
            Log.e("IslandService", "Cannot create overlay", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun ensureIsland(): IslandView? {

        if (!overlayStarted) return null

        try {

            showIsland()

        } catch (e: RuntimeException) {

            Log.e(
                "IslandService",
                "Cannot show overlay",
                e
            )

            overlayStarted = false

            stopSelf()
        }

        return islandView
    }

    private fun removeIsland() {

        val view = islandView ?: return

        islandView = null
        renderedGeometry = null

        try {

            windowManager.removeView(view)

        } catch (e: IllegalArgumentException) {

            Log.w(
                "IslandService",
                "Overlay already removed",
                e
            )
        }
    }

    private fun syncIdleOverlay() {

        if (!overlayStarted) return

        val shouldShow =
            islandState is IslandState.Music ||
            IslandEditState.editing.value ||
            IslandGeometryState.mode.value ==
                IslandMode.ALWAYS_ON

        if (shouldShow) {

            ensureIsland()

        } else {

            removeIsland()
        }
    }

    private fun showIsland() {

        if (islandView != null) return

        val geometry = clampGeometry(
            IslandGeometryState.geometry.value
        )

        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.BLACK)
            cornerRadius = dp(
                geometry.cornerRadius
            ).toFloat()
        }

        val view = IslandView(this).apply {

            this.background = background

            onMusicScreenOff = {

                val music = islandState as? IslandState.Music

                if (music?.expanded == true) {

                    Log.d(
                        "DynamicMusic",
                        "Screen off: collapse player"
                    )

                    resetPresentation(
                        IslandGeometryState.geometry.value
                    )
                }
            }
        }

        view.setOnClickListener {

            if (!IslandEditState.editing.value) {

                when (val current = islandState) {

                    is IslandState.Music -> {

                        if (current.expanded) {
                            collapseIsland()
                        } else {
                            showExpandedMusic(current)
                        }
                    }

                    is IslandState.BatteryDetails -> {
                        collapseIsland()
                    }

                    else -> {
                        showBatteryDetails()
                    }
                }
            }
        }

        view.setOnLongClickListener {

            if (IslandEditState.editing.value) {

                false

            } else {

                openSettings()

                true
            }
        }

        setupTouchListener(view)

        val windowParams = WindowManager.LayoutParams(
            dp(geometry.width),
            dp(geometry.height),

            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,

            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,

            PixelFormat.TRANSLUCENT
        ).apply {

            IslandRotation.applyLayout(
                params = this,
                rotation = screenRotation,
                width = dp(geometry.width),
                height = dp(geometry.height),
                offsetX = dp(geometry.offsetX),
                offsetY = dp(geometry.offsetY)
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {

                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams
                        .LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS

                setFitInsetsTypes(0)

            } else {

                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams
                        .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        view.updatePhoneBattery(
            batteryDetails.batteryLevel
        )

        view.updateAccessories(
            AudioAccessoryState.devices.value
        )

        view.setPhysicalRotation(screenRotation)

        windowManager.addView(view, windowParams)

        islandView = view

        renderedGeometry = geometry
    }

    private fun clampGeometry(
        geometry: IslandGeometry
    ): IslandGeometry {

        return IslandPositioning
            .getBounds(this, geometry)
            .clamp(geometry)
    }

    private fun setupTouchListener(view: View) {

        view.setOnTouchListener { touchedView, event ->

            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {

                val music = islandState as? IslandState.Music

                if (music?.expanded == true) {

                    Log.d(
                        "DynamicMusic",
                        "Outside touch: collapse player"
                    )

                    collapseIsland()

                    return@setOnTouchListener true
                }

                return@setOnTouchListener false
            }

            if (!IslandEditState.editing.value) {

                (touchedView as? IslandView)
                    ?.handleMusicTouch(event) ?: false

            } else {

                when (event.actionMasked) {

                    MotionEvent.ACTION_DOWN -> {

                        resetPresentation(
                            IslandGeometryState.geometry.value
                        )

                        snapSession.reset()

                        touchStartX = event.rawX
                        touchStartY = event.rawY

                        val geometry = clampGeometry(
                            IslandGeometryState.geometry.value
                        )

                        dragStartGeometry = geometry
                        dragPreview = geometry

                        true
                    }

                    MotionEvent.ACTION_MOVE -> {

                        moveIsland(event)

                        true
                    }

                    MotionEvent.ACTION_UP -> {

                        moveIsland(event)

                        val finalGeometry = dragPreview

                        dragStartGeometry = null
                        dragPreview = null

                        if (finalGeometry != null) {

                            IslandGeometryState.update {
                                it.copy(
                                    offsetX = finalGeometry.offsetX,
                                    offsetY = finalGeometry.offsetY
                                )
                            }
                        }

                        touchedView.performClick()

                        true
                    }

                    MotionEvent.ACTION_POINTER_DOWN,
                    MotionEvent.ACTION_CANCEL -> {

                        cancelDrag()

                        true
                    }

                    else -> true
                }
            }
        }
    }

    private fun moveIsland(event: MotionEvent) {

        val start = dragStartGeometry ?: return

        val (physicalX, physicalY) =
            IslandRotation.physicalDelta(
                dx = event.rawX - touchStartX,
                dy = event.rawY - touchStartY,
                rotation = screenRotation
            )

        val deltaX = pxToDp(physicalX)
        val deltaY = pxToDp(physicalY)

        val requestedGeometry = start.copy(
            offsetX = start.offsetX + deltaX,
            offsetY = start.offsetY + deltaY
        )

        val bounds = IslandPositioning.getBounds(
            this,
            requestedGeometry
        )

        val geometry = snapSession.snap(
            geometry = requestedGeometry,
            bounds = bounds
        )

        if (geometry == dragPreview) return

        dragPreview = geometry

        updateGeometry(geometry)
    }

    private fun cancelDrag() {

        snapSession.reset()

        dragStartGeometry = null
        dragPreview = null

        updateGeometry(
            IslandGeometryState.geometry.value
        )
    }

    private fun updateGeometry(
        requestedGeometry: IslandGeometry
    ) {

        val view = islandView ?: return

        val geometry = clampGeometry(
            requestedGeometry
        )

        val windowParams = view.layoutParams
                as? WindowManager.LayoutParams ?: return

        IslandRotation.applyLayout(
            params = windowParams,
            rotation = screenRotation,
            width = dp(geometry.width),
            height = dp(geometry.height),
            offsetX = dp(geometry.offsetX),
            offsetY = dp(geometry.offsetY)
        )

        view.setPhysicalRotation(screenRotation)

        (view.background as? GradientDrawable)?.apply {

            cornerRadius = dp(
                geometry.cornerRadius
            ).toFloat()
        }

        try {

            windowManager.updateViewLayout(
                view,
                windowParams
            )

            renderedGeometry = geometry

        } catch (e: RuntimeException) {

            Log.e(
                "IslandService",
                "Cannot update geometry",
                e
            )

            stopSelf()
        }
    }

    override fun onConfigurationChanged(
        newConfig: Configuration
    ) {
        super.onConfigurationChanged(newConfig)

        val rotation = IslandRotation.current(this)

        if (
            rotation == screenRotation &&
            (islandState as? IslandState.Music)
                ?.expanded == true
        ) {

            renderedGeometry?.let {
                updateGeometry(it)
            }

            return
        }

        screenRotation = rotation

        snapSession.reset()

        dragStartGeometry = null
        dragPreview = null

        resetPresentation(
            IslandGeometryState.geometry.value
        )
    }

    private fun startBatteryMonitoring() {

        if (batteryReceiverRegistered) return

        val filter = IntentFilter(
            Intent.ACTION_BATTERY_CHANGED
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

            registerReceiver(
                batteryReceiver,
                filter,
                Context.RECEIVER_EXPORTED
            )

        } else {

            registerReceiver(
                batteryReceiver,
                filter
            )
        }

        batteryReceiverRegistered = true
    }

    private fun openSettings() {

        try {

            val intent = Intent(
                this,
                MainActivity::class.java
            ).apply {

                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }

            startActivity(intent)

            collapseIsland()

        } catch (e: RuntimeException) {

            Log.e(
                "IslandService",
                "Cannot open settings",
                e
            )
        }
    }

    private fun showBatteryDetails() {

        if (IslandEditState.editing.value) return

        if (!IslandGeometryState.ready.value) return

        val view = ensureIsland() ?: return

        collapseJob?.cancel()
        collapseJob = null

        val base = IslandGeometryState.geometry.value

        val screen = IslandPositioning.getBounds(
            this,
            base.copy(width = 0, height = 0)
        )

        val expanded = base.copy(

            width = maxOf(base.width, 300)
                .coerceAtMost(
                    (screen.maxX * 2).coerceAtLeast(1)
                ),

            height = maxOf(
                base.height,
                if (
                    AudioAccessoryState.devices.value
                        .isNotEmpty()
                ) 148 else 116
            )
                .coerceAtMost(
                    screen.maxY.coerceAtLeast(1)
                ),

            cornerRadius = 26
        )

        islandState = batteryDetails

        view.showState(islandState)
        view.setContentOpacity(0f)

        animateGeometry(
            target = expanded,
            duration = 350L,
            targetOpacity = 1f
        )
    }

    private fun showCharging(level: Int) {

        if (
            (islandState as? IslandState.Music)
                ?.expanded == true
        ) return

        if (IslandEditState.editing.value) return

        if (!IslandGeometryState.ready.value) return

        val view = ensureIsland() ?: return

        collapseJob?.cancel()

        val base = IslandGeometryState.geometry.value

        val availableWidth =
            IslandPositioning.getBounds(
                this,
                base.copy(width = 0)
            ).maxX * 2

        val expanded = base.copy(
            width = maxOf(base.width, 244)
                .coerceAtMost(
                    availableWidth.coerceAtLeast(1)
                ),
            height = maxOf(base.height, 44),
            cornerRadius = maxOf(
                base.cornerRadius,
                22
            )
        )

        islandState = IslandState.Charging(level)

        view.showState(islandState)

        animateGeometry(
            target = expanded,
            duration = 350L,
            targetOpacity = 1f
        )

        collapseJob = serviceScope.launch {

            delay(
                350L +
                    IslandGeometryState
                        .eventDuration.value * 1000L
            )

            collapseJob = null

            collapseIsland()
        }
    }

    private fun showExpandedMusic(
        current: IslandState.Music
    ) {

        if (IslandEditState.editing.value) return

        val view = ensureIsland() ?: return

        collapseJob?.cancel()
        collapseJob = null

        val base = clampGeometry(
            IslandGeometryState.geometry.value
        )

        val screen = IslandPositioning.getBounds(
            this,
            base.copy(width = 0, height = 0)
        )

        val screenHeight = screen.maxY
        val screenWidth = screen.maxX * 2

        val expandedWidth = maxOf(
            base.width,
            320
        ).coerceAtMost(screenWidth)

        val expandedHeight = (
            base.height + 198
        ).coerceAtMost(screenHeight)

        if (
            expandedWidth < 220 ||
            expandedHeight - base.height < 174
        ) return

        val opensUp =
            base.offsetY + base.height / 2 >
                screenHeight / 2

        val targetY = if (opensUp) {

            base.offsetY +
                base.height -
                expandedHeight

        } else {

            base.offsetY
        }

        val expanded = base.copy(
            width = expandedWidth,
            height = expandedHeight,
            offsetY = targetY,
            cornerRadius = 28
        )

        val updated = current.copy(
            expanded = true,
            opensUp = opensUp,
            reservedHeight = base.height
        )

        islandState = updated

        view.showState(updated)

        animateGeometry(
            target = expanded,
            duration = 350L,
            targetOpacity = 1f
        )
    }

    private fun restingState(): IslandState {

        if (IslandEditState.editing.value) {
            return IslandState.Idle
        }

        val track = MusicState.track.value

        val current = islandState as? IslandState.Music

        val existingSession =
            track != null &&
                current?.track?.packageName ==
                    track.packageName

        return if (
            track != null &&
            (track.playing || existingSession)
        ) {

            IslandState.Music(track)

        } else {

            IslandState.Idle
        }
    }

    private fun collapseIsland() {

        if (
            islandState == IslandState.Idle ||
            (islandState as? IslandState.Music)
                ?.expanded == false
        ) return

        collapseJob?.cancel()
        collapseJob = null

        islandState = restingState()

        val music = islandState is IslandState.Music

        if (music) {
            islandView?.showState(islandState)
        }

        animateGeometry(
            target = IslandGeometryState.geometry.value,
            duration = 300L,
            targetOpacity = if (music) 1f else 0f
        )
    }

    private fun animateGeometry(
        target: IslandGeometry,
        duration: Long,
        targetOpacity: Float
    ) {

        val view = islandView ?: return

        val start = renderedGeometry
            ?: IslandGeometryState.geometry.value

        val end = clampGeometry(target)

        val startOpacity = view.contentOpacity

        animator.animate(duration) { progress ->

            val frame = start.copy(

                width = animator.interpolate(
                    start.width,
                    end.width,
                    progress
                ),

                height = animator.interpolate(
                    start.height,
                    end.height,
                    progress
                ),

                cornerRadius = animator.interpolate(
                    start.cornerRadius,
                    end.cornerRadius,
                    progress
                ),

                offsetX = animator.interpolate(
                    start.offsetX,
                    end.offsetX,
                    progress
                ),

                offsetY = animator.interpolate(
                    start.offsetY,
                    end.offsetY,
                    progress
                )
            )

            updateGeometry(frame)

            val opacity = startOpacity +
                (targetOpacity - startOpacity) *
                progress

            view.setContentOpacity(opacity)

            if (progress >= 1f &&
                targetOpacity == 0f
            ) {

                view.showState(IslandState.Idle)

                syncIdleOverlay()
            }
        }
    }

    private fun resetPresentation(
        geometry: IslandGeometry
    ) {

        musicLossJob?.cancel()
        musicLossJob = null

        collapseJob?.cancel()
        collapseJob = null

        animator.cancel()

        islandState = restingState()

        syncIdleOverlay()

        islandView?.showState(islandState)

        islandView?.setContentOpacity(
            if (islandState is IslandState.Music) {
                1f
            } else {
                0f
            }
        )

        updateGeometry(geometry)
    }

    private fun createNotification(): Notification {

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Dynamic Island",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Работа Dynamic Island"
            setShowBadge(false)
        }

        val manager = getSystemService(
            NOTIFICATION_SERVICE
        ) as NotificationManager

        manager.createNotificationChannel(channel)

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or
                    PendingIntent.FLAG_UPDATE_CURRENT
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Dynamic Island")
            .setContentText("Островок активен")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .build()
    }

    private fun dp(value: Int): Int {
        return (
                value * resources.displayMetrics.density
                ).roundToInt()
    }

    private fun pxToDp(value: Float): Int {
        return (
                value / resources.displayMetrics.density
                ).roundToInt()
    }

    override fun onDestroy() {

        if (::displayManager.isInitialized) {

            displayManager.unregisterDisplayListener(
                displayListener
            )
        }

        overlayStarted = false

        animator.cancel()

        collapseJob?.cancel()

        if (batteryReceiverRegistered) {

            unregisterReceiver(batteryReceiver)

            batteryReceiverRegistered = false
        }

        musicLossJob?.cancel()
        musicLossJob = null

        audioManager?.unregisterAudioDeviceCallback(
            audioCallback
        )

        audioManager = null

        serviceScope.cancel()

        bluetoothMonitor?.stop()
        bluetoothMonitor = null

        IslandEditState.setEditing(false)

        dragStartGeometry = null
        dragPreview = null

        removeIsland()

        stopForeground(STOP_FOREGROUND_REMOVE)

        IslandRuntimeState.setStatus(
            IslandRuntimeStatus.STOPPED
        )

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
