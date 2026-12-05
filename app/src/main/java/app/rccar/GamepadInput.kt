package app.rccar

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import app.rccar.proto.GamepadMixer
import app.rccar.proto.GamepadMixer.Axis
import kotlin.math.max

/**
 * Feeds Android game-controller events (e.g. an Xbox Series X|S controller over Bluetooth) into a
 * [GamepadMixer]. Y toggles speed. Every gamepad key event is consumed, so the controller can't
 * press on-screen buttons or send Back (B would otherwise close the app).
 */
class GamepadInput(private val onToggleSpeed: () -> Unit, private val onChange: () -> Unit) {
    val mixer = GamepadMixer()

    val steer get() = mixer.steer
    val throttle get() = mixer.throttle

    fun isActive(now: Long) = mixer.isActive(now)

    /** Returns true if the event came from a gamepad and was handled. */
    fun onMotion(e: MotionEvent): Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.actionMasked != MotionEvent.ACTION_MOVE) return false
        val dev = e.device
        fun stick(a: Int) = max(dev?.getMotionRange(a, e.source)?.flat ?: 0f, GamepadMixer.STICK_DEAD_ZONE)
        var changed = mixer.setAxis(Axis.STICK_X, e.getAxisValue(MotionEvent.AXIS_X), stick(MotionEvent.AXIS_X))
        changed = mixer.setAxis(Axis.RIGHT_Y, -e.getAxisValue(MotionEvent.AXIS_RZ), stick(MotionEvent.AXIS_RZ)) || changed
        changed = mixer.setAxis(Axis.HAT_X, e.getAxisValue(MotionEvent.AXIS_HAT_X)) || changed
        // Controllers report triggers as LTRIGGER/RTRIGGER, BRAKE/GAS, or both.
        changed = mixer.setAxis(Axis.RIGHT_TRIGGER,
            max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))) || changed
        changed = mixer.setAxis(Axis.LEFT_TRIGGER,
            max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))) || changed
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
        val changed = when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_Y -> { if (down && e.repeatCount == 0) onToggleSpeed(); false }
            KeyEvent.KEYCODE_BUTTON_B -> down && mixer.emergencyStop()
            KeyEvent.KEYCODE_DPAD_LEFT -> mixer.setDpadX(if (down) -1f else 0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> mixer.setDpadX(if (down) 1f else 0f)
            else -> false
        }
        if (changed) onChange()
        return true
    }

    /** Controller disconnected or app backgrounded: back to neutral. */
    fun reset() {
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
