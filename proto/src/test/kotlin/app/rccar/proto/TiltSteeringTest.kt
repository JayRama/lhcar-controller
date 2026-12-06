package app.rccar.proto

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class TiltSteeringTest {
    /** Sensor reading (phone axes) for a phone held in landscape at [rotation], turned clockwise by [deg]. */
    private fun reading(rotation: Int, deg: Double): FloatArray {
        val r = Math.toRadians(deg)
        val upX = (-sin(r) * 9.81).toFloat() // "up" in screen axes after turning clockwise
        val upY = (cos(r) * 9.81).toFloat()
        // screen -> phone axes
        return when (rotation) {
            1 -> floatArrayOf(upY, -upX, 0f) // ROTATION_90: screen x = -phone y, screen y = phone x
            3 -> floatArrayOf(-upY, upX, 0f) // ROTATION_270: screen x = phone y, screen y = -phone x
            else -> floatArrayOf(upX, upY, 0f)
        }
    }

    private fun steer(rotation: Int, deg: Double): Float {
        val g = reading(rotation, deg)
        return TiltSteering.steer(g[0], g[1], g[2], rotation)
    }

    @Test fun levelIsStraight() {
        assertEquals(0f, steer(1, 0.0), 0f)
        assertEquals(0f, steer(1, 3.0), 0f) // dead zone
    }

    @Test fun clockwiseSteersRightInBothLandscapes() {
        for (rot in intArrayOf(1, 3)) {
            assertEquals("rot $rot", 100f, steer(rot, 30.0), 0.5f)
            assertEquals("rot $rot", -100f, steer(rot, -45.0), 0.5f)
            assertEquals("rot $rot", 50f, steer(rot, 17.0), 1f) // half way between dead zone and full lock
        }
    }

    @Test fun phoneFlatOrNoReadingIsStraight() {
        assertEquals(0f, TiltSteering.steer(0f, 0f, 9.81f, 1), 0f)
        assertEquals(0f, TiltSteering.steer(0f, 0f, 0f, 1), 0f)
    }
}
