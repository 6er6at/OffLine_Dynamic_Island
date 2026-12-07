package ab.systema.offlinedynamicisland.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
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

            if (islandState is IslandState.BatteryDetails) {

                islandState = batteryDetails

                islandView?.showState(batteryDetails)

                return
            }

            if (previous == null) return

            if (plugged && !previous && percent != null) {

                showCharging(percent)

            } else if (!plugged && previous) {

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
        }

        view.setOnClickListener {

            if (!IslandEditState.editing.value) {

                if (islandState is IslandState.BatteryDetails) {

                    collapseIsland()

                } else {

                    showBatteryDetails()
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

            if (!IslandEditState.editing.value) {

                false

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

        screenRotation = IslandRotation.current(this)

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

            height = maxOf(base.height, 116)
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

    private fun collapseIsland() {

        if (islandState == IslandState.Idle) return

        collapseJob?.cancel()
        collapseJob = null

        islandState = IslandState.Idle

        animateGeometry(
            target = IslandGeometryState.geometry.value,
            duration = 300L,
            targetOpacity = 0f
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

        collapseJob?.cancel()
        collapseJob = null

        animator.cancel()

        islandState = IslandState.Idle

        islandView?.showState(IslandState.Idle)
        islandView?.setContentOpacity(0f)

        syncIdleOverlay()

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

        serviceScope.cancel()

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
