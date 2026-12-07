package ab.systema.offlinedynamicisland.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import ab.systema.offlinedynamicisland.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlin.math.roundToInt

class IslandService : Service() {

    private lateinit var windowManager: WindowManager

    private var islandView: View? = null

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main
    )

    companion object {
        private const val CHANNEL_ID = "dynamic_island"
        private const val NOTIFICATION_ID = 1001
    }

    override fun onCreate() {
        super.onCreate()

        windowManager = getSystemService(
            WINDOW_SERVICE
        ) as WindowManager

        serviceScope.launch {
            IslandGeometryState.geometry.collect { geometry ->
                updateGeometry(geometry)
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        val notification = createNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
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
            showIsland()
        } catch (e: RuntimeException) {
            Log.e("IslandService", "Cannot create overlay", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun showIsland() {

        if (islandView != null) return

        val geometry = IslandGeometryState.geometry.value

        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.BLACK)
            cornerRadius = dp(geometry.cornerRadius).toFloat()
        }

        val view = View(this).apply {
            this.background = background
        }

        val windowParams = WindowManager.LayoutParams(
            dp(geometry.width),
            dp(geometry.height),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {

            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL

            x = dp(geometry.offsetX)
            y = dp(geometry.offsetY)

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

        windowManager.addView(view, windowParams)

        islandView = view
    }

    private fun updateGeometry(geometry: IslandGeometry) {

        val view = islandView ?: return

        val windowParams = view.layoutParams
                as? WindowManager.LayoutParams ?: return

        windowParams.width = dp(geometry.width)
        windowParams.height = dp(geometry.height)

        windowParams.x = dp(geometry.offsetX)
        windowParams.y = dp(geometry.offsetY)

        (view.background as? GradientDrawable)?.apply {
            cornerRadius = dp(geometry.cornerRadius).toFloat()
        }

        try {
            windowManager.updateViewLayout(
                view,
                windowParams
            )
        } catch (e: RuntimeException) {
            Log.e("IslandService", "Cannot update geometry", e)
            stopSelf()
        }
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
        return (value * resources.displayMetrics.density)
            .roundToInt()
    }

    override fun onDestroy() {

        serviceScope.cancel()

        islandView?.let { view ->
            if (view.isAttachedToWindow) {
                windowManager.removeView(view)
            }
        }

        islandView = null

        stopForeground(STOP_FOREGROUND_REMOVE)

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}