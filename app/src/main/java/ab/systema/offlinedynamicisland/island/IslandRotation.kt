package ab.systema.offlinedynamicisland.island

import android.content.Context
import android.view.Gravity
import android.view.Surface
import android.view.WindowManager

object IslandRotation {

    @Suppress("DEPRECATION")
    fun current(context: Context): Int {

        val manager = context.getSystemService(
            Context.WINDOW_SERVICE
        ) as WindowManager

        return manager.defaultDisplay.rotation
    }

    fun swapsAxes(rotation: Int): Boolean {

        return rotation == Surface.ROTATION_90 ||
            rotation == Surface.ROTATION_270
    }

    fun applyLayout(
        params: WindowManager.LayoutParams,
        rotation: Int,
        width: Int,
        height: Int,
        offsetX: Int,
        offsetY: Int
    ) {

        params.width = if (swapsAxes(rotation)) {
            height
        } else {
            width
        }

        params.height = if (swapsAxes(rotation)) {
            width
        } else {
            height
        }

        when (rotation) {

            Surface.ROTATION_90 -> {

                params.gravity =
                    Gravity.LEFT or Gravity.CENTER_VERTICAL

                params.x = offsetY
                params.y = -offsetX
            }

            Surface.ROTATION_180 -> {

                params.gravity =
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL

                params.x = -offsetX
                params.y = offsetY
            }

            Surface.ROTATION_270 -> {

                params.gravity =
                    Gravity.RIGHT or Gravity.CENTER_VERTICAL

                params.x = offsetY
                params.y = offsetX
            }

            else -> {

                params.gravity =
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL

                params.x = offsetX
                params.y = offsetY
            }
        }
    }

    fun physicalDelta(
        dx: Float,
        dy: Float,
        rotation: Int
    ): Pair<Float, Float> {

        return when (rotation) {

            Surface.ROTATION_90 ->
                -dy to dx

            Surface.ROTATION_180 ->
                -dx to -dy

            Surface.ROTATION_270 ->
                dy to -dx

            else ->
                dx to dy
        }
    }
}
