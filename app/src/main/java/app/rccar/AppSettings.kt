package app.rccar

import android.content.Context
import app.rccar.proto.ControlLayout

/** User settings, stored in SharedPreferences. Read them again in onStart/onResume to pick up changes. */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var controlLayout: ControlLayout
        get() = prefs.getString(KEY_LAYOUT, null)?.let { n -> ControlLayout.values().firstOrNull { it.name == n } }
            ?: ControlLayout.TRIGGERS
        set(v) = prefs.edit().putString(KEY_LAYOUT, v.name).apply()

    companion object {
        private const val KEY_LAYOUT = "controller_layout"
    }
}
