package com.pepekece.devicetester

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.*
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
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.BatteryManager
import java.io.File
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.telephony.TelephonyManager
import android.webkit.WebView
import android.webkit.WebSettings
import android.webkit.JavascriptInterface
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.util.DisplayMetrics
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
    private var brightnessOriginal = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private var menuAnimStart = 0L
    private val animHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var brightnessRunnable: Runnable? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var speakerOn = false
    private var speakerChannel = false
    private var speakerLoop: Runnable? = null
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
    private var imeiDiag2 = ""
    private var isMoving = false
    private var gpsAdvice = ""
    private var infoModel = "--"
    private var infoAndroid = "--"
    private var infoRes = "--"
    private var appLogo: Bitmap? = null
    private var screenW = 0
    private var screenH = 0
    private var vibActive = false
    private var proximityActive = false
    private var proximityNear = false
    private var btScanActive = false
    private var btDevices: MutableList<Pair<String, String>> = mutableListOf()  // name to mac
    private var btScanResult: String = "" 
    private var proximityEvent: android.hardware.SensorEvent? = null
    private var vibThread: Thread? = null
    private var flashOn = false
    private var flashCam: android.hardware.Camera? = null
    private var chgStatus = "--"
    private var chgVoltage = "--"
    private var chgCurrent = "--"
    private var chgWatts = "--"
    private var chgHealth = "--"
    private var chgPlugged = "--"
    private var cam: android.hardware.Camera? = null
    private var backCams: List<Int> = emptyList()
    private var frontCams: List<Int> = emptyList()
    private var curFacing = 0
    private var curCamIdx = 0
    private var camMaxZoom = 0
    private var camZoom = 0
    private var camFocus = "CONTINUOUS"
    private var camFlashMode = "OFF"
    private var camResSizes: List<Pair<Int, Int>> = emptyList()
    private var camResIdx = 0
    private var captureFile: File? = null
    private var thumb: Bitmap? = null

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
        collectExtraInfo()
        try { val dm = resources.displayMetrics; screenW = dm.widthPixels; screenH = dm.heightPixels } catch (e: Exception) {}
        listCameras()
        menuAnimStart = System.currentTimeMillis()
        setupAccelerometer()
        setupProximity()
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
        var op = ""
        try { sim = tm?.simState?.toString() ?: "NO_TELEPHONY" } catch (e: Exception) {}
        try { op = tm?.networkOperatorName ?: "" } catch (e: Exception) {}
        simStateText = sim
        simCountText = "--"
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
            if (found.isEmpty()) {
                try { val v = android.provider.Settings.Secure.getString(contentResolver, "device_id"); if (!v.isNullOrEmpty()) { found = v; method = "Secure.device_id" } } catch (e: Exception) {}
            }
            if (found.isEmpty()) {
                try { val v = android.provider.Settings.Global.getString(contentResolver, "imei"); if (!v.isNullOrEmpty()) { found = v; method = "Global.imei" } } catch (e: Exception) {}
            }
            if (found.isEmpty()) {
                try { val v = android.provider.Settings.Secure.getString(contentResolver, "imei"); if (!v.isNullOrEmpty()) { found = v; method = "Secure.imei" } } catch (e: Exception) {}
            }
        }
        if (found.isNotEmpty()) {
            infoImei = found
            imeiDiag = "via $method"
            imeiDiag2 = ""
        } else {
            infoImei = "N/A"
            imeiDiag = "This phone blocks IMEI from apps"
            imeiDiag2 = "Dial *#06# or Settings > About phone"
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
        backCams = emptyList(); frontCams = emptyList(); cameraCount = 0; cameraNames = emptyList()
        try {
            for (i in 0 until 8) {
                try {
                    val info = android.hardware.Camera.CameraInfo()
                    android.hardware.Camera.getCameraInfo(i, info)
                    if (info.facing == android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT) frontCams = frontCams + i
                    else backCams = backCams + i
                } catch (e: Exception) { break }
            }
            cameraCount = backCams.size + frontCams.size
            cameraNames = (backCams + frontCams).map { "CAM $it" }
        } catch (e: Exception) {}
    }

    private fun currentList(): List<Int> = if (curFacing == 1) frontCams else backCams

    private fun curCamId(): Int? {
        val list = currentList()
        if (list.isNotEmpty()) { if (curCamIdx >= list.size) curCamIdx = 0; return list[curCamIdx] }
        return (if (frontCams.isEmpty()) null else frontCams[0])
    }

    private fun camResMP(): Int {
        val r = camResSizes.getOrElse(camResIdx) { 1920 to 1080 }
        return ((r.first * r.second) / 1_000_000).coerceAtLeast(0)
    }

    private fun camResDim(): String {
        val r = camResSizes.getOrElse(camResIdx) { 1920 to 1080 }
        return "${r.first}\u00d7${r.second}"
    }

    private fun camResInfo(): String {
        val isMain = camResIdx == 0
        return "${camResMP()}MP ${camResDim()}${if (isMain) "  (main sensor)" else ""}"
    }

    private fun openCamera(index: Int) {
        stopFlash()
        teardownProximity()
        stopBtScan()
        closeCamera()
        curFacing = 0
        curCamIdx = 0
        openCurrentCamera()
    }

    private fun openCurrentCamera() {
        deleteCapture()
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 200)
                return
            }
        } catch (e: Exception) {}
        val id = curCamId()
        if (id == null) { return }
        try {
            cam = android.hardware.Camera.open(id)
            val p = cam?.parameters
            if (p != null) {
                val sizes = p.supportedPictureSizes.sortedByDescending { it.width.toLong() * it.height.toLong() }
                camResSizes = sizes.take(6).map { it.width to it.height }
                if (camResSizes.isEmpty()) camResSizes = listOf(1920 to 1080)
                if (camResIdx >= camResSizes.size) camResIdx = 0
                p.setPictureSize(camResSizes[camResIdx].first, camResSizes[camResIdx].second)
                val ps = p.supportedPreviewSizes.sortedByDescending { it.width.toLong() * it.height.toLong() }
                if (ps.isNotEmpty()) p.setPreviewSize(ps[0].width, ps[0].height)
                val fmodes = p.supportedFocusModes
                if (fmodes.contains(android.hardware.Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    p.focusMode = android.hardware.Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE; camFocus = "CONTINUOUS"
                } else if (fmodes.contains(android.hardware.Camera.Parameters.FOCUS_MODE_AUTO)) {
                    p.focusMode = android.hardware.Camera.Parameters.FOCUS_MODE_AUTO; camFocus = "AUTO"
                }
                if (p.supportedFlashModes.contains(android.hardware.Camera.Parameters.FLASH_MODE_OFF)) {
                    p.flashMode = android.hardware.Camera.Parameters.FLASH_MODE_OFF; camFlashMode = "OFF"
                }
                camMaxZoom = camGetMaxZoom()
                camSetZoom(0)
                camZoom = 0
            }
            val root = (window.decorView as? ViewGroup) ?: (findViewById<View>(android.R.id.content) as? ViewGroup)
            if (root != null) {
                val tv = TextureView(this)
                val wPx = if (screenW > 0) screenW else resources.displayMetrics.widthPixels
                val hPx = ((if (screenH > 0) screenH else resources.displayMetrics.heightPixels) * 0.65f).toInt()
                val lp = FrameLayout.LayoutParams(wPx, hPx, Gravity.CENTER_VERTICAL)
                tv.layoutParams = lp
                root.addView(tv)
                textureView = tv
                tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                        try {
                            val c = cam ?: return
                            // Calculate correct orientation based on screen rotation
                            val degrees = when(windowManager.defaultDisplay.rotation) {
                                android.view.Surface.ROTATION_0 -> 0
                                android.view.Surface.ROTATION_90 -> 90
                                android.view.Surface.ROTATION_180 -> 180
                                else -> 270
                            }
                            val result = if (curFacing == 1) (270 - degrees + 360) % 360 else (90 + degrees) % 360
                            c.setDisplayOrientation(result)
                            c.setPreviewTexture(st)
                            c.startPreview()
                        } catch (e: Exception) { Log.e("DT", "Cam", e) }
                    }
                    override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean { return true }
                    override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
                }
            }
        } catch (e: Exception) {
            Log.e("DT", "Camera", e)
            try { cam?.release(); cam = null } catch (e2: Exception) {}
        }
        invalidateView()
    }

    fun closeCamera() {
        try { cam?.stopPreview() } catch (e: Exception) {}
        try { cam?.release(); cam = null } catch (e: Exception) {}
        try { backgroundThread?.quitSafely(); backgroundThread = null } catch (e: Exception) {}
        backgroundHandler = null
        deleteCapture()
        try {
            val tv = textureView
            if (tv != null) {
                tv.visibility = View.INVISIBLE
                val parent = tv.parent as? ViewGroup
                if (parent != null) parent.removeView(tv)
                else {
                    val root = (window.decorView as? ViewGroup) ?: (findViewById<View>(android.R.id.content) as? ViewGroup)
                    root?.removeView(tv)
                }
            }
            textureView = null
        } catch (e: Exception) { Log.e("DT", "CloseCam", e) }
    }

    private fun camToggleFrontBack() {
        val target = if (curFacing == 1) 0 else 1
        val targetList = if (target == 1) frontCams else backCams
        if (targetList.isEmpty()) {
            // Try to switch anyway if there's any camera on the other side
            val otherList = if (curFacing == 1) backCams else frontCams
            if (otherList.isNotEmpty()) curFacing = if (curFacing == 1) 0 else 1
            else return
        } else {
            curFacing = target
        }
        curCamIdx = 0
        closeCamera()
        // Longer delay for hardware release + retry mechanism
        animHandler.postDelayed({ 
            try {
                openCurrentCamera()
            } catch (e: Exception) {
                // Retry once after another delay
                animHandler.postDelayed({ openCurrentCamera() }, 300)
            }
        }, 400)
    }

    private fun camNextLens() {
        val list = currentList()
        if (list.size > 1) {
            curCamIdx = (curCamIdx + 1) % list.size
            closeCamera()
            animHandler.postDelayed({ 
                try {
                    openCurrentCamera()
                } catch (e: Exception) {
                    animHandler.postDelayed({ openCurrentCamera() }, 300)
                }
            }, 400)
        }
    }

    private fun camCycleRes() {
        if (camResSizes.size <= 1) return
        camResIdx = (camResIdx + 1) % camResSizes.size
        try {
            val p = cam?.parameters ?: return
            p.setPictureSize(camResSizes[camResIdx].first, camResSizes[camResIdx].second)
            cam?.parameters = p
        } catch (e: Exception) {}
        invalidateView()
    }

    private fun camCycleFocus() {
        val modes = listOf("CONTINUOUS", "AUTO", "MANUAL")
        camFocus = modes[(modes.indexOf(camFocus) + 1) % modes.size]
        try {
            val p = cam?.parameters ?: return
            val m = when (camFocus) {
                "CONTINUOUS" -> android.hardware.Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                "AUTO" -> android.hardware.Camera.Parameters.FOCUS_MODE_AUTO
                else -> android.hardware.Camera.Parameters.FOCUS_MODE_EDOF
            }
            if (p.supportedFocusModes.contains(m)) p.focusMode = m
            cam?.parameters = p
        } catch (e: Exception) {}
        invalidateView()
    }

    private fun camCycleFlash() {
        val modes = listOf("OFF", "ON", "TORCH")
        camFlashMode = modes[(modes.indexOf(camFlashMode) + 1) % modes.size]
        try {
            val p = cam?.parameters ?: return
            val m = when (camFlashMode) {
                "ON" -> android.hardware.Camera.Parameters.FLASH_MODE_ON
                "TORCH" -> android.hardware.Camera.Parameters.FLASH_MODE_TORCH
                else -> android.hardware.Camera.Parameters.FLASH_MODE_OFF
            }
            if (p.supportedFlashModes.contains(m)) p.flashMode = m
            cam?.parameters = p
        } catch (e: Exception) {}
        invalidateView()
    }

    private fun camZoom(delta: Int) {
        try {
            val c = cam ?: return
            val p = c.parameters
            val max = p.maxZoom
            if (max <= 0) return
            var z = p.zoom + delta
            if (z < 0) z = 0
            if (z > max) z = max
            p.zoom = z
            c.parameters = p
            camZoom = z
        } catch (e: Exception) { Log.e("DT", "Zoom", e) }
        invalidateView()
    }

    private fun camGetMaxZoom(): Int {
        return try { cam?.let { c -> c.parameters.maxZoom } ?: 0 } catch (e: Exception) { 0 }
    }
    private fun camGetZoom(): Int {
        return try { cam?.let { c -> c.parameters.zoom } ?: 0 } catch (e: Exception) { 0 }
    }
    private fun camSetZoom(z: Int) {
        try { android.hardware.Camera::class.java.getMethod("setZoom", Int::class.javaPrimitiveType).invoke(cam, z) } catch (e: Exception) {}
    }

    private fun camTapFocus(x: Float, y: Float) {
        try {
            val c = cam ?: return
            c.autoFocus(null)
        } catch (e: Exception) { Log.e("DT", "Focus", e) }
    }

    private fun camCapture() {
        try {
            val c = cam ?: return
            val dir = getExternalFilesDir(null) ?: cacheDir
            val f = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            c.takePicture(null, null) { data, _ ->
                try {
                    f.writeBytes(data)
                    captureFile = f
                    thumb = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 8 })
                    try { c.startPreview() } catch (e: Exception) {}
                    runOnUiThread { invalidateView() }
                } catch (e: Exception) { Log.e("DT", "Cap", e) }
            }
        } catch (e: Exception) { Log.e("DT", "Cap", e) }
    }

    private fun viewPhoto() {
        try {
            val f = captureFile ?: return
            if (!f.exists()) return

            // Use FileProvider for Android 7+
            val uri = try {
                androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            } catch (e: Exception) {
                android.net.Uri.fromFile(f)
            }

            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
            intent.setDataAndType(uri, "image/jpeg")
            intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        } catch (e: Exception) {
            Log.e("DT", "ViewPhoto", e)
            // Fallback: try to open with simple file URI
            try {
                val f = captureFile ?: return
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                intent.setDataAndType(android.net.Uri.fromFile(f), "image/jpeg")
                startActivity(intent)
            } catch (e2: Exception) { Log.e("DT", "ViewPhoto2", e2) }
        }
    }

    private fun deleteCapture() {
        try { captureFile?.delete(); captureFile = null } catch (e: Exception) {}
        thumb = null
    }

    private fun camBtns(w: Float, h: Float): Map<String, RectF> {
        val m = mutableMapOf<String, RectF>()
        val bottomY = h - h * 0.12f
        val btnSize = w * 0.14f
        // Bottom row: thumbnail (left), shutter (center), flip (right)
        m["thumb"] = RectF(w * 0.05f, bottomY - btnSize * 0.7f, w * 0.05f + btnSize * 0.7f, bottomY)
        val shutSize = w * 0.18f
        m["shutter"] = RectF(w / 2 - shutSize / 2, bottomY - shutSize / 2, w / 2 + shutSize / 2, bottomY + shutSize / 2)
        m["flip"] = RectF(w * 0.85f, bottomY - btnSize * 0.7f, w * 0.85f + btnSize * 0.7f, bottomY)
        // Top row: flash, res, focus (small pills)
        val topY = h * 0.06f
        val pillW = w * 0.22f
        val pillH = h * 0.035f
        m["flash"] = RectF(w * 0.05f, topY, w * 0.05f + pillW, topY + pillH)
        m["res"] = RectF(w * 0.38f, topY, w * 0.38f + pillW, topY + pillH)
        m["focus"] = RectF(w * 0.71f, topY, w * 0.71f + pillW, topY + pillH)
        // Zoom pills (own row above the bottom bar, iPhone-style: centered, width-based)
        val zoomY = bottomY - shutSize * 0.5f - h * 0.055f
        val zoomW = w * 0.13f
        val zoomH = h * 0.032f
        val zgap = w * 0.02f
        val zTotal = zoomW * 3 + zgap * 2
        val zLeft = (w - zTotal) / 2f
        m["zminus"] = RectF(zLeft, zoomY, zLeft + zoomW, zoomY + zoomH)
        m["zval"] = RectF(zLeft + zoomW + zgap, zoomY, zLeft + zoomW * 2 + zgap, zoomY + zoomH)
        m["zplus"] = RectF(zLeft + (zoomW + zgap) * 2, zoomY, zLeft + zoomW * 3 + zgap * 2, zoomY + zoomH)
        return m
    }

    private fun drawCamControls(canvas: Canvas, w: Float, h: Float) {
        val btns = camBtns(w, h)
        // Semi-transparent bottom bar
        val barY = h - h * 0.14f
        canvas.drawRect(0f, barY, w, h, Paint().apply { color = android.graphics.Color.argb(180, 15, 15, 20) })
        // Top bar
        canvas.drawRect(0f, 0f, w, h * 0.05f, Paint().apply { color = android.graphics.Color.argb(120, 15, 15, 20) })

        // TOP: Flash pill
        val flashR = btns["flash"]!!
        val flashCol = if (camFlashMode == "OFF") "#8B949E" else "#FFC107"
        canvas.drawRoundRect(flashR, 12f, 12f, Paint().apply { color = android.graphics.Color.argb(160, 25, 30, 40) })
        canvas.drawText(when(camFlashMode){"OFF"->"\u26A0 OFF";"ON"->"\u26A0 ON";else->"\u26A0 TORCH"}, flashR.centerX(), flashR.centerY() + 6f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(flashCol); textSize = w * 0.024f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
        // TOP: Resolution pill
        val resR = btns["res"]!!
        canvas.drawRoundRect(resR, 12f, 12f, Paint().apply { color = android.graphics.Color.argb(160, 25, 30, 40) })
        canvas.drawText("${camResMP()}MP", resR.centerX(), resR.centerY() + 6f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); textSize = w * 0.024f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
        // TOP: Focus pill
        val focusR = btns["focus"]!!
        canvas.drawRoundRect(focusR, 12f, 12f, Paint().apply { color = android.graphics.Color.argb(160, 25, 30, 40) })
        canvas.drawText("FOCUS: $camFocus", focusR.centerX(), focusR.centerY() + 6f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E040FB"); textSize = w * 0.022f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

        // ZOOM PILLS
        val zvalR = btns["zval"]!!
        val zoomTxt = if (camMaxZoom > 0) "${if (camZoom == 0) "1" else camZoom}x" else "N/A"
        canvas.drawRoundRect(zvalR, 12f, 12f, Paint().apply { color = android.graphics.Color.argb(140, 25, 30, 40) })
        canvas.drawText(zoomTxt, zvalR.centerX(), zvalR.centerY() + 6f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (camMaxZoom > 0) Color.parseColor("#C9D1D9") else Color.parseColor("#4A5568"); textSize = w * 0.026f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
        if (camMaxZoom > 0) {
            canvas.drawText("\u2212", btns["zminus"]!!.centerX(), btns["zminus"]!!.centerY() + 6f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
            canvas.drawText("+", btns["zplus"]!!.centerX(), btns["zplus"]!!.centerY() + 6f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
        }

        // BOTTOM: Thumbnail (left) - tap to view
        val thumbR = btns["thumb"]!!
        canvas.drawRoundRect(thumbR, 8f, 8f, Paint().apply { color = Color.parseColor("#2D3748") })
        thumb?.let {
            canvas.drawBitmap(it, null, RectF(thumbR.left + 2, thumbR.top + 2, thumbR.right - 2, thumbR.bottom - 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        canvas.drawRoundRect(thumbR, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.5f
            color = if (thumb != null) Color.parseColor("#4CAF50") else Color.parseColor("#4A5568")
        })
        if (thumb != null) {
            // Small "eye" icon hint
            canvas.drawText("\uD83D\uDC41", thumbR.centerX(), thumbR.top - 8f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4CAF50"); textSize = w * 0.022f; textAlign = Paint.Align.CENTER })
        }

        // BOTTOM: Shutter (big white circle - iPhone style)
        val shutR = btns["shutter"]!!
        val shutCx = shutR.centerX()
        val shutCy = shutR.centerY()
        val shutR2 = shutR.width() * 0.45f
        // Outer ring
        canvas.drawCircle(shutCx, shutCy, shutR2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4f; color = Color.WHITE
        })
        // Inner fill
        canvas.drawCircle(shutCx, shutCy, shutR2 - 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F0F0F0")
        })

        // BOTTOM: Flip camera (right) - circle with arrows
        val flipR = btns["flip"]!!
        val flipCx = flipR.centerX()
        val flipCy = flipR.centerY()
        val flipR2 = flipR.width() * 0.45f
        canvas.drawCircle(flipCx, flipCy, flipR2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.5f; color = Color.parseColor("#C9D1D9")
        })
        // Draw simple flip arrow
        canvas.drawText("\u21C4", flipCx, flipCy + 8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.035f; textAlign = Paint.Align.CENTER })
    }

    // ---------- PROXIMITY SENSOR TEST ----------
    private var proximityListener: android.hardware.SensorEventListener? = null
    private fun setupProximity() {
        try {
            val sm = getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager ?: return
            val sensor = sm.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY) ?: return
            proximityListener = object : android.hardware.SensorEventListener {
                override fun onSensorChanged(event: android.hardware.SensorEvent) {
                    proximityNear = event.values[0] < sensor.maximumRange
                    if (selectedTest == 15) invalidateView()
                }
                override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
            }
            sm.registerListener(proximityListener, sensor, android.hardware.SensorManager.SENSOR_DELAY_NORMAL)
        } catch (e: Exception) { Log.e("DT", "Prox", e) }
    }

    private fun teardownProximity() {
        try {
            val sm = getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager
            proximityListener?.let { sm?.unregisterListener(it) }
            proximityListener = null
        } catch (e: Exception) {}
    }

    // ---------- BLUETOOTH SCAN TEST ----------
    private var btScanHandler: android.os.Handler? = null
    private fun startBtScan() {
        // Request runtime permissions first (API 31+: BLUETOOTH_SCAN + BLUETOOTH_CONNECT; older: location needed for discovery)
        try {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val needed = mutableListOf<String>()
                if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) needed.add(android.Manifest.permission.BLUETOOTH_SCAN)
                if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) needed.add(android.Manifest.permission.BLUETOOTH_CONNECT)
                if (needed.isNotEmpty()) {
                    btScanResult = "Grant Bluetooth permission and tap again"
                    invalidateView()
                    ActivityCompat.requestPermissions(this, needed.toTypedArray(), 400)
                    return
                }
            } else {
                if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    btScanResult = "Location permission needed for BT scan - tap to grant"
                    invalidateView()
                    ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION), 400)
                    return
                }
            }
        } catch (e: Exception) {}
        btScanActive = true
        btDevices.clear()
        btScanResult = ""
        try {
            val btManager = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            if (btManager == null) { btScanResult = "NO ADAPTER"; invalidateView(); return }
            if (!btManager.isEnabled) {
                try { btManager.enable() } catch (e: Exception) { btScanResult = "BT DISABLED - enable in settings"; invalidateView(); return }
            }
            // Start discovery
            try { btManager.startDiscovery() } catch (e: SecurityException) {
                btScanResult = "NO PERMISSION - grant BLUETOOTH_SCAN"; invalidateView(); return
            } catch (e: Exception) { btScanResult = "SCAN FAILED: ${e.message}"; invalidateView(); return }

            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context, intent: android.content.Intent) {
                    val action = intent.action
                    if (action == android.bluetooth.BluetoothDevice.ACTION_FOUND) {
                        val device = intent.getParcelableExtra<android.bluetooth.BluetoothDevice>(android.bluetooth.BluetoothDevice.EXTRA_DEVICE)
                        if (device != null) {
                            val name = device.name ?: "Unknown"
                            val mac = device.address
                            if (btDevices.none { it.second == mac }) {
                                btDevices.add(name to mac)
                                runOnUiThread { invalidateView() }
                            }
                        }
                    } else if (action == android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED) {
                        btScanResult = "SCAN COMPLETE - found ${btDevices.size} devices"
                        runOnUiThread { invalidateView() }
                    }
                }
            }
            registerReceiver(receiver, android.content.IntentFilter(android.bluetooth.BluetoothDevice.ACTION_FOUND))
            registerReceiver(receiver, android.content.IntentFilter(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED))

            // Auto-stop after 15 seconds
            btScanHandler = android.os.Handler(android.os.Looper.getMainLooper())
            btScanHandler?.postDelayed({
                try { btManager?.cancelDiscovery() } catch (e: Exception) {}
                btScanActive = false
                btScanResult = "SCAN COMPLETE - found ${btDevices.size} devices"
                invalidateView()
            }, 15000)
        } catch (e: Exception) {
            btScanResult = "ERROR: ${e.message}"
            invalidateView()
        }
    }

    private fun stopBtScan() {
        btScanActive = false
        try {
            val btManager = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            btManager?.cancelDiscovery()
        } catch (e: Exception) {}
        btScanHandler?.removeCallbacksAndMessages(null)
        btScanHandler = null
    }

    // ---------- GPU 3D (WebGL2 v14, id 17) ----------
    private var webglView: WebView? = null
    private var webglReady = false
    private var webglGpu = ""
    private var webglFps = 0.0
    private var webglMin = 0.0
    private var webglObjects = 0
    private var webglShadow = true
    private var webglRefl = true
    private var webglQuality = true
    private var webglFpsTick = 0L

    private inner class GlBridge {
        @JavascriptInterface
        fun report(json: String) {
            try {
                val o = org.json.JSONObject(json)
                webglReady = true
                webglGpu = o.optString("gpu", "")
                webglFps = o.optDouble("fps", 0.0)
                webglMin = o.optDouble("min", 0.0)
                webglObjects = o.optInt("objects", 0)
                webglShadow = o.optBoolean("shadow", true)
                webglRefl = o.optBoolean("refl", true)
                webglQuality = o.optBoolean("quality", true)
            } catch (e: Exception) {}
        }
        @JavascriptInterface
        fun ready() { webglReady = true }
    }

    private fun ensureWebglView(): WebView {
        webglView?.let { return it }
        val v = WebView(this)
        v.settings.javaScriptEnabled = true
        v.settings.domStorageEnabled = true
        v.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        v.settings.allowFileAccess = true
        v.setBackgroundColor(Color.parseColor("#05070f"))
        v.addJavascriptInterface(GlBridge(), "Android")
        webglView = v
        return v
    }

    private fun openWebgl() {
        webglReady = false
        webglGpu = ""; webglFps = 0.0; webglMin = 0.0; webglObjects = 0
        webglShadow = true; webglRefl = true; webglQuality = true
        val v = ensureWebglView()
        try {
            val dir = java.io.File(filesDir, "webgl")
            dir.mkdirs()
            val f = java.io.File(dir, "scene.html")
            assets.open("webgl/scene.html").use { ins -> f.outputStream().use { ins.copyTo(it) } }
            v.loadUrl("file://" + f.absolutePath)
        } catch (e: Exception) {
            webglGpu = "LOAD ERR: ${e.message}"
        }
    }

    private fun closeWebgl() {
        try { webglView?.stopLoading() } catch (e: Exception) {}
    }

    private fun webglJs(js: String) {
        try { webglView?.evaluateJavascript(js, null) } catch (e: Exception) {}
    }

    private fun webglToggleShadow() { webglShadow = !webglShadow; webglJs("window.__purrinToggle && window.__purrinToggle('shadow');") }
    private fun webglToggleRefl() { webglRefl = !webglRefl; webglJs("window.__purrinToggle && window.__purrinToggle('refl');") }
    private fun webglToggleQuality() { webglQuality = !webglQuality; webglJs("window.__purrinToggle && window.__purrinToggle('quality');") }

    // ---------- MENU (grid of square icon tiles) ----------
    private data class MenuTile(val id: Int, val label: String, val icon: String, val color: Int)
    private val menuItems = listOf(
        MenuTile(1, "TOUCH", "\uD83D\uDc46", Color.parseColor("#58A6FF")),
        MenuTile(2, "SPEAKER", "\uD83D\uDD0A", Color.parseColor("#4CAF50")),
        MenuTile(3, "NETWORK", "\uD83D\uDCE6", Color.parseColor("#FF9800")),
        MenuTile(4, "DISPLAY", "\uD83D\uDCCA\uFE0F", Color.parseColor("#E040FB")),
        MenuTile(5, "BUTTONS", "\uD83D\uDD18", Color.parseColor("#F44336")),
        MenuTile(6, "GPS", "\uD83D\uDCCD", Color.parseColor("#00BCD4")),
        MenuTile(7, "CAMERA", "\uD83D\uDCF7", Color.parseColor("#FF5722")),
        MenuTile(8, "CELLULAR", "\uD83D\uDE01", Color.parseColor("#AB47BC")),
        MenuTile(9, "MIC", "\uD83C\uDFA4", Color.parseColor("#00E676")),
        MenuTile(10, "BRIGHTNESS", "\u2600\uFE0F", Color.parseColor("#FFD700")),
        MenuTile(11, "INFO", "\u2139\uFE0F", Color.parseColor("#29B6F6")),
        MenuTile(12, "VIBRATE", "\uD83D\uDCF3", Color.parseColor("#64B5F6")),
        MenuTile(13, "TORCH", "\uD83D\uDD26", Color.parseColor("#FFC107")),
        MenuTile(14, "CHARGER", "\uD83D\uDD0C", Color.parseColor("#26A69A")),
        MenuTile(15, "PROXIMITY", "\uD83D\uDC64", Color.parseColor("#80DEEA")),
        MenuTile(16, "BT SCAN", "\uD83D\uDF66", Color.parseColor("#42A5F5")),
        MenuTile(17, "GPU 3D", "\uD83C\uDFAE", Color.parseColor("#00E5FF"))
    )

    private fun menuRects(w: Float, h: Float, pad: Float): List<RectF> {
        val cols = 3
        val rows = Math.ceil(menuItems.size / 3.0).toInt()
        val top = h * 0.10f
        val bottom = h - 2 * pad
        val gap = pad * 0.7f
        val availW = w - 2f * pad
        val availH = bottom - top
        var tile = minOf((availW - (cols - 1) * gap) / cols, (availH - (rows - 1) * gap) / rows)
        if (tile <= 0) tile = 1f
        val gridW = cols * tile + (cols - 1) * gap
        val gridH = rows * tile + (rows - 1) * gap
        val ox = pad + (availW - gridW) / 2f
        val oy = top + (availH - gridH) / 2f
        val out = ArrayList<RectF>()
        for (k in menuItems.indices) {
            val c = k % cols
            val r = k / cols
            val x = ox + c * (tile + gap)
            val y = oy + r * (tile + gap)
            out.add(RectF(x, y, x + tile, y + tile))
        }
        return out
    }

    private fun appIcon(): Bitmap? {
        if (appLogo == null) {
            try {
                val resId = resources.getIdentifier("ic_launcher", "mipmap", packageName)
                if (resId != 0) appLogo = BitmapFactory.decodeResource(resources, resId)
            } catch (e: Exception) {}
        }
        return appLogo
    }

    private fun drawAppHeader(canvas: Canvas, w: Float, h: Float) {
        val s = h * 0.038f
        val x = w * 0.03f
        val y = h * 0.018f
        appIcon()?.let {
            canvas.drawBitmap(it, null, RectF(x, y, x + s, y + s), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        canvas.drawText("Purrin Phone Tester", x + s + w * 0.02f, y + s * 0.74f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#C9D1D9"); textSize = s * 0.52f
                typeface = Typeface.DEFAULT_BOLD
            })
    }

    // ---------- VIBRATION TEST ----------
    private fun startVibration() {
        stopVibration()
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            val pattern = longArrayOf(0, 500, 200, 500, 200, 500, 200, 500)
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, 0)
            }
            vibActive = true
        } catch (e: Exception) { vibActive = false }
        invalidateView()
    }

    private fun stopVibration() {
        vibActive = false
        try { (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.cancel() } catch (e: Exception) {}
        invalidateView()
    }

    // ---------- FLASHLIGHT TEST (CameraManager - modern API) ----------
    private fun setFlash(on: Boolean) {
        if (on) {
            if (flashOn) return
            try {
                val cm = getSystemService(Context.CAMERA_SERVICE) as? android.hardware.camera2.CameraManager ?: return
                // Find a camera with flash
                var torchCam = ""
                for (id in cm.cameraIdList) {
                    val ch = cm.getCameraCharacteristics(id)
                    val flash = ch.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)
                    if (flash == true) { torchCam = id; break }
                }
                if (torchCam.isEmpty()) { flashOn = false; invalidateView(); return }
                cm.setTorchMode(torchCam, true)
                flashOn = true
            } catch (e: Exception) { Log.e("DT", "Flash", e); flashOn = false }
            invalidateView()
        } else {
            stopFlash()
        }
    }

    private fun stopFlash() {
        flashOn = false
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? android.hardware.camera2.CameraManager
            for (id in cm?.cameraIdList ?: emptyArray()) {
                try { cm?.setTorchMode(id, false) } catch (e: Exception) {}
            }
        } catch (e: Exception) {}
        invalidateView()
    }

    private fun restoreBrightness() {
        try {
            val p = window.attributes
            p.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = p
        } catch (e: Exception) {}
    }

    private fun forceFullBrightness() {
        try {
            val p = window.attributes
            p.screenBrightness = 1f
            window.attributes = p
        } catch (e: Exception) {}
    }

    // ---------- CHARGER TEST ----------
    private fun readCharger() {
        try {
            val stat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = stat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            chgStatus = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "CHARGING"
                BatteryManager.BATTERY_STATUS_DISCHARGING -> "DISCHARGING"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "NOT CHARGING"
                BatteryManager.BATTERY_STATUS_FULL -> "FULL"
                else -> "UNKNOWN"
            }
            val plugged = stat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            chgPlugged = when (plugged) {
                BatteryManager.BATTERY_PLUGGED_AC -> "AC / Wall"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                else -> "None"
            }
            val volt = stat?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            chgVoltage = if (volt > 0) "${volt} mV" else "n/a"
            val microA = Math.abs(stat?.getIntExtra("current_now", 0) ?: 0)
            chgCurrent = if (microA != 0) "${microA / 1000f} mA" else "n/a"
            if (volt > 0 && microA != 0) {
                val watts = (volt * microA) * 1e-9
                chgWatts = String.format("%.2f W", watts)
            } else {
                chgWatts = "n/a"
            }
            chgHealth = if (status == BatteryManager.BATTERY_STATUS_FULL) "FULL"
                else if (status == BatteryManager.BATTERY_STATUS_CHARGING) "CHARGING OK"
                else "see Settings > Battery"
        } catch (e: Exception) {
            chgStatus = "ERROR"; chgVoltage = "n/a"; chgCurrent = "n/a"
            chgWatts = "n/a"; chgHealth = "n/a"; chgPlugged = "n/a"
        }
        invalidateView()
    }

    // ---------- EXTRA DEVICE INFO ----------
    private fun collectExtraInfo() {
        try { infoModel = (Build.MANUFACTURER + " " + Build.MODEL).trim() } catch (e: Exception) { infoModel = "--" }
        try { infoAndroid = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" } catch (e: Exception) { infoAndroid = "--" }
        try {
            val dm = DisplayMetrics()
            (getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager)?.defaultDisplay?.getRealMetrics(dm)
            infoRes = "${dm.widthPixels} x ${dm.heightPixels}"
        } catch (e: Exception) {
            try {
                val dm = resources.displayMetrics
                infoRes = "${dm.widthPixels} x ${dm.heightPixels}"
            } catch (e2: Exception) { infoRes = "--" }
        }
    }

    fun playSpeaker(top: Boolean) {
        // TOGGLE: if already playing on this channel, stop. Otherwise start looping.
        if (speakerOn && speakerChannel == top) {
            stopSpeaker()
            return
        }
        // Stop other channel if playing
        stopSpeaker()
        speakerOn = true
        speakerChannel = top
        if (top) { speakerTop = true; speakerBottom = false } else { speakerBottom = true; speakerTop = false }
        invalidateView()
        try {
            val stream = if (top) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
            toneGen = ToneGenerator(stream, 100)
            // Loop: play a pattern of tones
            val loopRunnable = object : Runnable {
                var patternIdx = 0
                override fun run() {
                    if (!speakerOn) return
                    try {
                        // Play a simple pattern using the two available tones
                        val toneCode = if (patternIdx % 2 == 0) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_BEEP2
                        val dur = if (patternIdx % 4 == 0) 600 else 300
                        toneGen?.startTone(toneCode, dur)
                        patternIdx++
                    } catch (e: Exception) { stopSpeaker(); return }
                    mainHandler.postDelayed(this, 500)
                }
            }
            speakerLoop = loopRunnable
            mainHandler.postDelayed(loopRunnable, 0)
        } catch (e: Exception) {
            try { toneGen?.release() } catch (x: Exception) {}
            toneGen = null
            speakerOn = false
            speakerTop = false
            speakerBottom = false
            invalidateView()
        }
    }

    private fun stopSpeaker() {
        speakerOn = false
        speakerLoop?.let { mainHandler.removeCallbacks(it) }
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
                menuAnimStart = System.currentTimeMillis()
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
        stopVibration()
        stopFlash()
        closeCamera()
    }

    override fun onDestroy() {
        try { stopSpeaker() } catch (e: Exception) {}
        try { stopMic() } catch (e: Exception) {}
        try { stopBrightness() } catch (e: Exception) {}
        try { stopVibration() } catch (e: Exception) {}
        try { stopFlash() } catch (e: Exception) {}
        try { closeCamera() } catch (e: Exception) {}
        try { closeWebgl(); webglView?.destroy(); webglView = null } catch (e: Exception) {}
        super.onDestroy()
    }

    override fun onBackPressed() {
        if (selectedTest != 0) {
            stopSpeaker()
            if (selectedTest == 9) stopMic()
            stopBrightness()
            restoreBrightness()
            stopVibration()
            stopFlash()
            selectedTest = 0
            menuAnimStart = System.currentTimeMillis()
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
        if (requestCode == 400) {
            val allGranted = grantResults.isNotEmpty() && grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED }
            if (allGranted) startBtScan()
            else { btScanActive = false; btScanResult = "Bluetooth permission DENIED - enable in app settings"; invalidateView() }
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
        brightnessRunnable?.let { mainHandler.removeCallbacks(it) }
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
        brightnessRunnable?.let { mainHandler.removeCallbacks(it) }
        brightnessRunnable = null
        brightnessValue = 1f
        brightnessDirection = -1
        // Restore the brightness that was there before the test started
        try {
            val p = window.attributes
            p.screenBrightness = brightnessOriginal
            window.attributes = p
        } catch (e: Exception) {}
        // Belt and suspenders: also clear any override so the system value shows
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
        // Remember current brightness so we can restore it exactly on stop
        try { brightnessOriginal = window.attributes.screenBrightness }
        catch (e: Exception) { brightnessOriginal = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        brightnessActive = true
        brightnessValue = 1f
        brightnessDirection = -1
        val runnable = object : Runnable {
            var count = 0
            override fun run() {
                if (!brightnessActive) { stopBrightness(); return }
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
                if (count < 1000) mainHandler.postDelayed(this, 50)
                else stopBrightness()
            }
        }
        brightnessRunnable = runnable
        mainHandler.postDelayed(runnable, 50)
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
                    stopSpeaker()
                    if (selectedTest == 9) stopMic()
                    stopBrightness()
                    stopVibration()
                    stopFlash()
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
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        val rects = menuRects(w, h, pad)
                        for ((k, r) in rects.withIndex()) {
                            if (r.contains(e.x, e.y)) {
                                val i = menuItems[k].id
                                selectedTest = i
                                stopSpeaker()
                                if (i != 9) stopMic()
                                if (i != 10) stopBrightness()
                                if (i != 7) closeCamera()
                                if (i != 12) stopVibration()
                                if (i != 13) stopFlash()
                                drawPaths.clear()
                                showBackBtn = i != 4
                                if (i == 6) startGps()
                                if (i == 7) openCamera(0)
                                if (i == 8) checkCellular()
                                if (i == 9) startMic()
                                if (i == 10) startBrightness()
                                if (i == 11) { collectExtraInfo(); refreshImei(); lockVolume() }
                                if (i == 14) readCharger()
                                invalidateView()
                                return true
                            }
                        }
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
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        val btns = camBtns(w, h)
                        if (btns["thumb"]!!.contains(e.x, e.y)) {
                            if (thumb != null) { viewPhoto(); invalidateView() }
                        }
                        else if (btns["flip"]!!.contains(e.x, e.y)) camToggleFrontBack()
                        else if (btns["shutter"]!!.contains(e.x, e.y)) camCapture()
                        else if (btns["flash"]!!.contains(e.x, e.y)) camCycleFlash()
                        else if (btns["res"]!!.contains(e.x, e.y)) camCycleRes()
                        else if (btns["focus"]!!.contains(e.x, e.y)) camCycleFocus()
                        else if (btns["zminus"]!!.contains(e.x, e.y)) camZoom(-1)
                        else if (btns["zplus"]!!.contains(e.x, e.y)) camZoom(1)
                        else if (e.y > h * 0.5f && e.y < h * 0.85f) camTapFocus(e.x, e.y)
                    }
                    return true
                }
                10 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        startBrightness()
                    }
                    return true
                }
                12 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        if (vibActive) stopVibration() else startVibration()
                    }
                    return true
                }
                13 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        setFlash(!flashOn)
                    }
                    return true
                }
                14 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        readCharger()
                    }
                    return true
                }
                15 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        proximityActive = !proximityActive
                        invalidateView()
                    }
                    return true
                }
                16 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        if (!btScanActive) startBtScan()
                        else stopBtScan()
                        invalidateView()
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
                canvas.drawColor(Color.parseColor("#0D1117"))
                drawAppHeader(canvas, w, h)
                val list = currentList()
                val facingName = if (curFacing == 1) "FRONT" else "REAR"
                val name = if (list.isNotEmpty()) "Cam ${curCamIdx + 1}/${list.size}" else "CAM"
                canvas.drawText("CAMERA   $facingName   $name", w / 2, h * 0.55f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE; textSize = w * 0.03f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        setShadowLayer(4f, 1f, 1f, Color.BLACK)
                    })
                // captured thumbnail (top-right)
                val ts = w * 0.12f
                val tx = w - ts - w * 0.03f
                val ty = h * 0.10f
                if (thumb != null) {
                    canvas.drawRect(tx, ty, tx + ts, ty + ts, Paint().apply { color = Color.parseColor("#222222") })
                    thumb?.let { canvas.drawBitmap(it, null, RectF(tx + 2f, ty + 2f, tx + ts - 2f, ty + ts - 2f), Paint(Paint.FILTER_BITMAP_FLAG)) }
                    canvas.drawText("TAP=DEL", tx + ts / 2f, ty + ts + h * 0.02f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.022f; textAlign = Paint.Align.CENTER })
                } else {
                    canvas.drawText("SENSOR: ${camResInfo()}", w / 2f, h * 0.575f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFC107"); textSize = w * 0.026f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText("TAP PREVIEW = FOCUS", w / 2f, h * 0.60f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.02f; textAlign = Paint.Align.CENTER })
                }
                drawCamControls(canvas, w, h)
                drawBackButton(canvas, w, h)
                return
            }

            // Gradient background (deep navy to dark purple)
            val bgGrad = android.graphics.LinearGradient(0f, 0f, 0f, h,
                android.graphics.Color.parseColor("#0A0E1A"),
                android.graphics.Color.parseColor("#12101E"),
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, Paint().apply { shader = bgGrad })
            drawAppHeader(canvas, w, h)
            // Accent line under header
            // Material accent gradient line
        val accentGrad = android.graphics.LinearGradient(w * 0.03f, 0f, w * 0.97f, 0f,
            android.graphics.Color.parseColor("#6C63FF"),
            android.graphics.Color.parseColor("#00BCD4"),
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(w * 0.03f, h * 0.055f, w * 0.97f, h * 0.055f + 2.5f,
            Paint().apply { shader = accentGrad; alpha = 180 })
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
                    // Stagger animation: each tile fades in 60ms after the previous
                    if (menuAnimStart == 0L) menuAnimStart = System.currentTimeMillis()
                    val elapsed = System.currentTimeMillis() - menuAnimStart
                    val rects = menuRects(w, h, pad)
                    for ((k, r) in rects.withIndex()) {
                        val it = menuItems[k]
                        val tileDelay = k * 60L
                        val tileElapsed = (elapsed - tileDelay).coerceAtLeast(0)
                        val tileA = (Math.min(tileElapsed, 350L).toInt() * 255 / 350).coerceIn(0, 255)
                        if (tileA == 0) continue
                        val aF = tileA / 255f
                        // Gradient fill
                        val dark = android.graphics.Color.argb((18 * aF).toInt(), 20, 25, 35)
                        val light = android.graphics.Color.argb((28 * aF).toInt(), 30, 38, 52)
                        val tileGrad = android.graphics.LinearGradient(r.left, r.top, r.left, r.bottom, dark, light, android.graphics.Shader.TileMode.CLAMP)
                        canvas.drawRoundRect(r, 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = tileGrad; this.alpha = tileA
                        })
                        // Colored border with glow
                        canvas.drawRoundRect(r, 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE; strokeWidth = 2f
                            color = android.graphics.Color.argb(tileA, android.graphics.Color.red(it.color), android.graphics.Color.green(it.color), android.graphics.Color.blue(it.color))
                            setShadowLayer(8f, 0f, 0f, android.graphics.Color.argb((60 * aF).toInt(), android.graphics.Color.red(it.color), android.graphics.Color.green(it.color), android.graphics.Color.blue(it.color)))
                        })
                        // Icon
                        canvas.drawText(it.icon, r.centerX(), r.centerY() - r.height() * 0.06f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                textSize = r.height() * 0.40f; textAlign = Paint.Align.CENTER; this.alpha = tileA
                            })
                        // Label
                        canvas.drawText(it.label, r.centerX(), r.bottom - r.height() * 0.13f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.argb(tileA, android.graphics.Color.red(it.color), android.graphics.Color.green(it.color), android.graphics.Color.blue(it.color))
                                textSize = r.height() * 0.10f
                                textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                                letterSpacing = 0.05f
                            })
                        // Continue animation
                        if (tileA < 255) {
                            animHandler.postDelayed({ invalidateView() }, 30)
                        }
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
                    canvas.drawText("DEVICE INFO", w / 2, h * 0.065f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#00BCD4"); textSize = w * 0.04f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("Model: $infoModel", pad, h * 0.13f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    canvas.drawText("Android: $infoAndroid", pad, h * 0.18f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    canvas.drawText("CPU: $infoCpu", pad, h * 0.23f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    canvas.drawText("RAM: $infoRam", pad, h * 0.28f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    canvas.drawText("Storage: $infoStorage", pad, h * 0.33f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    canvas.drawText("Display: $infoRes", pad, h * 0.38f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    canvas.drawText("Operator: $operatorText", pad, h * 0.43f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    canvas.drawText("SIM: $simStateText  ($simCountText)", pad, h * 0.48f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.025f })
                    val permC = if (permPhone == "YES") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                    canvas.drawText("Phone permission: $permPhone", pad, h * 0.53f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = permC; textSize = w * 0.025f; typeface = Typeface.DEFAULT_BOLD })
                    val imeiC = if (infoImei == "N/A") Color.parseColor("#F44336") else Color.parseColor("#58A6FF")
                    canvas.drawText("IMEI: $infoImei", pad, h * 0.60f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = imeiC; textSize = w * 0.032f; typeface = Typeface.DEFAULT_BOLD })
                    if (imeiDiag.isNotEmpty()) canvas.drawText(imeiDiag, pad, h * 0.66f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); textSize = w * 0.024f; typeface = Typeface.DEFAULT_BOLD })
                    if (imeiDiag2.isNotEmpty()) canvas.drawText(imeiDiag2, pad, h * 0.705f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); textSize = w * 0.024f; typeface = Typeface.DEFAULT_BOLD })
                    // Barcode (only draw if real IMEI is available)
                    if (infoImei != "N/A" && infoImei != "--") {
                        val barY = h * 0.76f
                        val barH = h * 0.06f
                        var bx = pad
                        val imeiStr = infoImei
                        for (c in imeiStr) {
                            if (c == 'N') continue
                            val digit = (c - '0').coerceAtLeast(0)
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
                    } else {
                        val barY = h * 0.78f
                        canvas.drawText("No IMEI barcode available", w / 2, barY,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#FF9800"); textSize = w * 0.028f
                                textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                            })
                        canvas.drawText("(Dial *#06# to see it)", w / 2, barY + 35f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#C9D1D9"); textSize = w * 0.024f
                                textAlign = Paint.Align.CENTER
                            })
                    }
                    drawBackButton(canvas, w, h)
                }
                12 -> {
                    canvas.drawText("VIBRATION TEST", w / 2, h * 0.18f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64B5F6"); textSize = w * 0.042f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    val vCol = if (vibActive) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9")
                    canvas.drawText(if (vibActive) "VIBRATING..." else "READY", w / 2, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = vCol; textSize = w * 0.04f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawCircle(w / 2f, h * 0.6f, w * 0.14f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (vibActive) Color.parseColor("#4CAF50") else Color.parseColor("#30363D") })
                    canvas.drawText(if (vibActive) "TAP TO STOP" else "TAP TO VIBRATE", w / 2f, h * 0.6f + w * 0.14f + w * 0.05f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
                    drawBackButton(canvas, w, h)
                }
                13 -> {
                    canvas.drawText("FLASHLIGHT TEST", w / 2, h * 0.18f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFC107"); textSize = w * 0.042f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText(if (flashOn) "\uD83D\uDD26 ON" else "\uD83D\uDD26 OFF", w / 2, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (flashOn) Color.parseColor("#FFC107") else Color.parseColor("#C9D1D9"); textSize = w * 0.06f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawCircle(w / 2f, h * 0.62f, w * 0.14f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (flashOn) Color.parseColor("#FFC107") else Color.parseColor("#30363D") })
                    canvas.drawText(if (flashOn) "TAP TO TURN OFF" else "TAP TO TURN ON", w / 2f, h * 0.62f + w * 0.14f + w * 0.05f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
                    drawBackButton(canvas, w, h)
                }
                14 -> {
                    canvas.drawText("CHARGER TEST", w / 2, h * 0.08f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#26A69A"); textSize = w * 0.042f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    val stCol = if (chgStatus == "CHARGING" || chgStatus == "FULL") Color.parseColor("#4CAF50") else Color.parseColor("#FF9800")
                    canvas.drawText("Status: $chgStatus", pad, h * 0.16f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stCol; textSize = w * 0.03f; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText("Source: $chgPlugged", pad, h * 0.23f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f })
                    canvas.drawText("Voltage: $chgVoltage", pad, h * 0.30f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f })
                    canvas.drawText("Current: $chgCurrent", pad, h * 0.37f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f })
                    canvas.drawText("Power: $chgWatts", pad, h * 0.44f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#26A69A"); textSize = w * 0.034f; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText("Battery health: $chgHealth", pad, h * 0.52f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.028f })
                    canvas.drawText("TAP ANYWHERE TO REFRESH", w / 2, h * 0.85f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.026f; textAlign = Paint.Align.CENTER })
                    drawBackButton(canvas, w, h)
                }
                15 -> {
                    canvas.drawText("PROXIMITY SENSOR", w / 2, h * 0.18f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#80DEEA"); textSize = w * 0.042f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText(if (proximityNear) "\uD83D\uDC64 NEAR" else "\uD83D\uDC64 FAR", w / 2, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (proximityNear) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9"); textSize = w * 0.05f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText(if (proximityActive) "PLACE FINGER OVER TOP SENSOR" else "TAP TO ACTIVATE", w / 2, h * 0.55f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.026f; textAlign = Paint.Align.CENTER })
                    val proxCol = if (proximityNear) Color.parseColor("#4CAF50") else Color.parseColor("#30363D")
                    canvas.drawCircle(w / 2f, h * 0.72f, w * 0.12f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = proxCol; setShadowLayer(if (proximityNear) 20f else 0f, 0f, 0f, Color.parseColor("#4CAF50")) })
                    canvas.drawText("EARPIECE / FOREHEAD", w / 2, h * 0.88f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.022f; textAlign = Paint.Align.CENTER })
                    drawBackButton(canvas, w, h)
                }
                16 -> {
                    canvas.drawText("BLUETOOTH SCAN", w / 2, h * 0.12f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#42A5F5"); textSize = w * 0.042f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

                    // Status
                    val statusColor = if (btScanActive) Color.parseColor("#4CAF50") else if (btDevices.isEmpty()) Color.parseColor("#F44336") else Color.parseColor("#4CAF50")
                    val statusText = if (btScanActive) "SCANNING... (${btDevices.size} found)" else if (btDevices.isEmpty()) "NO DEVICES" else "FOUND ${btDevices.size} DEVICES"
                    canvas.drawText(statusText, w / 2, h * 0.22f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusColor; textSize = w * 0.035f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

                    if (btScanResult.isNotEmpty()) {
                        canvas.drawText(btScanResult, w / 2, h * 0.30f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.026f; textAlign = Paint.Align.CENTER })
                    }

                    // Device list
                    if (btDevices.isNotEmpty()) {
                        val listTop = h * 0.38f
                        val listBottom = h * 0.85f
                        val itemH = w * 0.08f
                        val maxVisible = ((listBottom - listTop) / itemH).toInt().coerceAtMost(btDevices.size)

                        for (i in 0 until maxVisible) {
                            val (name, mac) = btDevices[i]
                            val y = listTop + i * itemH
                            // Background pill
                            canvas.drawRoundRect(RectF(pad, y - itemH * 0.3f, w - pad, y + itemH * 0.5f), 8f, 8f,
                                Paint().apply { color = Color.parseColor("#1A2027") })
                            // Name
                            canvas.drawText(name, pad + w * 0.02f, y + itemH * 0.15f,
                                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.03f; typeface = Typeface.DEFAULT_BOLD })
                            // MAC
                            canvas.drawText(mac, w - pad - w * 0.02f, y + itemH * 0.15f,
                                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.024f; textAlign = Paint.Align.RIGHT })
                        }

                        if (btDevices.size > maxVisible) {
                            canvas.drawText("+${btDevices.size - maxVisible} more...", w / 2, listBottom + itemH * 0.3f,
                                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.026f; textAlign = Paint.Align.CENTER })
                        }
                    }

                    // Tap hint
                    canvas.drawText(if (btScanActive) "TAP TO STOP" else "TAP TO SCAN", w / 2, h * 0.92f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.026f; textAlign = Paint.Align.CENTER })
                    drawBackButton(canvas, w, h)
                }
                17 -> {
                    // WebGL view kreslená jako bitmapu přes Canvas (funguje i se starými SDK)
                    val v = webglView
                    if (v != null && v.width > 0 && v.height > 0) {
                        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
                        val cv = android.graphics.Canvas(bmp)
                        v.draw(cv)
                        val dst = RectF(0f, 0f, w, h - h * 0.12f)
                        val src = RectF(0f, 0f, v.width.toFloat(), v.height.toFloat())
                        canvas.drawBitmap(bmp, src, dst, null)
                    } else {
                        canvas.drawText("LOADING 3D SCENE...", w / 2, h * 0.4f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
                    }
                    // HUD panel
                    val hudTop = h * 0.10f
                    canvas.drawRoundRect(RectF(pad, hudTop, w - pad, hudTop + h * 0.13f), 12f, 12f,
                        Paint().apply { color = Color.parseColor("#CC0A0E18") })
                    val gpuTxt = if (webglGpu.isNotEmpty()) webglGpu else "..."
                    val gpuShort = if (gpuTxt.length > 42) gpuTxt.substring(0, 40) + ".." else gpuTxt
                    canvas.drawText("GPU 3D  " + gpuShort, pad + w * 0.02f, hudTop + h * 0.035f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9ADCFF"); textSize = w * 0.026f; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText("FPS: %.1f  min: %.1f  objects: %d".format(webglFps, webglMin, webglObjects),
                        pad + w * 0.02f, hudTop + h * 0.075f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.026f })
                    canvas.drawText("S: " + (if (webglShadow) "ZAP" else "VYP") + "   R: " + (if (webglRefl) "ZAP" else "VYP") + "   Q: " + (if (webglQuality) "VYS" else "NIZ"),
                        pad + w * 0.02f, hudTop + h * 0.115f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.026f })
                    // Spodni pásky - tlacitka
                    val bandY = h - h * 0.12f
                    val third = w / 3f
                    val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#161B22") }
                    canvas.drawRect(0f, bandY, third, h, bPaint)
                    canvas.drawRect(third, bandY, third * 2, h, bPaint)
                    canvas.drawRect(third * 2, bandY, w, h, bPaint)
                    val btnCol = Color.parseColor("#9ADCFF")
                    canvas.drawText(if (webglShadow) "STINY: ZAP" else "STINY: VYP", third / 2, bandY + h * 0.075f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = btnCol; textSize = w * 0.028f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText(if (webglRefl) "ODRAZY: ZAP" else "ODRAZY: VYP", third * 1.5f, bandY + h * 0.075f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = btnCol; textSize = w * 0.028f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    canvas.drawText(if (webglQuality) "KVALITA: VYS" else "KVALITA: NIZ", third * 2.5f, bandY + h * 0.075f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = btnCol; textSize = w * 0.028f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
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

