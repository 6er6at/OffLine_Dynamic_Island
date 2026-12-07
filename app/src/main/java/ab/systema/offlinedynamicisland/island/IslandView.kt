package ab.systema.offlinedynamicisland.island

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.TypedValue
import android.view.View
import kotlin.math.roundToInt

class IslandView(context: Context) : View(context) {

    private var state: IslandState = IslandState.Idle

    var contentOpacity = 0f
        private set

    private val paint = Paint(
        Paint.ANTI_ALIAS_FLAG
    )

    fun showState(newState: IslandState) {

        state = newState

        contentDescription = when (newState) {

            IslandState.Idle -> null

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

        if (contentOpacity <= 0f) return

        when (val current = state) {

            IslandState.Idle -> Unit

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

        if (width < requiredWidth) return

        val baseline = height / 2f -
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
            width - padding,
            baseline,
            paint
        )
    }

    private fun drawBatteryDetails(
        canvas: Canvas,
        details: IslandState.BatteryDetails
    ) {

        val density = resources.displayMetrics.density

        if (height < 80f * density ||
            width < 140f * density
        ) return

        val padding = 18f * density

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
            height * 0.46f,
            paint
        )

        paint.textSize = 32f * density
        paint.color = Color.WHITE
        paint.alpha = opacity

        canvas.drawText(
            percent,
            padding,
            height * 0.82f,
            paint
        )

        val percentWidth = paint.measureText(percent)

        paint.textSize = 12f * density

        if (
            percentWidth +
            paint.measureText(status) +
            padding * 3 < width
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
                width - padding,
                height * 0.82f,
                paint
            )
        }
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }
}
