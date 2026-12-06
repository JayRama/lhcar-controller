package app.rccar.proto

import org.junit.Assert.assertEquals
import org.junit.Test

class DrivingTest {
    @Test fun trimShiftsAndClampsWhileDriving() {
        assertEquals(10f, trimSteer(0f, 10, 50f), 0f)
        assertEquals(-5f, trimSteer(0f, -5, -30f), 0f) // reversing too
        assertEquals(100f, trimSteer(95f, 10, 100f), 0f)
        assertEquals(MAX_TRIM.toFloat(), trimSteer(0f, 99, 100f), 0f) // trim itself is capped
    }

    @Test fun noTrimWhenStopped() {
        // Idle frames must be a true centre so the steering isn't left holding an offset.
        assertEquals(0f, trimSteer(0f, 10, 0f), 0f)
        assertEquals(40f, trimSteer(40f, 10, 0f), 0f) // steering in place: as asked, no offset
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
