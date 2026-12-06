package app.rccar

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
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
import app.rccar.proto.ControlLayout

/**
 * Settings, built in code like the rest of the app. Works with touch and with a game controller
 * (D-pad / stick moves focus, A selects, B goes back).
 */
class SettingsActivity : Activity() {
    private lateinit var settings: AppSettings
    private lateinit var content: LinearLayout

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

        section("Driving")
        slider("Max throttle", "Limits top speed for all controls (touch and controller)", 20, 100, 10,
            settings.throttleLimit, { "$it %" }) { settings.throttleLimit = it }
    }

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
