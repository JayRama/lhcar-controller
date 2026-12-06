package app.rccar

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.rccar.proto.ButtonMap
import app.rccar.proto.ControlLayout
import app.rccar.proto.ControllerAction
import app.rccar.proto.ControllerAxes
import app.rccar.proto.MAX_TRIM
import app.rccar.proto.limitThrottle
import app.rccar.proto.trimSteer
import app.rccar.ui.MeterView

/**
 * Settings, built in code like the rest of the app. Works with touch and with a game controller
 * (D-pad / stick moves focus, A selects, B goes back).
 */
class SettingsActivity : Activity() {
    private lateinit var settings: AppSettings
    private lateinit var content: LinearLayout
    private val buttonRows = HashMap<ControllerAction, TextView>()

    // Live controller test: a private GamepadInput that only watches (it never drives the car).
    private val testInput = GamepadInput(onChange = { updateTest() }, onAction = { a -> lastButton(a.title) })
    private lateinit var testDevice: TextView
    private lateinit var testButton: TextView
    private lateinit var steerMeter: MeterView
    private lateinit var throttleMeter: MeterView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(16), dp(6))
            setBackgroundColor(BAR)
        }
        bar.addView(Button(this).apply {
            text = "←  Back"
            isAllCaps = false
            textSize = 15f
            setOnClickListener { finish() }
        })
        bar.addView(TextView(this).apply {
            text = "Settings"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), 0, 0, 0)
        })
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(32))
        }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        build()
    }

    private fun build() {
        section("Test your controller")
        val test = card()
        testDevice = label("", 15f)
        test.addView(testDevice)
        steerMeter = MeterView(this, "Steering")
        throttleMeter = MeterView(this, "Throttle")
        test.addView(steerMeter, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        test.addView(throttleMeter, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        testButton = label("Press a button…", 13f).apply { setTextColor(DIM) }
        test.addView(testButton)
        updateTestDevice()

        section("Game controller")
        choice(
            "Layout",
            ControlLayout.values().toList(),
            optionTitle = { it.title },
            description = { it.description },
            current = settings.controlLayout,
        ) { settings.controlLayout = it }
        toggle("Invert steering", null, settings.invertSteer) { settings.invertSteer = it }
        toggle("Invert throttle", null, settings.invertThrottle) { settings.invertThrottle = it }
        slider("Steering response", "Higher = gentler around the centre for finer control", 0, 100, 10,
            settings.steerResponse, { if (it == 0) "Linear" else "$it %" }) { settings.steerResponse = it }

        section("Controller buttons")
        val card = card()
        for (a in ControllerAction.values()) card.addView(buttonRow(a))
        card.addView(Button(this).apply {
            text = "Reset buttons to defaults"
            isAllCaps = false
            setOnClickListener { settings.buttons = ButtonMap(); refreshButtons() }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(6) })
        card.addView(label("D-pad and the triggers always drive; the Xbox / PS button belongs to the system.", 13f)
            .apply { setTextColor(DIM); setPadding(0, dp(6), 0, 0) })
        refreshButtons()

        section("Video")
        toggle("Flip picture 180°", "For a camera mounted upside down. Snapshots are flipped too.", settings.flipVideo) {
            settings.flipVideo = it
        }

        toggle(
            "VR headset view",
            "Side-by-side picture for a phone VR headset. On-screen controls are hidden, so drive with a " +
                "controller; Start / Options comes back here.",
            settings.vrMode,
        ) { settings.vrMode = it }

        section("Touch controls")
        toggle("Hide sticks while using a controller", "They come back when you touch the screen",
            settings.autoHideSticks) { settings.autoHideSticks = it }
        toggle("Right-hand mode", "Throttle on the right, steering on the left", settings.rightHandMode) {
            settings.rightHandMode = it
        }

        section("Feedback")
        toggle("Vibration", "A light tick on the phone, and a short controller rumble (Android 12+, if the controller " +
            "supports it) for speed changes, snapshots and the emergency stop", settings.vibration) { settings.vibration = it }

        section("Help")
        val help = card()
        help.addView(Button(this).apply {
            text = "Show the \"How to drive\" tips again"
            isAllCaps = false
            setOnClickListener {
                settings.tipsSeen = false
                Toast.makeText(this@SettingsActivity, "They'll show next time the app starts", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        section("Driving")
        choice(
            "Speed steps",
            listOf(2, 3),
            optionTitle = { if (it == 2) "2 steps: slow / fast" else "3 steps: slow / medium / fast" },
            description = { if (it == 3) "For cars that have a third speed (the official app offers it on some boards)" else null },
            current = settings.speedLevels,
        ) { settings.speedLevels = it }
        slider("Steering trim", "If the car pulls to one side when going straight, nudge it the other way " +
            "(applied only while driving, so the steering rests centred when stopped)",
            -MAX_TRIM, MAX_TRIM, 2, settings.steerTrim,
            { if (it == 0) "Centre" else if (it < 0) "${-it} % left" else "$it % right" }) { settings.steerTrim = it }
        slider("Max throttle", "Limits top speed for all controls (touch and controller)", 20, 100, 10,
            settings.throttleLimit, { "$it %" }) { settings.throttleLimit = it }
    }

    override fun onResume() {
        super.onResume()
        updateTestDevice()
    }

    override fun onPause() {
        super.onPause()
        testInput.reset()
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            applyTestSettings()
            testInput.onMotion(ev)
            updateTestDevice(ev.device)
        }
        return super.dispatchGenericMotionEvent(ev) // still lets the stick move focus
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0 && KeyEvent.isGamepadButton(ev.keyCode)) {
            applyTestSettings()
            val action = testInput.buttons.actionFor(ev.keyCode)
            lastButton(ButtonMap.keyName(ev.keyCode) + (action?.let { " → ${it.title}" } ?: ""))
        }
        return super.dispatchKeyEvent(ev) // A / B / D-pad keep navigating Settings
    }

    /** The test shows exactly what driving would do with the settings as they are right now. */
    private fun applyTestSettings() {
        testInput.mixer.layout = settings.controlLayout
        testInput.mixer.tuning = settings.tuning
        testInput.buttons = settings.buttons
    }

    private fun updateTest() {
        val thr = limitThrottle(testInput.throttle, settings.throttleLimit)
        steerMeter.show(trimSteer(testInput.steer, settings.steerTrim, thr))
        throttleMeter.show(thr)
    }

    private fun lastButton(text: String) {
        testButton.text = "Last button: $text"
    }

    private fun updateTestDevice(dev: InputDevice? = null) {
        val d = dev ?: InputDevice.getDeviceIds().asSequence().mapNotNull { InputDevice.getDevice(it) }
            .firstOrNull { GamepadInput.isGamepad(it) }
        testDevice.text = if (d == null) {
            "No controller connected. Pair one in Android's Bluetooth settings."
        } else {
            val m = ControllerAxes.detect(d.motionRanges.map { it.axis }.toSet(), d.vendorId)
            val trig = if (m.analogTriggers) "analog triggers" else "digital L2 / R2"
            "🎮  ${d.name}  ·  $trig"
        }
    }

    /** One action: name on the left, current button on the right; select it to press a new button. */
    private fun buttonRow(action: ControllerAction): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(12), dp(4), dp(12))
            isFocusable = true
            isClickable = true
            background = getDrawable(android.R.drawable.list_selector_background)
            setOnClickListener { assignButton(action) }
        }
        row.addView(label(action.title), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val value = label("").apply { setTextColor(ACCENT) }
        buttonRows[action] = value
        row.addView(value)
        return row
    }

    private fun refreshButtons() {
        val map = settings.buttons
        for ((a, tv) in buttonRows) tv.text = ButtonMap.keyName(map.keyFor(a))
    }

    private fun assignButton(action: ControllerAction) {
        val dlg = AlertDialog.Builder(this)
            .setTitle(action.title)
            .setMessage("Press a button on the controller…")
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Clear") { _, _ ->
                settings.buttons = settings.buttons.apply { clear(action) }
                refreshButtons()
            }
            .create()
        dlg.setOnKeyListener { d, code, ev ->
            if (!isControllerButton(code)) return@setOnKeyListener false // D-pad still moves focus to Cancel
            if (ev.action != KeyEvent.ACTION_DOWN || ev.repeatCount != 0) return@setOnKeyListener true
            val map = settings.buttons
            val taken = map.actionFor(code)
            if (!map.assign(action, code)) {
                Toast.makeText(this, "${ButtonMap.keyName(code)} is used for driving", Toast.LENGTH_SHORT).show()
            } else {
                settings.buttons = map
                if (taken != null && taken != action) {
                    Toast.makeText(this, "${taken.title} is now unassigned", Toast.LENGTH_SHORT).show()
                }
                refreshButtons()
                d.dismiss()
            }
            true
        }
        dlg.show()
    }

    private fun isControllerButton(code: Int) =
        KeyEvent.isGamepadButton(code) && code != KeyEvent.KEYCODE_BUTTON_MODE

    // ---- building blocks --------------------------------------------------------------------

    internal fun section(title: String) {
        content.addView(TextView(this).apply {
            text = title.uppercase()
            setTextColor(ACCENT)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            setPadding(0, dp(20), 0, dp(6))
        })
    }

    internal fun <T> choice(
        heading: String,
        options: List<T>,
        optionTitle: (T) -> String,
        description: (T) -> String?,
        current: T,
        onPick: (T) -> Unit,
    ) {
        val card = card()
        card.addView(label(heading))
        val group = RadioGroup(this)
        options.forEachIndexed { i, opt ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                val d = description(opt)
                text = if (d == null) optionTitle(opt) else "${optionTitle(opt)}\n$d"
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(dp(8), dp(10), 0, dp(10))
                isChecked = opt == current
            }
            group.addView(rb)
            rb.setOnCheckedChangeListener { _, checked -> if (checked) onPick(options[i]) }
        }
        card.addView(group)
    }

    internal fun toggle(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        val card = card()
        card.addView(Switch(this).apply {
            text = if (summary == null) title else "$title\n$summary"
            setTextColor(Color.WHITE)
            textSize = 16f
            isChecked = checked
            setPadding(0, dp(6), 0, dp(6))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        })
    }

    /** Slider with [step]; the D-pad / stick moves it one step at a time when focused. */
    internal fun slider(
        title: String, summary: String?, min: Int, max: Int, step: Int, value: Int,
        format: (Int) -> String, onChange: (Int) -> Unit,
    ) {
        val card = card()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(label(title), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val valueText = label(format(value)).apply { setTextColor(ACCENT) }
        head.addView(valueText)
        card.addView(head)
        if (summary != null) card.addView(label(summary, 13f).apply { setTextColor(DIM) })
        card.addView(SeekBar(this).apply {
            this.max = (max - min) / step
            progress = (value.coerceIn(min, max) - min) / step
            keyProgressIncrement = 1
            setPadding(dp(8), dp(12), dp(8), dp(4))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    val v = min + p * step
                    valueText.text = format(v)
                    onChange(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        })
    }

    internal fun card(): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply { setColor(CARD); cornerRadius = dp(12).toFloat() }
        }
        content.addView(c, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(10) })
        return c
    }

    internal fun label(text: String, size: Float = 16f) = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = size
    }

    internal fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    companion object {
        const val BG = 0xFF101418.toInt()
        const val BAR = 0xFF1A2027.toInt()
        const val CARD = 0xFF1C232B.toInt()
        const val ACCENT = 0xFF4F9CF9.toInt()
        const val DIM = 0xFF9AA0A6.toInt()
    }
}
