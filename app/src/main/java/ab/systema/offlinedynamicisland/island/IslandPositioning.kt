package ab.systema.offlinedynamicisland.island

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.floor

data class IslandPositionBounds(
    val maxX: Int,
    val maxY: Int
) {
    fun clamp(geometry: IslandGeometry): IslandGeometry {
        return geometry.copy(
            offsetX = geometry.offsetX.coerceIn(-maxX, maxX),
            offsetY = geometry.offsetY.coerceIn(0, maxY)
        )
    }
}

object IslandPositioning {

    @Suppress("DEPRECATION")
    fun getBounds(
        context: Context,
        geometry: IslandGeometry
    ): IslandPositionBounds {

        val manager = context.getSystemService(
            Context.WINDOW_SERVICE
        ) as WindowManager

        val density = context.resources.displayMetrics.density

        val width: Int
        val height: Int

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {

            val bounds = manager.maximumWindowMetrics.bounds

            width = bounds.width()
            height = bounds.height()

        } else {

            val metrics = DisplayMetrics()

            manager.defaultDisplay.getRealMetrics(metrics)

            width = metrics.widthPixels
            height = metrics.heightPixels
        }

        val rotated = IslandRotation.swapsAxes(
            IslandRotation.current(context)
        )

        val screenWidth = (
            if (rotated) height else width
        ) / density

        val screenHeight = (
            if (rotated) width else height
        ) / density

        val maxX = floor(
            (screenWidth - geometry.width) / 2f
        ).toInt().coerceAtLeast(0)

        val maxY = floor(
            screenHeight - geometry.height
        ).toInt().coerceAtLeast(0)

        return IslandPositionBounds(
            maxX = maxX,
            maxY = maxY
        )
    }
}

object IslandEditState {

    private val _editing = MutableStateFlow(false)

    val editing = _editing.asStateFlow()

    fun setEditing(enabled: Boolean) {
        _editing.value = enabled
    }
}
