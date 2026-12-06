package app.rccar.proto

import kotlin.math.abs

/** How a game controller's sticks and triggers drive the car. */
enum class ControlLayout(val title: String, val description: String) {
    TRIGGERS("Triggers (GTA style)", "Left stick steers, right trigger accelerates, left trigger brakes / reverses"),
    TWIN_STICK("Twin stick (RC style)", "Left stick up/down drives, right stick left/right steers"),
    SINGLE_STICK("Single stick", "Left stick does both: up/down drives, left/right steers"),
}

/**
 * Response tuning for the controller.
 * [steerExpo] 0 = linear; up to 1 = gentler around the centre (cubic curve) for finer steering.
 */
data class ControlTuning(
    val invertSteer: Boolean = false,
    val invertThrottle: Boolean = false,
    val steerExpo: Float = 0f,
) {
    fun steer(v: Float) = expo(v, steerExpo) * (if (invertSteer) -1f else 1f)
    fun throttle(v: Float) = v * (if (invertThrottle) -1f else 1f)

    companion object {
        /** Blend of linear and cubic; keeps 0 → 0 and ±1 → ±1. */
        fun expo(v: Float, e: Float): Float {
            val k = e.coerceIn(0f, 1f)
            return (1f - k) * v + k * v * v * v
        }
    }
}

/** Caps throttle to [limitPercent] of full (all inputs: touch and controller). */
fun limitThrottle(v: Float, limitPercent: Int): Float = v * limitPercent.coerceIn(10, 100) / 100f

/**
 * Turns raw game-controller inputs into steering / throttle on the same -100..100 scale as the
 * on-screen sticks (right / forward positive). Plain Kotlin so it can be unit-tested; the app feeds
 * it from Android input events.
 *
 * In every [layout] the triggers also drive (right = forward, left = reverse; whichever input is pushed
 * further wins) and the D-pad also steers. B = emergency stop, held until every input is back at rest.
 *
 * Safety: an axis is ignored until it has been seen at rest. Some pads report triggers on stick axes
 * with a resting value of -1, which would otherwise read as full throttle or full lock.
 */
class GamepadMixer(private val clock: () -> Long = System::currentTimeMillis) {
    /** Stick Y axes are "up = positive" here (the adapter flips Android's down-positive Y). */
    enum class Axis { STICK_X, STICK_Y, RIGHT_X, RIGHT_Y, HAT_X, RIGHT_TRIGGER, LEFT_TRIGGER }

    var layout = ControlLayout.TRIGGERS
        set(v) { field = v; recompute() }

    var tuning = ControlTuning()
        set(v) { field = v; recompute() }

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

    /** Current value of one input after dead zone (-1..1, triggers 0..1); for display. */
    fun input(axis: Axis) = raw[axis.ordinal]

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
        val stick = when (layout) {
            ControlLayout.TWIN_STICK -> raw[Axis.RIGHT_X.ordinal]
            else -> raw[Axis.STICK_X.ordinal]
        }
        val hatX = raw[Axis.HAT_X.ordinal]
        val s = when {
            stick != 0f -> stick
            hatX != 0f -> hatX
            else -> dpadX
        }
        val trig = raw[Axis.RIGHT_TRIGGER.ordinal] - raw[Axis.LEFT_TRIGGER.ordinal]
        val stickThrottle = when (layout) {
            ControlLayout.TRIGGERS -> 0f
            else -> raw[Axis.STICK_Y.ordinal]
        }
        val t = if (abs(stickThrottle) > abs(trig)) stickThrottle else trig
        if (stopped && s == 0f && t == 0f) stopped = false
        val newSteer = if (stopped) 0f else tuning.steer(s) * 100f
        val newThrottle = if (stopped) 0f else tuning.throttle(t) * 100f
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

/**
 * Adds a steering trim (percent, for a car that drifts to one side) and clamps to -100..100.
 * Only while [throttle] is non-zero: trim is about driving straight, and a stopped car must get a true
 * centre. Otherwise the last frame before the app goes quiet holds the steering off-centre and the
 * steering motor hums against its centring spring.
 */
fun trimSteer(v: Float, trimPercent: Int, throttle: Float): Float =
    if (throttle == 0f) v else (v + trimPercent.coerceIn(-MAX_TRIM, MAX_TRIM)).coerceIn(-100f, 100f)

const val MAX_TRIM = 30

/** Speed byte of the drive frame. Most boards have 2 steps; some (voice boards) 3. */
object SpeedLevels {
    fun next(current: Int, levels: Int): Int = if (current + 1 >= levels.coerceIn(2, 3)) 0 else current + 1

    fun name(level: Int, levels: Int): String = when {
        level <= 0 -> "slow"
        levels >= 3 && level == 1 -> "medium"
        else -> "fast"
    }
}
