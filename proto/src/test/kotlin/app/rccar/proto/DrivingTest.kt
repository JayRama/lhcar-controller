package app.rccar.proto

import org.junit.Assert.assertEquals
import org.junit.Test

class DrivingTest {
    @Test fun trimShiftsAndClamps() {
        assertEquals(10f, trimSteer(0f, 10), 0f)
        assertEquals(-5f, trimSteer(0f, -5), 0f)
        assertEquals(100f, trimSteer(95f, 10), 0f)
        assertEquals(MAX_TRIM.toFloat(), trimSteer(0f, 99), 0f) // trim itself is capped
    }
}
