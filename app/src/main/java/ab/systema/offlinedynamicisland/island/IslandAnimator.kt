package ab.systema.offlinedynamicisland.island

import android.animation.ValueAnimator
import android.view.animation.AccelerateDecelerateInterpolator

class IslandAnimator {

    private var animator: ValueAnimator? = null

    fun animate(
        duration: Long = 350L,
        onFrame: (Float) -> Unit
    ) {

        cancel()

        animator = ValueAnimator.ofFloat(
            0f,
            1f
        ).apply {

            this.duration = duration

            interpolator =
                AccelerateDecelerateInterpolator()

            addUpdateListener { animation ->

                val progress =
                    animation.animatedValue as Float

                onFrame(progress)
            }

            start()
        }
    }

    fun cancel() {
        animator?.cancel()
        animator = null
    }

    fun interpolate(
        start: Int,
        end: Int,
        progress: Float
    ): Int {

        return (
            start + (end - start) * progress
        ).toInt()
    }
}
