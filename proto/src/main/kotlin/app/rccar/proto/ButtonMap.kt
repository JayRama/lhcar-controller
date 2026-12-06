package app.rccar.proto

/** Things a controller button can do. */
enum class ControllerAction(val title: String) {
    TOGGLE_SPEED("Toggle speed"),
    EMERGENCY_STOP("Emergency stop"),
    OPEN_SETTINGS("Open settings"),
    SNAPSHOT("Take snapshot"),
    ZOOM_IN("Zoom in"),
    ZOOM_OUT("Zoom out"),
}

/**
 * Which controller button triggers which [ControllerAction]; one button per action.
 * Key codes are Android's `KeyEvent.KEYCODE_*` values (kept here so this stays plain Kotlin).
 */
class ButtonMap(bindings: Map<ControllerAction, Int> = DEFAULTS) {
    private val byAction = LinkedHashMap(bindings)

    fun keyFor(action: ControllerAction): Int? = byAction[action]

    fun actionFor(keyCode: Int): ControllerAction? = byAction.entries.firstOrNull { it.value == keyCode }?.key

    /** Binds [keyCode] to [action]; a button bound to another action is taken from it. Returns false if reserved. */
    fun assign(action: ControllerAction, keyCode: Int): Boolean {
        if (isReserved(keyCode)) return false
        byAction.entries.removeAll { it.value == keyCode }
        byAction[action] = keyCode
        return true
    }

    fun bindings(): Map<ControllerAction, Int> = LinkedHashMap(byAction)

    /** Removes the button from [action] (it does nothing until assigned again). */
    fun clear(action: ControllerAction) {
        byAction.remove(action)
    }

    /** "TOGGLE_SPEED=100;EMERGENCY_STOP=97;OPEN_SETTINGS=" (empty = deliberately unassigned). */
    fun serialize(): String = ControllerAction.values().joinToString(";") { "${it.name}=${byAction[it] ?: ""}" }

    companion object {
        const val KEYCODE_DPAD_UP = 19
        const val KEYCODE_DPAD_DOWN = 20
        const val KEYCODE_DPAD_LEFT = 21
        const val KEYCODE_DPAD_RIGHT = 22
        const val KEYCODE_BUTTON_A = 96
        const val KEYCODE_BUTTON_B = 97
        const val KEYCODE_BUTTON_C = 98
        const val KEYCODE_BUTTON_X = 99
        const val KEYCODE_BUTTON_Y = 100
        const val KEYCODE_BUTTON_Z = 101
        const val KEYCODE_BUTTON_L1 = 102
        const val KEYCODE_BUTTON_R1 = 103
        const val KEYCODE_BUTTON_L2 = 104
        const val KEYCODE_BUTTON_R2 = 105
        const val KEYCODE_BUTTON_THUMBL = 106
        const val KEYCODE_BUTTON_THUMBR = 107
        const val KEYCODE_BUTTON_START = 108
        const val KEYCODE_BUTTON_SELECT = 109
        const val KEYCODE_BUTTON_MODE = 110

        val DEFAULTS: Map<ControllerAction, Int> = linkedMapOf(
            ControllerAction.TOGGLE_SPEED to KEYCODE_BUTTON_Y,
            ControllerAction.EMERGENCY_STOP to KEYCODE_BUTTON_B,
            ControllerAction.OPEN_SETTINGS to KEYCODE_BUTTON_START,
            ControllerAction.SNAPSHOT to KEYCODE_BUTTON_X,
            ControllerAction.ZOOM_IN to KEYCODE_BUTTON_R1,
            ControllerAction.ZOOM_OUT to KEYCODE_BUTTON_L1,
        )

        /** D-pad and L2/R2 drive the car; the Xbox / PS button belongs to the system. */
        fun isReserved(keyCode: Int) = keyCode in setOf(
            KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT,
            KEYCODE_BUTTON_L2, KEYCODE_BUTTON_R2, KEYCODE_BUTTON_MODE,
        )

        /** Parses [serialize] output; unknown names are dropped and missing actions get their default button. */
        fun parse(s: String?): ButtonMap {
            val m = ButtonMap(emptyMap())
            val cleared = HashSet<ControllerAction>()
            s?.split(';')?.forEach { part ->
                val kv = part.split('=', limit = 2)
                val action = ControllerAction.values().firstOrNull { it.name == kv.getOrNull(0) } ?: return@forEach
                val value = kv.getOrNull(1) ?: return@forEach
                val key = value.toIntOrNull()
                if (value.isEmpty()) cleared += action else if (key != null) m.assign(action, key)
            }
            for ((a, k) in DEFAULTS) {
                if (a !in cleared && m.keyFor(a) == null && m.actionFor(k) == null) m.byAction[a] = k
            }
            return m
        }

        /** Button name with Xbox and PlayStation labels. */
        fun keyName(keyCode: Int?): String = when (keyCode) {
            null -> "Not set"
            KEYCODE_BUTTON_A -> "A / ✕"
            KEYCODE_BUTTON_B -> "B / ○"
            KEYCODE_BUTTON_X -> "X / □"
            KEYCODE_BUTTON_Y -> "Y / △"
            KEYCODE_BUTTON_L1 -> "LB / L1"
            KEYCODE_BUTTON_R1 -> "RB / R1"
            KEYCODE_BUTTON_L2 -> "LT / L2"
            KEYCODE_BUTTON_R2 -> "RT / R2"
            KEYCODE_BUTTON_THUMBL -> "Left stick press (L3)"
            KEYCODE_BUTTON_THUMBR -> "Right stick press (R3)"
            KEYCODE_BUTTON_START -> "Menu / Options"
            KEYCODE_BUTTON_SELECT -> "View / Share"
            KEYCODE_BUTTON_C -> "C"
            KEYCODE_BUTTON_Z -> "Z"
            in 188..203 -> "Button ${keyCode - 187}" // KEYCODE_BUTTON_1..16 on generic pads
            else -> "Key $keyCode"
        }
    }
}
