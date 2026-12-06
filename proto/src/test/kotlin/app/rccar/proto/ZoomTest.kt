package app.rccar.proto

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomTest {
    @Test fun steps() {
        assertEquals(1.5f, Zoom.stepIn(1f), 0f)
        assertEquals(2f, Zoom.stepIn(1.7f), 0f) // from a pinch value to the next step
        assertEquals(Zoom.MAX, Zoom.stepIn(Zoom.MAX), 0f)
        assertEquals(1.5f, Zoom.stepOut(1.7f), 0f)
        assertEquals(Zoom.MIN, Zoom.stepOut(1f), 0f)
    }

    @Test fun clampAndLabel() {
        assertEquals(Zoom.MAX, Zoom.clamp(9f), 0f)
        assertEquals(Zoom.MIN, Zoom.clamp(0.2f), 0f)
        assertEquals(Zoom.MIN, Zoom.clamp(Float.NaN), 0f)
        assertEquals("2×", Zoom.label(2f))
        assertEquals("1.5×", Zoom.label(1.5f))
        assertEquals("2.3×", Zoom.label(2.34f))
    }
}
