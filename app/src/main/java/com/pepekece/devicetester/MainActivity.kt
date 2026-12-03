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
    private var brightnessRunnable: Runnable? = null
    private var speakerOn = false
    private var speakerChannel = false
    private var speakerLoop: Runnable? = null
    private var melodyThread: Thread? = null
    private var volumeLocked = false
    private var hasSpen = false
    private var spenPressure = 0f
        private var factoryResetCount = 0
    private var infoCpu = "--"
    private var infoRam = "--"
    private var infoStorage = "--"
    private var infoImei = "--"
    private var permPhone = "NO"
    private var simStateText = "--"
    private var simCountText = "--"
    private var operatorText = "--"
    private var imeiDiag = ""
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
            infoCpu = android.os.Build.HARDWARE.uppercase()
        } catch (e: Exception) { infoCpu = "Unknown" }
        try {
            val memInfo = android.app.ActivityManager.MemoryInfo()
            val am2 = getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            if (am2 != null) {
                am2.getMemoryInfo(memInfo)
                infoRam = "${"%.1f".format(memInfo.totalMem.toDouble() / 1073741824)}GB"
            }
        } catch (e: Exception) { infoRam = "Unknown" }
        try {
            val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            infoStorage = "${(stat.totalBytes / 1073741824)}GB"
        } catch (e: Exception) { infoStorage = "Unknown" }
        refreshImei()
    }

    private fun refreshImei() {
        var granted = false
        try {
            granted = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {}
        permPhone = if (granted) "YES" else "NO"

        val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        var sim = "NO_TELEPHONY"
        var subs = 0
        var op = ""
        try { sim = tm?.simState?.toString() ?: "NO_TELEPHONY" } catch (e: Exception) {}
        try { subs = tm?.simCount ?: 0 } catch (e: Exception) {}
        try { op = tm?.networkOperatorName ?: "" } catch (e: Exception) {}
        simStateText = sim
        simCountText = "$subs slot(s)"
        operatorText = if (op.isNullOrEmpty()) "--" else op

        var found = ""
        var method = ""
        if (granted) {
            try { val v = tm?.imei; if (!v.isNullOrEmpty()) { found = v; method = "getImei()" } } catch (e: Exception) {}
            if (found.isEmpty()) {
                for (sid in 0 until 2) {
                    try { val v = tm?.getImei(sid); if (!v.isNullOrEmpty()) { found = v; method = "getImei($sid)"; break } } catch (e: Exception) {}
                }
            }
            if (found.isEmpty()) {
                try { val v = tm?.meid; if (!v.isNullOrEmpty()) { found = v; method = "getMeid()" } } catch (e: Exception) {}
            }
            if (found.isEmpty()) {
                try { val v = tm?.deviceId; if (!v.isNullOrEmpty()) { found = v; method = "getDeviceId()" } } catch (e: Exception) {}
            }
        }
        if (found.isNotEmpty()) {
            infoImei = found
            imeiDiag = method
        } else {
            infoImei = "N/A"
            imeiDiag = "not exposed (perm=$permPhone sim=$sim)"
        }
        invalidateView()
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
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_PHONE_STATE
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
        if (speakerOn && speakerChannel == top) { stopSpeaker(); return }
        stopSpeaker()
        speakerOn = true
        speakerChannel = top
        if (top) { speakerTop = true; speakerBottom = false } else { speakerBottom = true; speakerTop = false }
        invalidateView()
        val rate = 44100
        // Recognizable test melody (Ode to Joy intro)
        val notes = floatArrayOf(
            329.63f, 329.63f, 349.23f, 392.00f,
            392.00f, 349.23f, 329.63f, 293.66f,
            261.63f, 261.63f, 293.66f, 329.63f,
            329.63f, 293.66f, 293.66f
        )
        val noteMs = 260
        val spn = (rate * noteMs / 1000)
        val pcm = ShortArray(notes.size * spn)
        var idx = 0
        for (freq in notes) {
            val fade = spn / 6
            for (i in 0 until spn) {
                val t = i.toDouble() / rate
                var amp = 0.4 * Math.sin(2.0 * Math.PI * freq * t)
                if (i < fade) amp *= i.toDouble() / fade
                if (i > spn - fade) amp *= (spn - i).toDouble() / fade
                pcm[idx + i] = (amp * 32767).toInt().toShort()
            }
            idx += spn
        }
        melodyThread = Thread {
            var track: android.media.AudioTrack? = null
            try {
                val usage = if (top) android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION
                            else android.media.AudioAttributes.USAGE_MEDIA
                val attrs = android.media.AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val fmt = android.media.AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val minBuf = android.media.AudioTrack.getMinBufferSize(rate, android.media.AudioFormat.CHANNEL_OUT_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT)
                track = android.media.AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(maxOf(minBuf, pcm.size * 2))
                    .setTransferMode(android.media.AudioTrack.MODE_STREAM)
                    .build()
                track.play()
                while (speakerOn) {
                    var pos = 0
                    while (pos < pcm.size && speakerOn) {
                        val chunk = minOf(4096, pcm.size - pos)
                        track.write(pcm, pos, chunk)
                        pos += chunk
                    }
                }
            } catch (e: Exception) { Log.e("DT", "melody", e) } finally {
                try { track?.stop() } catch (e: Exception) {}
                try { track?.release() } catch (e: Exception) {}
            }
        }
        melodyThread?.start()
    }

    private fun stopSpeaker() {
        speakerOn = false
        speakerLoop?.let { viewRef?.removeCallbacks(it) }
        speakerLoop = null
        try { toneGen?.stopTone(); toneGen?.release() } catch (e: Exception) {}
        toneGen = null
        speakerTop = false
        speakerBottom = false
        invalidateView()
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            if (selectedTest != 0) {
                stopSpeaker()
                if (selectedTest == 9) stopMic()
                stopBrightness()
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
        stopSpeaker()
        stopMic()
        stopBrightness()
        closeCamera()
    }

    override fun onDestroy() {
        try { stopSpeaker() } catch (e: Exception) {}
        try { stopMic() } catch (e: Exception) {}
        try { stopBrightness() } catch (e: Exception) {}
        try { closeCamera() } catch (e: Exception) {}
        super.onDestroy()
    }

    override fun onBackPressed() {
        if (selectedTest != 0) {
            stopSpeaker()
            if (selectedTest == 9) stopMic()
            stopBrightness()
            selectedTest = 0
            drawPaths.clear()
            showBackBtn = false
            closeCamera()
            invalidateView()
            return
        }
        super.onBackPressed()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) {
            try { checkCellular() } catch (e: Exception) {}
            refreshImei()
        }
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
        brightnessActive = false
        brightnessRunnable?.let { viewRef?.removeCallbacks(it) }
        brightnessRunnable = null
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


    private fun stopBrightness() {
        brightnessActive = false
        brightnessRunnable?.let { viewRef?.removeCallbacks(it) }
        brightnessRunnable = null
        brightnessValue = 1f
        brightnessDirection = -1
        // Restore the user's normal system brightness (remove the override)
        try {
            val p = window.attributes
            p.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = p
        } catch (e: Exception) {}
        invalidateView()
    }

    private fun startBrightness() {
        stopSpeaker()
        if (brightnessActive) {
            stopBrightness()
            return
        }
        brightnessActive = true
        brightnessValue = 1f
        brightnessDirection = -1
        val runnable = object : Runnable {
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
                invalidateView()
                count++
                if (count < 1000) viewRef?.postDelayed(this, 50)
                else stopBrightness()
            }
        }
        brightnessRunnable = runnable
        viewRef?.postDelayed(runnable, 50)
        invalidateView()
    }

    private fun lockVolume() {
        volumeLocked = !volumeLocked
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

            // Factory reset button check (small R at bottom right) - 5 clicks
            if (e.action == MotionEvent.ACTION_DOWN) {
                val frX = w - 30f
                val frY = h - 30f
                val frR = w * 0.025f * 2
                val dx2 = e.x - frX
                val dy2 = e.y - frY
                val frDist = kotlin.math.sqrt(dx2 * dx2 + dy2 * dy2)
                if (frDist < frR) {
                    factoryResetCount++
                    if (factoryResetCount >= 5) {
                        // 5 clicks confirmed - trigger factory reset
                        try {
                            val intent = android.content.Intent("android.settings.FACTORY_RESET")
                            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            startActivity(intent)
                        } catch (e2: Exception) {}
                        finish()
                    } else {
                        // Reset counter after 2 seconds of no more taps
                        viewRef?.postDelayed({
                            factoryResetCount = 0
                            invalidateView()
                        }, 2000)
                        invalidateView()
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

            when (selectedTest) {
                0 -> {
                    val btns = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
                    var y = h * 0.13f
                    val bh = h * 0.058f
                    for (i in btns) {
                        val r = RectF(pad, y, w - pad, y + bh)
                        if (r.contains(e.x, e.y)) {
                            selectedTest = i
                            // Stop any lingering test resources before switching
                            stopSpeaker()
                            if (i != 9) stopMic()
                            if (i != 10) stopBrightness()
                            if (i != 7) closeCamera()
                            drawPaths.clear()
                            showBackBtn = i != 4
                            if (i == 6) startGps()
                            if (i == 7) openCamera(0)
                            if (i == 8) checkCellular()
                            if (i == 9) startMic()
                            if (i == 10) startBrightness()
                            if (i == 11) {
                                refreshImei()
                                lockVolume()
                            }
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
            canvas.drawText("PURRIN PHONE TESTER", w / 2, h * 0.05f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = w * 0.048f
                    textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                })
            // Factory reset button (bottom right)
            val frX2 = w - 30f
            val frY2 = h - 30f
            val frR2 = w * 0.025f
            canvas.drawCircle(frX2, frY2, frR2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (factoryResetCount > 0) Color.parseColor("#F44336") else Color.parseColor("#30363D")
            })
            canvas.drawText(if (factoryResetCount > 0) "$factoryResetCount" else "R", frX2, frY2 + frR2 * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (factoryResetCount > 0) Color.WHITE else Color.parseColor("#8B949E")
                textSize = frR2; textAlign = Paint.Align.CENTER
            })
            if (factoryResetCount > 0) canvas.drawText("FACTORY RESET: $factoryResetCount/5", w / 2, h - 80f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#F44336"); textSize = w * 0.03f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        setShadowLayer(3f, 1f, 1f, Color.BLACK)
                    })
            if (false) canvas.drawText("SURE? TAP R AGAIN!", w / 2, h - 80f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#F44336"); textSize = w * 0.03f
                    textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                    setShadowLayer(3f, 1f, 1f, Color.BLACK)
                })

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
                        Pair("DEVICE INFO + IMEI", Color.parseColor("#00BCD4"))
                    )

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
                    canvas.drawText("SPEAKER TEST", w / 2, h * 0.12f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#4CAF50"); textSize = w * 0.04f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    val tl = if (speakerTop) "EARPIECE\nON - TAP TO STOP" else "EARPIECE\nTAP TO PLAY"
                    val tc = if (speakerTop) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9")
                    canvas.drawText(tl, w / 4, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = tc; textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    val bl = if (speakerBottom) "SPEAKER\nON - TAP TO STOP" else "SPEAKER\nTAP TO PLAY"
                    val bc = if (speakerBottom) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9")
                    canvas.drawText(bl, w * 3f / 4, h * 0.6f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = bc; textSize = w * 0.028f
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
                    canvas.drawText("DEVICE INFO", w / 2, h * 0.08f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#00BCD4"); textSize = w * 0.042f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("CPU: $infoCpu", pad, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.026f })
                    canvas.drawText("RAM: $infoRam", pad, h * 0.21f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.026f })
                    canvas.drawText("Storage: $infoStorage", pad, h * 0.27f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.026f })
                    canvas.drawText("Operator: $operatorText", pad, h * 0.33f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.026f })
                    canvas.drawText("SIM: $simStateText  ($simCountText)", pad, h * 0.39f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.026f })
                    val permC = if (permPhone == "YES") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                    canvas.drawText("Phone permission: $permPhone", pad, h * 0.45f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = permC; textSize = w * 0.026f; typeface = Typeface.DEFAULT_BOLD })
                    val imeiC = if (infoImei == "N/A") Color.parseColor("#F44336") else Color.parseColor("#58A6FF")
                    canvas.drawText("IMEI: $infoImei", pad, h * 0.53f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = imeiC; textSize = w * 0.034f; typeface = Typeface.DEFAULT_BOLD })
                    if (imeiDiag.isNotEmpty()) canvas.drawText(if (imeiDiag.startsWith("get") || imeiDiag.startsWith("not")) "($imeiDiag)" else imeiDiag, pad, h * 0.59f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.024f })
                    // Barcode (simple line pattern from IMEI digits)
                    val barY = h * 0.66f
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
