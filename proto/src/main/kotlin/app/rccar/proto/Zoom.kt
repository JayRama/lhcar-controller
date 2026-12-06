package app.rccar.proto

/** Digital zoom of the camera picture: 1× (whole picture) up to [MAX]. */
object Zoom {
    const val MIN = 1f
    const val MAX = 4f

    /** Steps the controller's zoom buttons move through. */
    val STEPS = floatArrayOf(1f, 1.5f, 2f, 3f, 4f)

    fun clamp(z: Float): Float = if (z.isNaN()) MIN else z.coerceIn(MIN, MAX)

    /** Next step above [z] (stays at [MAX]). */
    fun stepIn(z: Float): Float = STEPS.firstOrNull { it > z + 0.01f } ?: MAX

    /** Next step below [z] (stays at [MIN]). */
    fun stepOut(z: Float): Float = STEPS.lastOrNull { it < z - 0.01f } ?: MIN

    /** "1.5×", "2×" */
    fun label(z: Float): String {
        val r = Math.round(z * 10) / 10f
        return (if (r % 1f == 0f) r.toInt().toString() else r.toString()) + "×"
    }
}
