package app.rccar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * One-axis spring-loaded stick. [value] is -100..100 (right / up positive), snapping back to 0 on release.
 * Each stick tracks its own finger, so throttle and steering work at the same time.
 */
class JoystickView(context: Context, val horizontal: Boolean, private val label: String) : View(context) {
    @Volatile var value = 0f
        private set
    @Volatile var touching = false
        private set
    @Volatile var releasedAt = 0L
        private set

    /** Position shown when no finger is on the stick (e.g. a game controller's value). Display only. */
    private var external = 0f

    /** Called when a finger takes hold of the stick. */
    var onGrab: (() -> Unit)? = null

    fun showExternal(v: Float) {
        if (v != external) {
            external = v
            if (!touching) invalidate()
        }
    }

    private var pointerId = -1
    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF; style = Paint.Style.FILL }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 2 * d }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDD1E88E5.toInt() }
    private val knobActive = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC107.toInt() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 14 * d; textAlign = Paint.Align.CENTER }
    private val rect = RectF()

    private val radius get() = (if (horizontal) height else width) * 0.32f
    private val travel get() = (if (horizontal) width else height) / 2f - radius - 4 * d

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerId == -1) {
                    pointerId = e.getPointerId(e.actionIndex)
                    touching = true
                    onGrab?.invoke()
                    update(e)
                }
            }
            MotionEvent.ACTION_MOVE -> update(e)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (e.actionMasked == MotionEvent.ACTION_CANCEL || e.getPointerId(e.actionIndex) == pointerId) {
                    pointerId = -1
                    touching = false
                    releasedAt = System.currentTimeMillis()
                    value = 0f
                    invalidate()
                }
            }
        }
        return true
    }

    private fun update(e: MotionEvent) {
        val i = e.findPointerIndex(pointerId)
        if (i < 0) return
        val t = travel
        if (t <= 0) return
        val v = if (horizontal) (e.getX(i) - width / 2f) / t else (height / 2f - e.getY(i)) / t
        value = (v * 100f).coerceIn(-100f, 100f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val r = radius
        val cx = width / 2f
        val cy = height / 2f
        if (horizontal) rect.set(4 * d, cy - r - 4 * d, width - 4 * d, cy + r + 4 * d)
        else rect.set(cx - r - 4 * d, 4 * d, cx + r + 4 * d, height - 4 * d)
        val round = r + 4 * d
        canvas.drawRoundRect(rect, round, round, track)
        canvas.drawRoundRect(rect, round, round, outline)
        val shown = if (touching) value else external
        val off = shown / 100f * travel
        val kx = if (horizontal) cx + off else cx
        val ky = if (horizontal) cy else cy - off
        canvas.drawCircle(kx, ky, r, if (touching || external != 0f) knobActive else knob)
        canvas.drawText(label, cx, if (horizontal) cy - r - 10 * d else 16 * d, text)
    }
}
