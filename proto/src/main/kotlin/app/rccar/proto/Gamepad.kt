package app.rccar.proto

import kotlin.math.abs

/**
 * Turns raw game-controller inputs into steering / throttle on the same -100..100 scale as the
 * on-screen sticks (right / forward positive). Plain Kotlin so it can be unit-tested; the app feeds
 * it from Android input events.
 *
 * Mapping (Xbox layout): left stick X or D-pad = steering; right trigger = forward, left trigger =
 * reverse, right stick Y = throttle too (whichever is pushed further wins); B = emergency stop, held
 * until every input is back at rest.
 *
 * Safety: an axis is ignored until it has been seen at rest. Some pads report triggers on the
 * right-stick axes with a resting value of -1, which would otherwise read as full throttle.
 */
class GamepadMixer(private val clock: () -> Long = System::currentTimeMillis) {
    enum class Axis { STICK_X, RIGHT_Y, HAT_X, RIGHT_TRIGGER, LEFT_TRIGGER }

    @Volatile var steer = 0f
        private set
    @Volatile var throttle = 0f
        private set

    /** Last time any output was non-zero; used for the "keep sending for 3 s after release" rule. */
    @Volatile var lastActiveAt = 0L
        private set

    private val raw = FloatArray(Axis.values().size)
    private val seenRest = BooleanArray(Axis.values().size)
    private var dpadX = 0f
    private var stopped = false

    fun isActive(now: Long = clock()) = steer != 0f || throttle != 0f || now - lastActiveAt < KEEP_SENDING_MS

    /**
     * Sticks: -1..1 with [deadZone]. Triggers: 0..1. Values inside the dead zone count as "at rest".
     * Returns true if steering/throttle changed.
     */
    fun setAxis(axis: Axis, value: Float, deadZone: Float = defaultDeadZone(axis)): Boolean {
        val i = axis.ordinal
        val v = if (value.isNaN()) 0f else value
        raw[i] = when {
            abs(v) <= deadZone -> { seenRest[i] = true; 0f }
            !seenRest[i] -> 0f
            isTrigger(axis) -> ((v - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
            else -> ((abs(v) - deadZone) / (1f - deadZone)).coerceIn(0f, 1f) * (if (v < 0) -1f else 1f)
        }
        return recompute()
    }

    /** Digital trigger (L2/R2 sent as buttons on pads without analog triggers). */
    fun setTriggerButton(axis: Axis, pressed: Boolean): Boolean {
        val i = axis.ordinal
        seenRest[i] = true
        raw[i] = if (pressed) 1f else 0f
        return recompute()
    }

    /** D-pad sent as key events: -1 (left), 0, 1 (right). */
    fun setDpadX(x: Float): Boolean {
        dpadX = x.coerceIn(-1f, 1f)
        return recompute()
    }

    fun emergencyStop(): Boolean {
        stopped = true
        return recompute()
    }

    /** Controller disconnected / app backgrounded: everything to neutral and forget the rest state. */
    fun reset(): Boolean {
        raw.fill(0f)
        seenRest.fill(false)
        dpadX = 0f
        return recompute()
    }

    private fun recompute(): Boolean {
        val stickX = raw[Axis.STICK_X.ordinal]
        val hatX = raw[Axis.HAT_X.ordinal]
        val s = when {
            stickX != 0f -> stickX
            hatX != 0f -> hatX
            else -> dpadX
        }
        val trig = raw[Axis.RIGHT_TRIGGER.ordinal] - raw[Axis.LEFT_TRIGGER.ordinal]
        val rightY = raw[Axis.RIGHT_Y.ordinal]
        val t = if (abs(rightY) > abs(trig)) rightY else trig
        if (stopped && s == 0f && t == 0f) stopped = false
        val newSteer = if (stopped) 0f else s * 100f
        val newThrottle = if (stopped) 0f else t * 100f
        if (newSteer != 0f || newThrottle != 0f || steer != 0f || throttle != 0f) lastActiveAt = clock()
        val changed = newSteer != steer || newThrottle != throttle
        steer = newSteer
        throttle = newThrottle
        return changed
    }

    companion object {
        const val KEEP_SENDING_MS = 3000L
        const val STICK_DEAD_ZONE = 0.12f
        const val TRIGGER_DEAD_ZONE = 0.05f

        private fun isTrigger(a: Axis) = a == Axis.RIGHT_TRIGGER || a == Axis.LEFT_TRIGGER

        fun defaultDeadZone(a: Axis) = when (a) {
            Axis.RIGHT_TRIGGER, Axis.LEFT_TRIGGER -> TRIGGER_DEAD_ZONE
            Axis.HAT_X -> 0.5f
            else -> STICK_DEAD_ZONE
        }
    }
}
