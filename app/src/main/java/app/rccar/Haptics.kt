package app.rccar

import android.os.Build
import android.os.VibrationEffect
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.View

/**
 * Small touches of feedback: a tick on the phone for on-screen actions and, on Android 12+, a short
 * rumble on the game controller (if it has motors) for controller actions. Both can be turned off.
 */
class Haptics(private val enabled: () -> Boolean) {
    /** Light tick on the phone (no permission needed). */
    fun tick(view: View) {
        if (enabled()) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Short rumble on controller [deviceId]; [strong] for warnings like the emergency stop. */
    fun rumble(deviceId: Int, strong: Boolean = false) {
        if (!enabled() || Build.VERSION.SDK_INT < 31 || deviceId < 0) return
        val vib = InputDevice.getDevice(deviceId)?.vibratorManager?.defaultVibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            vib.vibrate(VibrationEffect.createOneShot(if (strong) 180L else 50L, if (strong) 255 else 140))
        }
    }
}
