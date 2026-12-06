package app.rccar

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.input.InputManager
import android.media.MediaActionSound
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.rccar.proto.ButtonMap
import app.rccar.proto.CarDriver
import app.rccar.proto.ChipDetector
import app.rccar.proto.Logger
import app.rccar.proto.VideoSink
import app.rccar.proto.ControllerAction
import app.rccar.proto.SpeedLevels
import app.rccar.proto.WlFrame
import app.rccar.proto.Zoom
import app.rccar.proto.limitThrottle
import app.rccar.proto.trimSteer
import app.rccar.ui.AspectFrame
import app.rccar.ui.H264Decoder
import app.rccar.ui.H264View
import app.rccar.ui.JoystickView
import app.rccar.ui.JpegView
import app.rccar.ui.VideoTransform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), WifiLink.Listener, VideoSink {
    private val scope = MainScope()
    private lateinit var wifi: WifiLink

    private lateinit var aspectFrame: AspectFrame
    private lateinit var videoView: H264View
    private lateinit var jpegView: JpegView
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var speedButton: Button
    private lateinit var throttle: JoystickView
    private lateinit var steering: JoystickView

    private lateinit var snapshots: Snapshots
    private lateinit var flash: View
    private val shutter = MediaActionSound()
    @Volatile private var videoWidth = 0
    @Volatile private var videoHeight = 0
    private var snapshotBusy = false
    private var zoom = 1f
    private var sticksShown = true
    private val haptics = Haptics { settings.vibration }
    private lateinit var topBar: LinearLayout
    private lateinit var exitVr: Button
    @Volatile private var lastVideoIsH264 = false
    private lateinit var tilt: TiltInput
    private lateinit var tiltButton: Button
    @Volatile private var tiltOn = false
    private lateinit var zoomBadge: TextView

    private val h264 = H264Decoder(
        onSize = { w, h ->
            videoWidth = w
            videoHeight = h
            runOnUiThread { if (h > 0) aspectFrame.aspect = w.toFloat() / h }
        },
        log = { log(it) },
    )

    @Volatile private var driver: CarDriver? = null
    private var driverJob: Job? = null
    private var carIp: String? = null
    private var wifiText = ""
    @Volatile private var speedLevel = 0
    @Volatile private var throttleLimit = 100
    @Volatile private var steerTrim = 0
    private var speedLevels = 2
    private var started = false
    private var foreground = false
    private val logLines = ArrayDeque<String>()
    private val logger = Logger { log(it) }

    private val gamepad: GamepadInput = GamepadInput(
        onChange = {
            steering.showExternal(if (gamepad.steer == 0f && tiltOn) tilt.steer else gamepad.steer)
            throttle.showExternal(gamepad.throttle)
        },
        onAction = { a -> runOnUiThread { onControllerAction(a) } },
    )
    private lateinit var settings: AppSettings
    private val inputDevices = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            val dev = android.view.InputDevice.getDevice(deviceId)
            if (GamepadInput.isGamepad(dev)) {
                log("Controller connected")
                val start = ButtonMap.keyName(settings.buttons.keyFor(ControllerAction.OPEN_SETTINGS))
                Toast.makeText(this@MainActivity, "🎮 ${dev?.name ?: "Controller"} connected · $start for settings",
                    Toast.LENGTH_LONG).show()
            }
        }
        override fun onInputDeviceRemoved(deviceId: Int) {
            gamepad.reset() // a disconnected controller must not leave the car driving
            log("Controller disconnected")
        }
        override fun onInputDeviceChanged(deviceId: Int) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        settings = AppSettings(this)
        snapshots = Snapshots(this)
        tilt = TiltInput(this, { display }) { v -> if (gamepad.steer == 0f) steering.showExternal(v) }
        shutter.load(MediaActionSound.SHUTTER_CLICK)
        buildUi()
        wifi = WifiLink(this, this)
        getSystemService(InputManager::class.java).registerInputDeviceListener(inputDevices, null)
        startControlLoop()
        startStatusLoop()
        val missing = permissionsNeeded().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) begin() else requestPermissions(missing.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        begin()
    }

    private fun permissionsNeeded() = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    }

    private fun begin() {
        if (started) return
        started = true
        if (!settings.tipsSeen) {
            showTips { settings.tipsSeen = true; connectToCar() }
        } else {
            connectToCar()
        }
    }

    private fun connectToCar() {
        val saved = wifi.saved
        if (saved != null) wifi.connect(saved) else showWifiPicker()
    }

    /** One-time quick guide, shown on first launch (and from Settings → Show tips). */
    private fun showTips(then: () -> Unit = {}) {
        val b = settings.buttons
        fun key(a: ControllerAction) = ButtonMap.keyName(b.keyFor(a))
        val msg = buildString {
            append("📱  Touch\n")
            val (l, r) = if (settings.rightHandMode) "steer" to "forward / back" else "forward / back" to "steer"
            append("•  Left stick: $l.  Right stick: $r.\n")
            append("•  Tilt: steer by turning the phone.  📷: save a snapshot.\n")
            append("•  Pinch the picture to zoom, double-tap to reset.\n\n")
            append("🎮  Game controller (pair it in Android's Bluetooth settings)\n")
            append("•  ").append(settings.controlLayout.description).append(".\n")
            append("•  ${key(ControllerAction.EMERGENCY_STOP)}: emergency stop.  ${key(ControllerAction.TOGGLE_SPEED)}: speed.\n")
            append("•  ${key(ControllerAction.SNAPSHOT)}: snapshot.  ${key(ControllerAction.ZOOM_IN)}, ${key(ControllerAction.ZOOM_OUT)}: zoom in, out.\n")
            append("•  ${key(ControllerAction.OPEN_SETTINGS)}: settings (layouts, buttons, VR and more).")
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("How to drive")
            .setMessage(msg)
            .setPositiveButton("Got it") { _, _ -> }
            .setOnDismissListener { then() }
            .show()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onStart() {
        super.onStart()
        foreground = true
        applySettings()
        if (tiltOn) tilt.start()
        carIp?.let { startDriver(it) }
    }

    override fun onStop() {
        super.onStop()
        foreground = false
        gamepad.reset()
        tilt.stop()
        stopDriver()
    }

    override fun onDestroy() {
        super.onDestroy()
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(inputDevices)
        stopDriver()
        wifi.release()
        jpegView.shutdown()
        snapshots.shutdown()
        shutter.release()
        scope.cancel()
    }

    // ---- WiFi -------------------------------------------------------------------------------

    override fun onCarNetwork(network: Network, localIp: String?, bssid: String?) = runOnUiThread {
        carIp = localIp
        if (localIp == null) {
            log("car WiFi has no IPv4 address yet")
            return@runOnUiThread
        }
        if (foreground) startDriver(localIp)
    }

    override fun onCarNetworkLost() = runOnUiThread {
        carIp = null
        stopDriver()
    }

    override fun onWifiStatus(text: String) = runOnUiThread {
        wifiText = text
        log(text)
    }

    private fun showWifiPicker() {
        wifi.startScan()
        val results = wifi.scanResults()
        val names = results.map { r ->
            val ssid = WifiLink.ssidOf(r)
            (if (WifiLink.looksLikeCar(ssid)) "🚗 " else "") + ssid + (if (WifiLink.isOpen(r)) "" else "  🔒")
        }
        val b = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Pick the car's WiFi")
            .setNeutralButton("Rescan") { _, _ ->
                wifi.startScan()
                status.text = "Scanning…"
                scope.launch { delay(3000); showWifiPicker() }
            }
            .setNegativeButton("Type name") { _, _ -> askText("WiFi name", false) { ssid -> askPassword(ssid, null, false) } }
        if (names.isEmpty()) {
            b.setMessage("No networks found yet. Turn the car on, make sure Location is enabled, then tap Rescan.")
        } else {
            b.setItems(names.toTypedArray()) { _, i ->
                val r = results[i]
                val ssid = WifiLink.ssidOf(r)
                askPassword(ssid, r.BSSID, WifiLink.isOpen(r))
            }
        }
        b.show()
    }

    private fun askPassword(ssid: String, bssid: String?, open: Boolean) {
        if (open) return chooseCar(WifiLink.SavedCar(ssid, null, bssid))
        askText("Password for \"$ssid\" (leave empty if none)", true) { pass ->
            chooseCar(WifiLink.SavedCar(ssid, pass.ifEmpty { null }, bssid))
        }
    }

    private fun askText(title: String, password: Boolean, then: (String) -> Unit) {
        val edit = EditText(this).apply {
            inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setView(edit)
            .setPositiveButton("OK") { _, _ -> then(edit.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseCar(car: WifiLink.SavedCar) {
        if (car.ssid.isEmpty()) return
        wifi.saved = car
        stopDriver()
        wifi.connect(car)
    }

    // ---- driver -----------------------------------------------------------------------------

    private fun startDriver(localIp: String) {
        stopDriver()
        val target = ChipDetector.fromLocalIp(localIp)
        if (target == null) {
            log("Unknown car network (phone IP $localIp) — is this the car's WiFi?")
            return
        }
        log("Car detected: $target")
        driverJob = scope.launch {
            delay(400) // let the BSSID arrive (JR boards need it)
            val d = ChipDetector.create(target, this@MainActivity, logger, wifi.bssid)
            driver = d
            try {
                d.run()
            } finally {
                if (driver === d) driver = null
            }
        }
    }

    private fun stopDriver() {
        driverJob?.cancel()
        driverJob = null
        driver = null
        h264.reset()
        jpegView.clear()
        snapshots.clear()
    }

    override fun onH264(data: ByteArray, off: Int, len: Int) {
        lastVideoIsH264 = true
        snapshots.noteH264()
        h264.feed(data, off, len)
    }

    override fun onJpeg(data: ByteArray, off: Int, len: Int) {
        lastVideoIsH264 = false
        snapshots.noteJpeg(data, off, len)
        jpegView.submit(data, off, len)
    }

    /** Saves the current camera frame (without any of the on-screen controls) to Photos. */
    private fun takeSnapshot() {
        if (snapshotBusy) return
        if (!snapshots.hasVideo()) {
            Toast.makeText(this, "No camera picture yet", Toast.LENGTH_SHORT).show()
            return
        }
        snapshotBusy = true
        snapshots.take(videoView, videoWidth, videoHeight, settings.flipVideo) { uri, err ->
            snapshotBusy = false
            if (uri == null) {
                Toast.makeText(this, err ?: "Snapshot failed", Toast.LENGTH_SHORT).show()
                return@take
            }
            shutter.play(MediaActionSound.SHUTTER_CLICK)
            haptics.rumble(gamepad.lastDeviceId)
            flash.animate().cancel()
            flash.alpha = 0.8f
            flash.animate().alpha(0f).setDuration(300).start()
            Toast.makeText(this, "Saved to Photos › LHCar", Toast.LENGTH_SHORT).show()
            log("snapshot saved: $uri")
        }
    }

    /**
     * Same behaviour as the original: send every 70 ms while a stick (or the controller) is in use, and for
     * 3 s after release. A finger on an on-screen stick overrides the controller for that axis.
     */
    private fun startControlLoop() = scope.launch(Dispatchers.Default) {
        while (isActive) {
            delay(70)
            val d = driver ?: continue
            val now = System.currentTimeMillis()
            val tiltSteer = if (tiltOn) tilt.steer else 0f
            val active = throttle.touching || steering.touching ||
                now - maxOf(throttle.releasedAt, steering.releasedAt) < 3000 || gamepad.isActive(now) || tiltSteer != 0f
            val raw = when {
                steering.touching -> steering.value
                gamepad.steer != 0f -> gamepad.steer
                else -> tiltSteer
            }
            val thr = limitThrottle(if (throttle.touching) throttle.value else gamepad.throttle, throttleLimit)
            val steer = trimSteer(raw, steerTrim, thr)
            if (active) d.sendControl(WlFrame.build(steer, thr, 0f, speedLevel))
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (!gamepad.onMotion(ev)) return super.dispatchGenericMotionEvent(ev)
        if (gamepad.steer != 0f || gamepad.throttle != 0f) setSticksShown(false)
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!gamepad.onKey(event)) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) setSticksShown(false)
        return true
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) setSticksShown(true)
        return super.dispatchTouchEvent(ev)
    }

    /**
     * The on-screen sticks fade out while a game controller is being used (if enabled in Settings) and come
     * back as soon as the screen is touched. They keep working while faded: a touch on one still drives.
     */
    private fun setSticksShown(shown: Boolean) {
        if (!shown && !settings.autoHideSticks) return
        if (shown == sticksShown) return
        sticksShown = shown
        val a = if (shown) 1f else 0f
        for (v in listOf(throttle, steering)) v.animate().alpha(a).setDuration(if (shown) 150 else 400).start()
    }

    /** Picks up changes made in [SettingsActivity]. */
    private fun applySettings() {
        gamepad.mixer.layout = settings.controlLayout
        gamepad.mixer.tuning = settings.tuning
        gamepad.buttons = settings.buttons
        throttleLimit = settings.throttleLimit
        steerTrim = settings.steerTrim
        speedLevels = settings.speedLevels
        if (speedLevel >= speedLevels) speedLevel = speedLevels - 1
        showSpeed()
        placeSticks(swapped = settings.rightHandMode)
        if (!settings.autoHideSticks) setSticksShown(true)
        applyVideoTransform()
    }

    private fun onControllerAction(a: ControllerAction) {
        if (a == ControllerAction.TOGGLE_SPEED) haptics.rumble(gamepad.lastDeviceId)
        when (a) {
            ControllerAction.TOGGLE_SPEED -> toggleSpeed()
            ControllerAction.OPEN_SETTINGS -> openSettings()
            ControllerAction.SNAPSHOT -> takeSnapshot()
            ControllerAction.ZOOM_IN -> setZoom(Zoom.stepIn(zoom))
            ControllerAction.ZOOM_OUT -> setZoom(Zoom.stepOut(zoom))
            ControllerAction.EMERGENCY_STOP -> haptics.rumble(gamepad.lastDeviceId, strong = true) // stop is done in GamepadInput
        }
    }

    /** Digital zoom (pinch on the picture, or the controller's zoom buttons); double-tap resets. */
    private fun setZoom(z: Float) {
        zoom = Zoom.clamp(z)
        applyVideoTransform()
        zoomBadge.text = Zoom.label(zoom)
        zoomBadge.visibility = if (zoom > 1.01f) View.VISIBLE else View.GONE
    }

    private fun applyVideoTransform() {
        val vr = settings.vrMode
        val t = VideoTransform(flip = settings.flipVideo, zoom = zoom, stereo = vr)
        videoView.transform = t
        jpegView.transform = t
        // H.264 frames are copied into the JPEG view, which draws them once per eye.
        val wasVr = videoView.onFrame != null
        videoView.onFrame = if (vr) { v -> if (lastVideoIsH264) jpegView.showFrom(v) } else null
        if (wasVr && !vr && lastVideoIsH264) jpegView.clear()
        // Headset: nothing but the picture (drive with a controller; Start opens Settings).
        val controls = if (vr) View.GONE else View.VISIBLE
        topBar.visibility = controls
        throttle.visibility = controls
        steering.visibility = controls
        exitVr.visibility = if (vr) View.VISIBLE else View.GONE
    }

    /** Tilt-to-steer on/off (the on-screen steering stick and the controller still take over when used). */
    private fun setTilt(on: Boolean) {
        if (on && !tilt.available) {
            Toast.makeText(this, "This phone has no tilt sensor", Toast.LENGTH_SHORT).show()
            return
        }
        tiltOn = on
        tiltButton.text = if (on) "Tilt ✓" else "Tilt"
        if (on) tilt.start() else tilt.stop()
        if (!on) steering.showExternal(gamepad.steer)
    }

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun toggleSpeed() {
        speedLevel = SpeedLevels.next(speedLevel, speedLevels)
        showSpeed()
    }

    private fun showSpeed() {
        speedButton.text = "Speed: " + SpeedLevels.name(speedLevel, speedLevels)
    }

    private fun startStatusLoop() = scope.launch {
        var lastFrames = 0L
        while (isActive) {
            delay(1000)
            val d = driver
            val fps = if (d != null) d.framesReceived - lastFrames else 0
            lastFrames = d?.framesReceived ?: 0
            val pad = if (GamepadInput.connectedName() != null) "   🎮" else ""
            val (dot, text) = when {
                d == null -> DOT_OFF to wifiText.ifEmpty { "Not connected" }
                d.framesReceived == 0L -> DOT_WAIT to "${d.name} · connecting video…"
                else -> DOT_OK to "${d.name} · $fps fps"
            }
            status.text = SpannableString("●  $text$pad").apply {
                setSpan(ForegroundColorSpan(dot), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private fun log(msg: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + " " + msg
        android.util.Log.i("RCCar", msg)
        runOnUiThread {
            logLines.addLast(line)
            while (logLines.size > 14) logLines.removeFirst()
            logView.text = logLines.joinToString("\n")
        }
    }

    // ---- UI ---------------------------------------------------------------------------------

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        aspectFrame = AspectFrame(this)
        videoView = H264View(this, h264)
        aspectFrame.addView(videoView)
        root.addView(aspectFrame, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        jpegView = JpegView(this)
        root.addView(jpegView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val pinch = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean { setZoom(zoom * d.scaleFactor); return true }
        })
        val taps = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean { setZoom(1f); return true }
        })
        jpegView.setOnTouchListener { _, e -> pinch.onTouchEvent(e); taps.onTouchEvent(e); true }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // Soft fade from the top instead of a hard strip, so the picture shows through.
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x99000000.toInt(), 0x00000000))
            setPadding(dp(16), dp(8), dp(12), dp(18))
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; text = "Starting…"
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        bar.addView(status, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        speedButton = smallButton("Speed: slow") { haptics.tick(speedButton); toggleSpeed() }
        bar.addView(speedButton)
        bar.addView(smallButton("Log") { logView.visibility = if (logView.visibility == View.VISIBLE) View.GONE else View.VISIBLE })
        bar.addView(smallButton("WiFi") { showWifiPicker() })
        tiltButton = smallButton("Tilt") { haptics.tick(tiltButton); setTilt(!tiltOn) }
        bar.addView(tiltButton)
        bar.addView(smallButton("📷") { haptics.tick(jpegView); takeSnapshot() })
        bar.addView(smallButton("⚙") { openSettings() })
        root.addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP))
        topBar = bar
        exitVr = smallButton("✕ VR") {
            settings.vrMode = false
            applyVideoTransform()
        }.apply { alpha = 0.6f; visibility = View.GONE }
        root.addView(exitVr, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(8); rightMargin = dp(8)
        })

        logView = TextView(this).apply {
            setTextColor(0xFFB0FFB0.toInt()); textSize = 11f; typeface = Typeface.MONOSPACE
            setBackgroundColor(0xAA000000.toInt()); setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
        }
        root.addView(logView, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP).apply { topMargin = dp(48) })

        throttle = JoystickView(this, horizontal = false, label = "GO")
        root.addView(throttle)
        steering = JoystickView(this, horizontal = true, label = "STEER")
        root.addView(steering)
        throttle.onGrab = { haptics.tick(throttle) }
        steering.onGrab = { haptics.tick(steering) }
        placeSticks(swapped = false)

        zoomBadge = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; visibility = View.GONE
            setBackgroundColor(0x66000000); setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        root.addView(zoomBadge, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(52)
        })

        flash = View(this).apply { setBackgroundColor(Color.WHITE); alpha = 0f; isClickable = false }
        root.addView(flash, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        setContentView(root)
    }

    /** Throttle bottom-left and steering bottom-right, or the other way round in right-hand mode. */
    private fun placeSticks(swapped: Boolean) {
        val throttleSide = if (swapped) Gravity.END else Gravity.START
        val steerSide = if (swapped) Gravity.START else Gravity.END
        throttle.layoutParams = FrameLayout.LayoutParams(dp(120), dp(240), Gravity.BOTTOM or throttleSide).apply {
            marginStart = dp(36); marginEnd = dp(36); bottomMargin = dp(20)
        }
        steering.layoutParams = FrameLayout.LayoutParams(dp(260), dp(130), Gravity.BOTTOM or steerSide).apply {
            marginStart = dp(36); marginEnd = dp(36); bottomMargin = dp(30)
        }
    }

    /** Rounded, translucent "pill" button for the top bar. */
    private fun smallButton(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 13f
        setTextColor(Color.WHITE)
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        stateListAnimator = null
        setPadding(dp(14), dp(6), dp(14), dp(6))
        background = RippleDrawable(
            ColorStateList.valueOf(0x55FFFFFF),
            GradientDrawable().apply { setColor(0x73000000); setStroke(dp(1), 0x40FFFFFF); cornerRadius = dp(18).toFloat() },
            null,
        )
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }

    companion object {
        private const val DOT_OFF = 0xFF9AA0A6.toInt()
        private const val DOT_WAIT = 0xFFFFC107.toInt()
        private const val DOT_OK = 0xFF4CAF50.toInt()
    }
}
