package app.rccar.proto

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sqrt

/**
 * Steering by tilting the phone like a steering wheel (landscape). Pure maths so it can be tested;
 * the app feeds it gravity readings in the phone's own axes (x right, y up in portrait).
 */
object TiltSteering {
    /** Tilt for full lock, degrees. */
    const val FULL_LOCK_DEG = 30.0

    /** Tilt ignored around level, degrees. */
    const val DEAD_ZONE_DEG = 4.0

    /**
     * Steering -100 (left) .. 100 (right) for gravity reading [gx], [gy], [gz] (m/s², any scale) with the
     * screen at Android display [rotation] (0, 1 = 90°, 2 = 180°, 3 = 270°). Turning the phone clockwise
     * (right edge down, as seen by the player) steers right.
     */
    fun steer(gx: Float, gy: Float, gz: Float, rotation: Int): Float {
        val g = sqrt(gx * gx + gy * gy + gz * gz)
        if (g < 1e-3f) return 0f
        // Gravity component along the screen's horizontal axis (screen x points right).
        val screenX = when (rotation and 3) {
            1 -> -gy
            2 -> -gx
            3 -> gy
            else -> gx
        }
        val deg = Math.toDegrees(asin((screenX / g).coerceIn(-1f, 1f).toDouble()))
        val mag = abs(deg)
        if (mag <= DEAD_ZONE_DEG) return 0f
        val v = ((mag - DEAD_ZONE_DEG) / (FULL_LOCK_DEG - DEAD_ZONE_DEG)).coerceAtMost(1.0) * 100.0
        // A clockwise turn moves screen-up towards the screen's left, so gravity reads negative on screen x.
        return (if (deg < 0) v else -v).toFloat()
    }
}
