package app.rccar

import android.content.Context
import app.rccar.proto.ButtonMap
import app.rccar.proto.ControlLayout
import app.rccar.proto.ControlTuning

/** User settings, stored in SharedPreferences. Read them again in onStart/onResume to pick up changes. */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var controlLayout: ControlLayout
        get() = prefs.getString(KEY_LAYOUT, null)?.let { n -> ControlLayout.values().firstOrNull { it.name == n } }
            ?: ControlLayout.TRIGGERS
        set(v) = prefs.edit().putString(KEY_LAYOUT, v.name).apply()

    var invertSteer: Boolean
        get() = prefs.getBoolean("invert_steer", false)
        set(v) = prefs.edit().putBoolean("invert_steer", v).apply()

    var invertThrottle: Boolean
        get() = prefs.getBoolean("invert_throttle", false)
        set(v) = prefs.edit().putBoolean("invert_throttle", v).apply()

    /** 0 = linear .. 100 = gentlest around the centre. */
    var steerResponse: Int
        get() = prefs.getInt("steer_response", 0)
        set(v) = prefs.edit().putInt("steer_response", v).apply()

    /** Max throttle, percent of full (applies to touch and controller). */
    var throttleLimit: Int
        get() = prefs.getInt("throttle_limit", 100)
        set(v) = prefs.edit().putInt("throttle_limit", v).apply()

    var buttons: ButtonMap
        get() = ButtonMap.parse(prefs.getString("buttons", null))
        set(v) = prefs.edit().putString("buttons", v.serialize()).apply()

    /** Turn the camera picture 180° (camera mounted upside down). */
    var flipVideo: Boolean
        get() = prefs.getBoolean("flip_video", false)
        set(v) = prefs.edit().putBoolean("flip_video", v).apply()

    /** On-screen sticks swapped: throttle on the right, steering on the left. */
    var rightHandMode: Boolean
        get() = prefs.getBoolean("right_hand_mode", false)
        set(v) = prefs.edit().putBoolean("right_hand_mode", v).apply()

    /** Steering offset in percent (-30..30) for a car that drifts to one side. */
    var steerTrim: Int
        get() = prefs.getInt("steer_trim", 0)
        set(v) = prefs.edit().putInt("steer_trim", v).apply()

    /** Number of speed steps the Speed button cycles through (2, or 3 on boards that support it). */
    var speedLevels: Int
        get() = prefs.getInt("speed_levels", 2).coerceIn(2, 3)
        set(v) = prefs.edit().putInt("speed_levels", v).apply()

    /** Side-by-side picture for a phone VR headset (on-screen controls hidden). */
    var vrMode: Boolean
        get() = prefs.getBoolean("vr_mode", false)
        set(v) = prefs.edit().putBoolean("vr_mode", v).apply()

    /** Fade the on-screen sticks out while a game controller is in use. */
    var autoHideSticks: Boolean
        get() = prefs.getBoolean("auto_hide_sticks", true)
        set(v) = prefs.edit().putBoolean("auto_hide_sticks", v).apply()

    /** Haptic ticks on the phone and rumble on the controller. */
    var vibration: Boolean
        get() = prefs.getBoolean("vibration", true)
        set(v) = prefs.edit().putBoolean("vibration", v).apply()

    /** The first-launch "How to drive" guide has been shown. */
    var tipsSeen: Boolean
        get() = prefs.getBoolean("tips_seen", false)
        set(v) = prefs.edit().putBoolean("tips_seen", v).apply()

    val tuning get() = ControlTuning(invertSteer, invertThrottle, steerResponse / 100f)

    companion object {
        private const val KEY_LAYOUT = "controller_layout"
    }
}
