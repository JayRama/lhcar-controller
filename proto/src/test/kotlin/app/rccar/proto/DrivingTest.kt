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

    @Test fun speedLevelsCycle() {
        assertEquals(1, SpeedLevels.next(0, 2))
        assertEquals(0, SpeedLevels.next(1, 2))
        assertEquals(2, SpeedLevels.next(1, 3))
        assertEquals(0, SpeedLevels.next(2, 3))
        assertEquals(0, SpeedLevels.next(2, 2)) // switching back from 3 levels
        assertEquals("slow", SpeedLevels.name(0, 3))
        assertEquals("medium", SpeedLevels.name(1, 3))
        assertEquals("fast", SpeedLevels.name(2, 3))
        assertEquals("fast", SpeedLevels.name(1, 2))
    }
}
