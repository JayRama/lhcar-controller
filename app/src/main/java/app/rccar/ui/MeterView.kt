package app.rccar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Horizontal bar showing a -100..100 value from the centre, with a label. For the controller test panel. */
class MeterView(context: Context, private val label: String) : View(context) {
    private val density = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A323C.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4F9CF9.toInt() }
    private val centre = Paint().apply { color = 0x80FFFFFF.toInt(); strokeWidth = density }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 14 * density }
    private val r = RectF()
    private var value = 0f

    fun show(v: Float) {
        val c = v.coerceIn(-100f, 100f)
        if (c != value) { value = c; invalidate() }
    }

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, w), (40 * density).toInt())

    override fun onDraw(canvas: Canvas) {
        val labelW = 90 * density
        val top = 12 * density
        val bottom = height - 12 * density
        val rad = (bottom - top) / 2
        canvas.drawText(label, 0f, height / 2f + text.textSize / 3, text)
        val valueW = 60 * density
        val left = labelW
        val right = width - valueW
        r.set(left, top, right, bottom)
        canvas.drawRoundRect(r, rad, rad, track)
        val mid = (left + right) / 2
        val x = mid + (right - left) / 2 * value / 100f
        r.set(minOf(mid, x), top, maxOf(mid, x), bottom)
        canvas.drawRect(r, fill)
        canvas.drawLine(mid, top - 4 * density, mid, bottom + 4 * density, centre)
        canvas.drawText("%+d".format(value.toInt()), right + 12 * density, height / 2f + text.textSize / 3, text)
    }
}
