package app.rccar.proto

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class SnapshotNameTest {
    @Test fun formatsLocalTimeWithMillis() {
        // 2026-12-06T01:15:03.042Z = 14:15:03.042 in Auckland (NZDT, UTC+13)
        val t = 1_796_519_703_042L
        assertEquals("LHCar_20261206_141503_042.jpg", SnapshotName.forTime(t, ZoneId.of("Pacific/Auckland")))
        assertEquals("LHCar_20261206_011503_042.jpg", SnapshotName.forTime(t, ZoneId.of("UTC")))
    }
}
