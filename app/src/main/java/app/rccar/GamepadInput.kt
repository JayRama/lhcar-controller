package app.rccar

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import app.rccar.proto.ButtonMap
import app.rccar.proto.ControllerAction
import app.rccar.proto.ControllerAxes
import app.rccar.proto.GamepadMixer
import app.rccar.proto.GamepadMixer.Axis
import kotlin.math.max

/**
 * Feeds Android game-controller events (Xbox, PlayStation, 8BitDo and generic HID pads) into a
 * [GamepadMixer]. Which axes carry the right stick and triggers is worked out per device by
 * [ControllerAxes]. Buttons trigger actions through a user-editable [ButtonMap] (defaults: Y / Triangle
 * toggles speed, B / Circle stops, Start / Options opens Settings). Every gamepad key event is consumed,
 * so the controller can't press on-screen buttons or send Back (B / Circle would otherwise close the app).
 */
class GamepadInput(
    private val onChange: () -> Unit,
    /** Called on the input thread for button actions other than the emergency stop (handled here). */
    private val onAction: (ControllerAction) -> Unit,
) {
    val mixer = GamepadMixer()

    @Volatile var buttons = ButtonMap()

    /** Controller that sent the last input (for rumble), or -1. */
    @Volatile var lastDeviceId = -1
        private set

    val steer get() = mixer.steer
    val throttle get() = mixer.throttle

    fun isActive(now: Long) = mixer.isActive(now)

    private val mappings = HashMap<Int, ControllerAxes.Mapping>()

    private fun mappingFor(dev: InputDevice?): ControllerAxes.Mapping {
        if (dev == null) return ControllerAxes.detect(emptySet())
        return mappings.getOrPut(dev.id) {
            ControllerAxes.detect(dev.motionRanges.map { it.axis }.toSet(), dev.vendorId)
        }
    }

    /** Returns true if the event came from a gamepad and was handled. */
    fun onMotion(e: MotionEvent): Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.actionMasked != MotionEvent.ACTION_MOVE) return false
        val dev = e.device
        lastDeviceId = e.deviceId
        val m = mappingFor(dev)
        fun flat(a: Int) = max(dev?.getMotionRange(a, e.source)?.flat ?: 0f, GamepadMixer.STICK_DEAD_ZONE)
        fun trigger(axes: List<Int>) = axes.maxOfOrNull {
            ControllerAxes.normalizeTrigger(e.getAxisValue(it), dev?.getMotionRange(it, e.source)?.min ?: 0f)
        } ?: 0f

        var changed = mixer.setAxis(Axis.STICK_X, e.getAxisValue(MotionEvent.AXIS_X), flat(MotionEvent.AXIS_X))
        changed = mixer.setAxis(Axis.STICK_Y, -e.getAxisValue(MotionEvent.AXIS_Y), flat(MotionEvent.AXIS_Y)) || changed
        m.rightX?.let { changed = mixer.setAxis(Axis.RIGHT_X, e.getAxisValue(it), flat(it)) || changed }
        m.rightY?.let { changed = mixer.setAxis(Axis.RIGHT_Y, -e.getAxisValue(it), flat(it)) || changed }
        changed = mixer.setAxis(Axis.HAT_X, e.getAxisValue(MotionEvent.AXIS_HAT_X)) || changed
        if (m.analogTriggers) {
            changed = mixer.setAxis(Axis.RIGHT_TRIGGER, trigger(m.rightTrigger)) || changed
            changed = mixer.setAxis(Axis.LEFT_TRIGGER, trigger(m.leftTrigger)) || changed
        }
        if (changed) onChange()
        return true
    }

    /** Returns true if the key event came from a gamepad (and is therefore consumed). */
    fun onKey(e: KeyEvent): Boolean {
        val src = e.source
        val fromPad = (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            ((src and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD && isGamepad(e.device))
        if (!fromPad || e.keyCode == KeyEvent.KEYCODE_BUTTON_MODE) return false
        val down = e.action == KeyEvent.ACTION_DOWN
        lastDeviceId = e.deviceId
        val digitalTriggers = !mappingFor(e.device).analogTriggers
        val action = buttons.actionFor(e.keyCode)
        val changed = when {
            action == ControllerAction.EMERGENCY_STOP -> {
                if (down && e.repeatCount == 0) onAction(action) // for feedback; the stop itself happens here
                down && mixer.emergencyStop()
            }
            action != null -> { if (down && e.repeatCount == 0) onAction(action); false }
            else -> when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> mixer.setDpadX(if (down) -1f else 0f)
                KeyEvent.KEYCODE_DPAD_RIGHT -> mixer.setDpadX(if (down) 1f else 0f)
                // Pads without analog triggers send L2/R2 as buttons; analog pads send both, so ignore the keys there.
                KeyEvent.KEYCODE_BUTTON_R2 -> digitalTriggers && mixer.setTriggerButton(Axis.RIGHT_TRIGGER, down)
                KeyEvent.KEYCODE_BUTTON_L2 -> digitalTriggers && mixer.setTriggerButton(Axis.LEFT_TRIGGER, down)
                else -> false
            }
        }
        if (changed) onChange()
        return true
    }

    /** Controller disconnected or app backgrounded: back to neutral. */
    fun reset() {
        mappings.clear()
        if (mixer.reset()) onChange()
    }

    companion object {
        fun isGamepad(d: InputDevice?): Boolean {
            if (d == null || d.isVirtual) return false
            val s = d.sources
            return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        }

        /** Name of the first connected gamepad, or null. */
        fun connectedName(): String? = InputDevice.getDeviceIds()
            .asSequence().mapNotNull { InputDevice.getDevice(it) }.firstOrNull { isGamepad(it) }?.name
    }
}
