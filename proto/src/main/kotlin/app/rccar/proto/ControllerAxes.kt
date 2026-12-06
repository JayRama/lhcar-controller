package app.rccar.proto

/**
 * Works out which Android motion axes carry the right stick and the triggers for a given controller.
 *
 * Controllers don't agree: Xbox and current PlayStation pads report the right stick on Z/RZ and the
 * triggers on LTRIGGER/RTRIGGER (or BRAKE/GAS); Xbox-style HID pads without a key layout use RX/RY for
 * the right stick and Z/RZ for the triggers; older Sony drivers put the triggers on RX/RY; many generic
 * DirectInput pads have no analog triggers at all and send L2/R2 as buttons.
 *
 * Axis numbers are Android's `MotionEvent.AXIS_*` values (kept here so this stays plain Kotlin).
 */
object ControllerAxes {
    const val AXIS_X = 0
    const val AXIS_Y = 1
    const val AXIS_Z = 11
    const val AXIS_RX = 12
    const val AXIS_RY = 13
    const val AXIS_RZ = 14
    const val AXIS_HAT_X = 15
    const val AXIS_HAT_Y = 16
    const val AXIS_LTRIGGER = 17
    const val AXIS_RTRIGGER = 18
    const val AXIS_GAS = 22
    const val AXIS_BRAKE = 23

    const val VENDOR_SONY = 0x054C

    data class Mapping(
        val rightX: Int?,
        val rightY: Int?,
        /** Analog trigger axes; the larger value wins when a pad reports more than one. Empty = digital L2/R2. */
        val leftTrigger: List<Int>,
        val rightTrigger: List<Int>,
    ) {
        val analogTriggers get() = leftTrigger.isNotEmpty() || rightTrigger.isNotEmpty()
    }

    fun detect(axes: Set<Int>, vendorId: Int = 0): Mapping {
        val lt = listOf(AXIS_LTRIGGER, AXIS_BRAKE).filter { it in axes }
        val rt = listOf(AXIS_RTRIGGER, AXIS_GAS).filter { it in axes }
        val hasZ = AXIS_Z in axes && AXIS_RZ in axes
        val hasR = AXIS_RX in axes && AXIS_RY in axes
        return when {
            // Dedicated trigger axes: the right stick is on Z/RZ (or RX/RY if that's all there is).
            lt.isNotEmpty() || rt.isNotEmpty() -> when {
                hasZ -> Mapping(AXIS_Z, AXIS_RZ, lt, rt)
                hasR -> Mapping(AXIS_RX, AXIS_RY, lt, rt)
                else -> Mapping(null, null, lt, rt)
            }
            // Older Sony drivers: right stick Z/RZ, triggers RX/RY.
            vendorId == VENDOR_SONY && hasZ && hasR -> Mapping(AXIS_Z, AXIS_RZ, listOf(AXIS_RX), listOf(AXIS_RY))
            // Xbox-style HID: right stick RX/RY, triggers Z/RZ.
            hasR && hasZ -> Mapping(AXIS_RX, AXIS_RY, listOf(AXIS_Z), listOf(AXIS_RZ))
            hasR -> Mapping(AXIS_RX, AXIS_RY, emptyList(), emptyList())
            // Generic DirectInput: right stick Z/RZ, digital triggers.
            hasZ -> Mapping(AXIS_Z, AXIS_RZ, emptyList(), emptyList())
            else -> Mapping(null, null, emptyList(), emptyList())
        }
    }

    /** Scales a trigger reading to 0..1. Triggers whose range starts at -1 rest at -1. */
    fun normalizeTrigger(value: Float, rangeMin: Float): Float =
        if (rangeMin < -0.5f) ((value + 1f) / 2f).coerceIn(0f, 1f) else value.coerceIn(0f, 1f)
}
