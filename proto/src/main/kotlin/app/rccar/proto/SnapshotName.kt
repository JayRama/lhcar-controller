package app.rccar.proto

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** File names for camera snapshots: `LHCar_20261206_141503_042.jpg` (local time, sorts by date). */
object SnapshotName {
    private val format = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")

    fun forTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "LHCar_" + format.format(Instant.ofEpochMilli(epochMillis).atZone(zone)) + ".jpg"
}
