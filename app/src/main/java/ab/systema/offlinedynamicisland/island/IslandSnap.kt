package ab.systema.offlinedynamicisland.island

import kotlin.math.abs
import kotlin.math.roundToInt

class IslandSnapSession {

    companion object {

        private const val SNAP_DISTANCE = 14
        private const val RELEASE_DISTANCE = 22
    }

    private var snappedX: Int? = null
    private var snappedY: Int? = null

    fun reset() {

        snappedX = null
        snappedY = null
    }

    fun snap(
        geometry: IslandGeometry,
        bounds: IslandPositionBounds
    ): IslandGeometry {

        val bounded = bounds.clamp(geometry)

        val screenWidth =
            bounds.maxX * 2f + geometry.width

        val screenHeight =
            bounds.maxY.toFloat() + geometry.height

        val quarterX =
            (screenWidth / 4f).roundToInt()

        val quarterY =
            (screenHeight / 4f -
                geometry.height / 2f).roundToInt()

        val threeQuarterY =
            (screenHeight * 0.75f -
                geometry.height / 2f).roundToInt()

        val xAnchors = listOf(
            -bounds.maxX,
            -quarterX,
            0,
            quarterX,
            bounds.maxX
        ).map {
            it.coerceIn(-bounds.maxX, bounds.maxX)
        }.distinct()

        val yAnchors = listOf(
            0,
            quarterY,
            bounds.maxY / 2,
            threeQuarterY,
            bounds.maxY
        ).map {
            it.coerceIn(0, bounds.maxY)
        }.distinct()

        snappedX = findAnchor(
            value = bounded.offsetX,
            anchors = xAnchors,
            previous = snappedX
        )

        snappedY = findAnchor(
            value = bounded.offsetY,
            anchors = yAnchors,
            previous = snappedY
        )

        return bounded.copy(
            offsetX = snappedX ?: bounded.offsetX,
            offsetY = snappedY ?: bounded.offsetY
        )
    }

    private fun findAnchor(
        value: Int,
        anchors: List<Int>,
        previous: Int?
    ): Int? {

        if (
            previous != null &&
            previous in anchors &&
            abs(value - previous) <= RELEASE_DISTANCE
        ) {
            return previous
        }

        val nearest = anchors.minByOrNull {
            abs(value - it)
        } ?: return null

        return if (
            abs(value - nearest) <= SNAP_DISTANCE
        ) {
            nearest
        } else {
            null
        }
    }
}
