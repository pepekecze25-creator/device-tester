package com.pepekece.devicetester

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.camera2.*
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.telephony.TelephonyManager
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private var selectedTest = 0
    private var speakerTop = false
    private var speakerBottom = false
    private var toneGen: ToneGenerator? = null
    private var wifiMac = "--"
    private var wifiDead = false
    private var wifiHidden = false
    private var btMac = "--"
    private var btDead = false
    private var wifiConn = "NO"
    private var cameraCount = 0
    private var cameraNames: List<String> = emptyList()
    private var selectedCam = 0
    private var drawPaths = mutableListOf<Path>()
    private var currentPath: Path? = null
    private var displayColor = Color.WHITE
    private var showBackBtn = false
    private var lastButtons = "none"
    private var gpsStatus = "Acquiring..."
    private var gpsAccuracy = "--"
    private var gpsLat = "--"
    private var gpsLon = "--"
    private var cellSignal = "--"
    private var cellType = "--"
    private var cellData = "NO"
    private var cellStrength = 0
    private var viewRef: TestView? = null
    private var textureView: TextureView? = null
    private var cameraDevice: CameraDevice? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private var lastTapTime = 0L
    private var micLevel = 0
    private var micActive = false
    private var micAudioRecord: android.media.AudioRecord? = null
    private var micThread: Thread? = null
    private var brightnessActive = false
    private var brightnessValue = 1f
    private var brightnessDirection = -1
    private var volumeLocked = false
    private var hasSpen = false
    private var spenPressure = 0f
    private var factoryConfirm1 = false
    private var factoryConfirm2 = false
    private var infoCpu = "--"
    private var infoRam = "--"
    private var infoStorage = "--"
    private var infoImei = "--"
    private var isMoving = false
    private var gpsAdvice = ""

    private val displayColors = intArrayOf(
        Color.WHITE, Color.BLACK, Color.RED, Color.GREEN,
        Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        try {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } catch (e: Exception) { Log.w("DT", "UI", e) }
        try {
            val p = window.attributes
            p.screenBrightness = 1f
            window.attributes = p
        } catch (e: Exception) {}

        requestPerm()
        checkWiFi()
        checkCellular()
        collectDeviceInfo()
        listCameras()
        setupAccelerometer()
        // Detect S Pen / stylus
        try {
            val inputManager = getSystemService(Context.INPUT_SERVICE) as android.hardware.input.InputManager
            val devices = inputManager.inputDeviceIds
            hasSpen = devices.any { id ->
                try {
                    val dev = inputManager.getInputDevice(id) ?: return@any false
                    dev.sources and android.view.InputDevice.SOURCE_STYLUS != 0
                } catch (e: Exception) { false }
            }
        } catch (e: Exception) { hasSpen = false }

        val tv = TestView(this)
        val fl = FrameLayout(this)
        fl.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        tv.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        fl.addView(tv)
        setContentView(fl)
        viewRef = tv
    }

    private fun collectDeviceInfo() {
        try {
            infoCpu = android.os.Build.HARDWARE
        } catch (e: Exception) { infoCpu = "Unknown" }
        try {
            val memInfo = android.app.ActivityManager.MemoryInfo()
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            am?.getMemoryInfo(memInfo)
            infoRam = "${(memInfo.totalMem / 1024 / 1024 / 1024)}GB"
        } catch (e: Exception) { infoRam = "Unknown" }
        try {
            val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            infoStorage = "${(stat.totalBytes / 1024 / 1024 / 1024)}GB"
        } catch (e: Exception) { infoStorage = "Unknown" }
        try {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            infoImei = tm?.imei ?: "N/A"
        } catch (e: Exception) { infoImei = "N/A" }
    }

    private fun setupAccelerometer() {
        try {
            val sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
            val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            sm.registerListener(object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val x = event.values[0]
                    val y = event.values[1]
                    val z = event.values[2]
                    val magnitude = kotlin.math.sqrt(x * x + y * y + z * z)
                    // If magnitude deviates significantly from 9.8, device is moving
                    isMoving = kotlin.math.abs(magnitude - 9.8f) > 0.5f
                }
                override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
            }, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        } catch (e: Exception) { Log.e("DT", "Accel", e) }
    }

    private fun invalidateView() { viewRef?.postInvalidate() }

    private fun requestPerm() {
        try {
            val perms = arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO
            )
            val needed = perms.filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
            if (needed.isNotEmpty()) {
                ActivityCompat.requestPermissions(this, needed.toTypedArray(), 100)
            }
        } catch (e: Exception) {}
    }

    private fun checkWiFi() {
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
            val net = cm?.activeNetwork
            if (net != null) {
                val caps = cm.getNetworkCapabilities(net)
                wifiConn = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) "YES" else "NO"
            } else { wifiConn = "NO" }
        } catch (e: Exception) { wifiConn = "ERR" }

        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val mac = wm?.connectionInfo?.macAddress
            if (mac != null && mac != "02:00:00:00:00:00" && mac.length > 5) {
                wifiMac = mac
                wifiDead = false
                wifiHidden = false
            } else if (mac == "02:00:00:00:00:00" || mac == null) {
                wifiMac = "HIDDEN"
                wifiDead = false
                wifiHidden = true
            } else {
                wifiMac = "UNAVAILABLE"
                wifiDead = true
                wifiHidden = false
            }
        } catch (e: Exception) {
            wifiMac = "HIDDEN"
            wifiDead = false
            wifiHidden = true
        }

        try {
            val bt = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            if (bt != null && bt.isEnabled) {
                btMac = bt.address ?: "N/A"
                btDead = btMac == "00:00:00:00:00:00"
            } else { btMac = "DISABLED"; btDead = true }
        } catch (e: Exception) { btMac = "N/A"; btDead = false }
    }

    private fun checkCellular() {
        try {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (tm != null) {
                // Try to get signal level
                try {
                    // Just show what we can reliably get
                    cellData = if (tm.dataState == TelephonyManager.DATA_CONNECTED) "YES" else "NO"
                    cellType = when (tm.networkType) {
                        20, 21, 22 -> "4G LTE"
                        12 -> "5G"
                        3, 4, 6, 7, 8, 9, 10, 11 -> "3G"
                        1, 2, 5 -> "2G"
                        0 -> "NO SIGNAL"
                        else -> "N/A"
                    }
                    cellStrength = if (tm.dataState == TelephonyManager.DATA_CONNECTED) 3 else 1
                    cellSignal = if (cellType == "NO SIGNAL") "NONE" else "OK"
                } catch (e: Exception) {
                    cellSignal = "ERR"
                    cellType = "N/A"
                    cellData = "NO"
                }
                cellData = if (tm.dataState == TelephonyManager.DATA_CONNECTED) "YES" else "NO"
                cellType = when (tm.networkType) {
                    20, 21, 22 -> "4G LTE"
                    12 -> "5G"
                    3, 4, 6, 7, 8, 9, 10, 11 -> "3G"
                    1, 2, 5 -> "2G"
                    else -> "N/A"
                }
            }
        } catch (e: Exception) {
            cellSignal = "N/A"
            cellType = "N/A"
            cellData = "NO"
            Log.e("DT", "Cellular", e)
        }
    }

    private fun listCameras() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val ids = cm.cameraIdList
            cameraNames = ids.map { id ->
                try {
                    val info = cm.getCameraCharacteristics(id)
                    val facing = info.get(CameraCharacteristics.LENS_FACING)
                    if (facing == CameraCharacteristics.LENS_FACING_FRONT) "FRONT" else "REAR"
                } catch (e: Exception) { "CAM $id" }
            }
            cameraCount = cameraNames.size
        } catch (e: Exception) {
            cameraNames = emptyList()
            cameraCount = 0
        }
    }

    private var cam1: android.hardware.Camera? = null

    private fun openCamera(index: Int) {
        closeCamera()
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 200)
                return
            }
            cam1 = android.hardware.Camera.open(index)
            val root = (window.decorView as? ViewGroup) ?: (findViewById<View>(android.R.id.content) as? ViewGroup) ?: return
            val tv = TextureView(this)
            tv.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            root.addView(tv)
            textureView = tv
            tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                    try {
                        val cam = cam1 ?: return
                        val params = cam.parameters
                        val sizes = params.supportedPreviewSizes
                        if (sizes.isNotEmpty()) {
                            // Pick the LARGEST landscape size for best quality
                            val best = sizes.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: sizes[0]
                            params.setPreviewSize(best.width, best.height)
                        }
                        cam.parameters = params
                        cam.setDisplayOrientation(90)
                        cam.setPreviewTexture(st)
                        cam.startPreview()
                    } catch (e: Exception) { Log.e("DT", "CamPreview", e) }
                }
                override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean { return true }
                override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
            }
        } catch (e: Exception) {
            Log.e("DT", "Camera", e)
            try { cam1?.release(); cam1 = null } catch (e2: Exception) {}
        }
    }

    fun closeCamera() {
        try { cam1?.release(); cam1 = null } catch (e: Exception) {}
        try { cameraDevice?.close(); cameraDevice = null } catch (e: Exception) {}
        try { backgroundThread?.quitSafely(); backgroundThread = null } catch (e: Exception) {}
        backgroundHandler = null
        try {
            val root = (window.decorView as? ViewGroup) ?: (findViewById<View>(android.R.id.content) as? ViewGroup)
            textureView?.let { root?.removeView(it) }
            textureView = null
        } catch (e: Exception) {}
    }

    fun playSpeaker(top: Boolean) {
        try {
            try { toneGen?.release() } catch (e: Exception) {}
            val stream = if (top) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
            toneGen = ToneGenerator(stream, 100)
            toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 1500)
            if (top) speakerTop = true else speakerBottom = true
            viewRef?.postDelayed({
                try { toneGen?.stopTone(); toneGen?.release(); toneGen = null } catch (e: Exception) {}
                speakerTop = false; speakerBottom = false
                invalidateView()
            }, 1500)
            invalidateView()
        } catch (e: Exception) { invalidateView() }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            if (selectedTest != 0) {
                if (selectedTest == 9) stopMic()
                if (selectedTest == 10) { brightnessActive = false; try { val p = window.attributes; p.screenBrightness = 1f; window.attributes = p } catch (e: Exception) {} }
                selectedTest = 0
                drawPaths.clear()
                showBackBtn = false
                closeCamera()
                invalidateView()
                return true
            }
            return super.onKeyDown(keyCode, event)
        }
        lastButtons = "Key: $keyCode"
        invalidateView()
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        try { toneGen?.stopTone(); toneGen?.release() } catch (e: Exception) {}
        toneGen = null
        stopMic()
        closeCamera()
    }

    private fun startGps() {
        gpsStatus = "Acquiring..."
        invalidateView()
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    gpsAccuracy = "${location.accuracy}m"
                    gpsLat = "%.5f".format(location.latitude)
                    gpsLon = "%.5f".format(location.longitude)
                    if (location.accuracy < 15f) {
                        gpsStatus = "EXCELLENT"
                        gpsAdvice = ""
                    } else if (location.accuracy < 50f) {
                        gpsStatus = "GOOD"
                        gpsAdvice = "Try outside for better fix"
                    } else {
                        gpsStatus = "POOR"
                        gpsAdvice = if (isMoving) "Moving - wait and retry" else "Antenna may be broken or blocked"
                    }
                    invalidateView()
                }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, listener, Looper.getMainLooper())
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000, 0f, listener, Looper.getMainLooper())
        } catch (e: Exception) {
            gpsStatus = "GPS UNAVAILABLE"
            invalidateView()
        }
    }


    private fun startMic() {
        stopMic()
        micLevel = 0
        micActive = true
        invalidateView()
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 300)
                return
            }
            val minBuf = android.media.AudioRecord.getMinBufferSize(44100, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT)
            micAudioRecord = android.media.AudioRecord(
                android.media.MediaRecorder.AudioSource.MIC,
                44100,
                android.media.AudioFormat.CHANNEL_IN_MONO,
                android.media.AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            micAudioRecord?.startRecording()
            micThread = Thread {
                val buf = ShortArray(minBuf / 2)
                while (micActive) {
                    val read = micAudioRecord?.read(buf, 0, buf.size) ?: 0
                    if (read > 0) {
                        var maxVal = 0
                        for (i in 0 until read) {
                            val v = Math.abs(buf[i].toInt())
                            if (v > maxVal) maxVal = v
                        }
                        micLevel = (maxVal.toFloat() / 32768f * 20).toInt().coerceIn(0, 4)
                    }
                }
            }
            micThread?.start()
            // Refresh display every 200ms
            viewRef?.postDelayed(object : Runnable {
                var count = 0
                override fun run() {
                    if (micActive && count < 50) {
                        count++
                        invalidateView()
                        viewRef?.postDelayed(this, 200)
                    }
                }
            }, 200)
        } catch (e: Exception) {
            Log.e("DT", "Mic", e)
            micActive = false
        }
    }

    private fun stopMic() {
        micActive = false
        try { micAudioRecord?.stop(); micAudioRecord?.release() } catch (e: Exception) {}
        micAudioRecord = null
        micLevel = 0
    }


    private fun startBrightness() {
        if (brightnessActive) {
            brightnessActive = false
            // Reset to max
            try {
                val p = window.attributes
                p.screenBrightness = 1f
                window.attributes = p
            } catch (e: Exception) {}
            invalidateView()
            return
        }
        brightnessActive = true
        brightnessValue = 1f
        brightnessDirection = -1
        // Animate brightness
        viewRef?.postDelayed(object : Runnable {
            var count = 0
            override fun run() {
                if (!brightnessActive) return
                brightnessValue += brightnessDirection * 0.02f
                if (brightnessValue <= 0f) { brightnessValue = 0f; brightnessDirection = 1 }
                if (brightnessValue >= 1f) { brightnessValue = 1f; brightnessDirection = -1 }
                try {
                    val p = window.attributes
                    p.screenBrightness = brightnessValue
                    window.attributes = p
                } catch (e: Exception) {}
                count++
                if (count < 1000) viewRef?.postDelayed(this, 50)
                else brightnessActive = false
            }
        }, 50)
        invalidateView()
    }

    private fun lockVolume() {
        volumeLocked = !volumeLocked
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            if (volumeLocked) {
                // Set to 70%
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val target = (maxVol * 0.7).toInt()
                am.setStreamVolume(target, 0)
                val maxVol2 = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                val target2 = (maxVol2 * 0.7).toInt()
                am.setStreamVolume(target2, 0)
            }
        } catch (e: Exception) { Log.e("DT", "Volume", e) }
        invalidateView()
    }

    inner class TestView(ctx: Context) : View(ctx) {
        init { isClickable = true }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            val defW = context.resources.displayMetrics.widthPixels
            val defH = context.resources.displayMetrics.heightPixels
            setMeasuredDimension(if (w > 0) w else defW, if (h > 0) h else defH)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val w = if (width > 0) width.toFloat() else 1f
            val h = if (height > 0) height.toFloat() else 1f
            val pad = w * 0.05f

            // Factory reset button check (small R at bottom right)
            if (e.action == MotionEvent.ACTION_DOWN) {
                val frX = w - 30f
                val frY = h - 30f
                val frR = w * 0.025f * 2
                val frDist = kotlin.math.sqrt((e.x - frX) * (e.x - frX) + (e.y - frY) * (e.y - frY))
                if (frDist < frR) {
                    if (factoryConfirm1 && !factoryConfirm2) {
                        factoryConfirm2 = true
                        // Show warning - user must tap again within 3 seconds
                        viewRef?.postDelayed({
                            factoryConfirm2 = false
                            factoryConfirm1 = false
                            invalidateView()
                        }, 3000)
                        invalidateView()
                    } else {
                        factoryConfirm1 = true
                        factoryConfirm2 = false
                        viewRef?.postDelayed({
                            factoryConfirm1 = false
                            invalidateView()
                        }, 3000)
                        invalidateView()
                    }
                    // If double confirmed, trigger factory reset
                    if (factoryConfirm1 && factoryConfirm2) {
                        try {
                            val intent = android.content.Intent("android.settings.FACTORY_RESET")
                            startActivity(intent)
                        } catch (e2: Exception) {
                            try {
                                val cmd = "wm lock"
                                Runtime.getRuntime().exec(cmd)
                            } catch (e3: Exception) {}
                        }
                        finish()
                    }
                    return true
                }
            }

            // Back button check (small circle at bottom center)
            if (selectedTest != 0 && showBackBtn) {
                val btnR = w * 0.04f
                val btnX = w / 2
                val btnY = h - 35f
                val dx = e.x - btnX
                val dy = e.y - btnY
                val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                if (dist < btnR * 2 && e.action == MotionEvent.ACTION_DOWN) {
                    selectedTest = 0
                    drawPaths.clear()
                    showBackBtn = false
                    closeCamera()
                    invalidateView()
                    return true
                }
            }

            // Draw factory reset button (inline)
            val frX = w - 30f
            val frY = h - 30f
            val frR = w * 0.025f
            canvas.drawCircle(frX, frY, frR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (factoryConfirm2) Color.parseColor("#F44336") else Color.parseColor("#30363D")
            })
            canvas.drawText("R", frX, frY + frR * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (factoryConfirm2) Color.WHITE else Color.parseColor("#8B949E")
                textSize = frR; textAlign = Paint.Align.CENTER
            })
            if (factoryConfirm2) {
                canvas.drawText("ARE YOU SURE? TAP R AGAIN!", w / 2, h - 80f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#F44336"); textSize = w * 0.03f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        setShadowLayer(3f, 1f, 1f, Color.BLACK)
                    })
            }

            when (selectedTest) {
                0 -> {
                    val btns = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
                    var y = h * 0.13f
                    val bh = h * 0.058f
                    for (i in btns) {
                        val r = RectF(pad, y, w - pad, y + bh)
                        if (r.contains(e.x, e.y)) {
                            selectedTest = i
                            drawPaths.clear()
                            showBackBtn = i != 4
                            if (i == 6) startGps()
                            if (i == 7) openCamera(0)
                            if (i == 8) checkCellular()
                            if (i == 9) startMic()
                            if (i == 10) startBrightness()
                            if (i == 11) lockVolume()
                            invalidateView()
                            return true
                        }
                        y += bh + h * 0.01f
                    }
                }
                1 -> {
                    when (e.action) {
                        MotionEvent.ACTION_DOWN -> {
                            currentPath = Path().apply { moveTo(e.x, e.y) }
                            // Detect stylus
                            if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                                spenPressure = e.pressure
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            currentPath?.lineTo(e.x, e.y)
                            if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                                spenPressure = e.pressure
                            }
                            invalidateView()
                        }
                        MotionEvent.ACTION_UP -> {
                            currentPath?.let { drawPaths.add(it) }
                            currentPath = null
                            if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                                spenPressure = e.pressure
                            }
                            invalidateView()
                        }
                    }
                    return true
                }
                2 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        if (e.x < w / 2) playSpeaker(true) else playSpeaker(false)
                    }
                    return true
                }
                4 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapTime < 300) {
                            // Double tap - toggle back button
                            showBackBtn = !showBackBtn
                            lastTapTime = 0L
                        } else {
                            val idx = displayColors.indexOf(displayColor)
                            displayColor = displayColors[(idx + 1) % displayColors.size]
                            lastTapTime = now
                        }
                        invalidateView()
                    }
                    return true
                }
                5 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        lastButtons = "TAP @ (${e.x.toInt()}, ${e.y.toInt()})"
                        invalidateView()
                    }
                    return true
                }
                7 -> {
                    if (e.action == MotionEvent.ACTION_DOWN && cameraNames.isNotEmpty()) {
                        selectedCam = (selectedCam + 1) % cameraNames.size
                        openCamera(selectedCam)
                    }
                    return true
                }
                10 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        startBrightness()
                    }
                    return true
                }
                11 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        lockVolume()
                    }
                    return true
                }
            }
            return true
        }

        private fun drawBackButton(canvas: Canvas, w: Float, h: Float) {
            if (!showBackBtn) return
            val r = w * 0.04f
            val x = w / 2
            val y = h - 35f
            canvas.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#30363D")
            })
            canvas.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#8B949E")
            })
            canvas.drawText("<", x, y + r * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = r; textAlign = Paint.Align.CENTER
            })
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = if (width > 0) width.toFloat() else 1f
            val h = if (height > 0) height.toFloat() else 1f
            val pad = w * 0.05f

            if (selectedTest == 4) {
                canvas.drawColor(displayColor)
                val txtColor = if (displayColor in intArrayOf(Color.WHITE, Color.YELLOW, Color.CYAN))
                    Color.BLACK else Color.WHITE
                if (showBackBtn) {
                    val r = w * 0.04f
                    val x = w / 2
                    val y = h - 35f
                    canvas.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (txtColor == Color.BLACK) Color.parseColor("#444444") else Color.parseColor("#333333")
                    })
                    canvas.drawText("<", x, y + r * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = txtColor; textSize = r; textAlign = Paint.Align.CENTER
                    })
                }
                return
            }

            if (selectedTest == 7) {
                canvas.drawColor(Color.TRANSPARENT)
                val name = if (selectedCam < cameraNames.size) cameraNames[selectedCam] else "Cam $selectedCam"
                canvas.drawText("CAM: $name (${selectedCam + 1}/$cameraCount)", w / 2, 45f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE; textSize = w * 0.032f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        setShadowLayer(4f, 1f, 1f, Color.BLACK)
                    })
                drawBackButton(canvas, w, h)
                return
            }

            canvas.drawColor(Color.parseColor("#0D1117"))
            canvas.drawText("DEVICE TESTER", w / 2, h * 0.05f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = w * 0.048f
                    textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                })

            // Draw factory reset button (inline)
            val frX = w - 30f
            val frY = h - 30f
            val frR = w * 0.025f
            canvas.drawCircle(frX, frY, frR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (factoryConfirm2) Color.parseColor("#F44336") else Color.parseColor("#30363D")
            })
            canvas.drawText("R", frX, frY + frR * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (factoryConfirm2) Color.WHITE else Color.parseColor("#8B949E")
                textSize = frR; textAlign = Paint.Align.CENTER
            })
            if (factoryConfirm2) {
                canvas.drawText("ARE YOU SURE? TAP R AGAIN!", w / 2, h - 80f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#F44336"); textSize = w * 0.03f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        setShadowLayer(3f, 1f, 1f, Color.BLACK)
                    })
            }

            when (selectedTest) {
                0 -> {
                    var y = h * 0.13f
                    val bh = h * 0.058f
                    val items = listOf(
                        Pair("DRAW / TOUCH TEST", Color.parseColor("#58A6FF")),
                        Pair("SPEAKER (TOP + BOTTOM)", Color.parseColor("#4CAF50")),
                        Pair("WIFI / BT / MAC", Color.parseColor("#FF9800")),
                        Pair("DISPLAY (FULLSCREEN)", Color.parseColor("#E040FB")),
                        Pair("BUTTONS TEST", Color.parseColor("#F44336")),
                        Pair("GPS TEST", Color.parseColor("#00BCD4")),
                        Pair("CAMERA (LIVE)", Color.parseColor("#FF5722")),
                        Pair("CELLULAR (DATA + SIGNAL)", Color.parseColor("#AB47BC")),
                        Pair("MICROPHONE TEST", Color.parseColor("#00E676")),
                        Pair("BRIGHTNESS TEST", Color.parseColor("#FFD700")),
                        Pair("VOLUME LOCK (70%)", Color.parseColor("#7C4DFF")),
                        Pair("DEVICE INFO + IMEI", Color.parseColor("#00BCD4"))
                    )
                    if (hasSpen) {
                        canvas.drawText("S PEN TEST (draw below)", w / 2, y,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#E040FB"); textSize = w * 0.03f
                                textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                            })
                        y += bh + h * 0.01f
                    }
                    for ((label, btnColor) in items) {
                        canvas.drawRoundRect(pad, y, w - pad, y + bh, 10f, 10f,
                            Paint().apply { color = Color.parseColor("#161B22") })
                        canvas.drawRoundRect(pad, y, w - pad, y + bh, 10f, 10f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE; strokeWidth = 2f; color = btnColor
                            })
                        canvas.drawText(label, w / 2, y + bh * 0.62f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = btnColor; textSize = w * 0.03f
                                textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                            })
                        y += bh + h * 0.01f
                    }
                }
                1 -> {
                    canvas.drawText("Draw with your finger!", w / 2, h * 0.08f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
                    val pnt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE; strokeWidth = 8f
                        color = Color.parseColor("#58A6FF"); strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    for (p in drawPaths) canvas.drawPath(p, pnt)
                    currentPath?.let { canvas.drawPath(it, pnt) }
                    if (hasSpen) canvas.drawText("S Pen: DETECTED | Pressure: ${"%.2f".format(spenPressure)}", w / 2, h - 100f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#E040FB"); textSize = w * 0.024f
                            textAlign = Paint.Align.CENTER
                        })
                    canvas.drawText("Strokes: ${drawPaths.size}", w / 2, h - 70f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
                    drawBackButton(canvas, w, h)
                }
                2 -> {
                    val active = speakerTop || speakerBottom
                    val sc = if (active) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9")
                    canvas.drawText(
                        if (speakerTop) "EARPIECE!" else "TAP LEFT",
                        w / 4, h * 0.35f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sc; textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText(
                        if (speakerBottom) "SPEAKER!" else "TAP RIGHT",
                        w * 3f / 4, h * 0.55f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sc; textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawLine(w / 2, h * 0.15f, w / 2, h * 0.8f,
                        Paint().apply { color = Color.parseColor("#30363D"); strokeWidth = 1f })
                    drawBackButton(canvas, w, h)
                }
                3 -> {
                    val wc = if (wifiConn == "YES") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                    canvas.drawText("WIFI: $wifiConn", w / 2, h * 0.18f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = wc; textSize = w * 0.045f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    val mc = if (wifiHidden) Color.parseColor("#FF9800") else if (wifiDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                    canvas.drawText("WiFi MAC: $wifiMac", pad, h * 0.32f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mc; textSize = w * 0.03f })
                    if (wifiHidden) canvas.drawText("Android privacy", w - pad, h * 0.32f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#FF9800"); textSize = w * 0.026f
                            textAlign = Paint.Align.RIGHT
                        })
                    if (wifiDead) canvas.drawText("DEAD", w - pad, h * 0.32f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#F44336"); textSize = w * 0.038f
                            textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD
                        })
                    val bc = if (btDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                    canvas.drawText("BT MAC: $btMac", pad, h * 0.45f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bc; textSize = w * 0.03f })
                    if (btDead) canvas.drawText("DEAD", w - pad, h * 0.45f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#F44336"); textSize = w * 0.038f
                            textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD
                        })
                    drawBackButton(canvas, w, h)
                }
                8 -> {
                    val sigColor = when {
                        cellStrength >= 3 -> Color.parseColor("#4CAF50")
                        cellStrength >= 2 -> Color.parseColor("#FF9800")
                        else -> Color.parseColor("#F44336")
                    }
                    canvas.drawText("CELLULAR", w / 2, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#AB47BC"); textSize = w * 0.045f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("Signal: $cellSignal", w / 2, h * 0.3f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sigColor; textSize = w * 0.04f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("Network: $cellType", w / 2, h * 0.42f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER
                        })
                    val dataColor = if (cellData == "YES") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                    canvas.drawText("Mobile Data: $cellData", w / 2, h * 0.54f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = dataColor; textSize = w * 0.035f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    val barW = w * 0.06f
                    val baseY = h * 0.72f
                    val maxBars = 4
                    for (i in 0 until maxBars) {
                        val barColor = if (i < cellStrength) sigColor else Color.parseColor("#30363D")
                        val barH = h * 0.04f * (1f + i * 0.3f)
                        canvas.drawRoundRect(
                            w/2 - (maxBars * barW * 1.3f) + i * barW * 1.3f,
                            baseY - barH,
                            w/2 - (maxBars * barW * 1.3f) + i * barW * 1.3f + barW,
                            baseY,
                            4f, 4f,
                            Paint().apply { color = barColor }
                        )
                    }
                    drawBackButton(canvas, w, h)
                }
                5 -> {
                    canvas.drawText("Press buttons to see them:", w / 2, h * 0.2f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.03f
                            textAlign = Paint.Align.CENTER
                        })
                    canvas.drawText(lastButtons, w / 2, h * 0.5f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#58A6FF"); textSize = w * 0.038f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    drawBackButton(canvas, w, h)
                }
                9 -> {
                    canvas.drawText("MICROPHONE TEST", w / 2, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#00E676"); textSize = w * 0.042f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("Speak into the mic!", w / 2, h * 0.3f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER
                        })
                    // Level bar
                    val barMaxW = w * 0.6f
                    val barH = h * 0.04f
                    val barX = w * 0.2f
                    val barY = h * 0.45f
                    canvas.drawRoundRect(barX, barY, barX + barMaxW, barY + barH, 8f, 8f,
                        Paint().apply { color = Color.parseColor("#30363D") })
                    val fillW = barMaxW * (micLevel.toFloat() / 4f)
                    if (fillW > 0) {
                        val fillColor = if (micLevel >= 3) Color.parseColor("#00E676")
                            else if (micLevel >= 1) Color.parseColor("#FF9800")
                            else Color.parseColor("#F44336")
                        canvas.drawRoundRect(barX, barY, barX + fillW, barY + barH, 8f, 8f,
                            Paint().apply { color = fillColor })
                    }
                    val statusText = when {
                        micLevel >= 3 -> "STRONG - MIC WORKS!"
                        micLevel >= 1 -> "DETECTED - SPEAK LOUDER"
                        micActive -> "WAITING... SPEAK NOW"
                        else -> "NOT ACTIVE"
                    }
                    val statusColor = when {
                        micLevel >= 3 -> Color.parseColor("#00E676")
                        micLevel >= 1 -> Color.parseColor("#FF9800")
                        else -> Color.parseColor("#F44336")
                    }
                    canvas.drawText(statusText, w / 2, h * 0.6f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = statusColor; textSize = w * 0.035f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    drawBackButton(canvas, w, h)
                }
                10 -> {
                    canvas.drawText("BRIGHTNESS TEST", w / 2, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#FFD700"); textSize = w * 0.042f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    val pct = (brightnessValue * 100).toInt()
                    canvas.drawText("$pct%", w / 2, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#FFD700"); textSize = w * 0.08f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    // Bar
                    val barW = w * 0.6f
                    val barH = h * 0.03f
                    val barX = w * 0.2f
                    val barY = h * 0.55f
                    canvas.drawRoundRect(barX, barY, barX + barW, barY + barH, 6f, 6f,
                        Paint().apply { color = Color.parseColor("#30363D") })
                    val fillW = barW * brightnessValue
                    if (fillW > 0) canvas.drawRoundRect(barX, barY, barX + fillW, barY + barH, 6f, 6f,
                        Paint().apply { color = Color.parseColor("#FFD700") })
                    canvas.drawText(if (brightnessActive) "CYCLING... TAP TO STOP" else "TAP TO START", w / 2, h * 0.7f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                    drawBackButton(canvas, w, h)
                }
                11 -> {
                    canvas.drawText("VOLUME LOCK", w / 2, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#7C4DFF"); textSize = w * 0.042f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    val statusColor = if (volumeLocked) Color.parseColor("#00E676") else Color.parseColor("#F44336")
                    canvas.drawText(if (volumeLocked) "LOCKED AT 70%" else "NOT LOCKED", w / 2, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = statusColor; textSize = w * 0.05f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("TAP TO TOGGLE", w / 2, h * 0.6f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                    drawBackButton(canvas, w, h)
                }
                12 -> {
                    canvas.drawText("DEVICE INFO", w / 2, h * 0.1f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#00BCD4"); textSize = w * 0.042f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("CPU: $infoCpu", pad, h * 0.22f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f })
                    canvas.drawText("RAM: $infoRam", pad, h * 0.3f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f })
                    canvas.drawText("Storage: $infoStorage", pad, h * 0.38f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f })
                    canvas.drawText("IMEI: $infoImei", pad, h * 0.46f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); textSize = w * 0.03f; typeface = Typeface.DEFAULT_BOLD })
                    // Barcode (simple line pattern from IMEI digits)
                    val barY = h * 0.55f
                    val barH = h * 0.08f
                    var bx = pad
                    val imeiStr = infoImei.replace("N/A", "000000000000000")
                    for (c in imeiStr) {
                        if (c == 'N') continue
                        val digit = c - '0'
                        val barW = (3f + digit * 1.5f)
                        canvas.drawRect(bx, barY, bx + barW, barY + barH,
                            Paint().apply { color = Color.BLACK })
                        bx += barW + 2f
                    }
                    canvas.drawText(infoImei, w / 2, barY + barH + 25f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.024f
                            textAlign = Paint.Align.CENTER
                        })
                    drawBackButton(canvas, w, h)
                }
                6 -> {
                    canvas.drawText("GPS TEST", w / 2, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#00BCD4"); textSize = w * 0.042f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText(gpsStatus, w / 2, h * 0.32f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#4CAF50"); textSize = w * 0.04f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("Accuracy: $gpsAccuracy", w / 2, h * 0.46f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.03f
                            textAlign = Paint.Align.CENTER
                        })
                    canvas.drawText("Lat: $gpsLat  Lon: $gpsLon", w / 2, h * 0.56f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.03f
                            textAlign = Paint.Align.CENTER
                        })
                    drawBackButton(canvas, w, h)
                }
            }
        }
    }
}
