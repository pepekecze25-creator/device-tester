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
import android.telephony.SignalStrength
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

    private val displayColors = intArrayOf(
        Color.WHITE, Color.BLACK, Color.RED, Color.GREEN,
        Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            // Extend into cutout/notch area for full screen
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
        listCameras()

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
                wifiMac = "HIDDEN (Android)
                wifiDead = false
                wifiHidden = true
            } else {
                wifiMac = "UNAVAILABLE"
                wifiDead = true
                wifiHidden = false
            }
        } catch (e: Exception) {
            wifiMac = "HIDDEN (Android)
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
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
            val signal = tm.signalStrength
            if (signal != null) {
                cellStrength = signal.allLevels.maxOrNull() ?: 0
                cellSignal = "${cellStrength}/31"
            }
            when (tm.dataState) {
                TelephonyManager.DATA_CONNECTED -> cellData = "YES"
                TelephonyManager.DATA_SUSPENDED -> cellData = "SUSP"
                else -> cellData = "NO"
            }
            cellType = when (tm.networkType) {
                TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                TelephonyManager.NETWORK_TYPE_NR -> "5G"
                TelephonyManager.NETWORK_TYPE_HSPRA,
                TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA -> "3G"
                TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
                TelephonyManager.NETWORK_TYPE_EHRPD -> "3G"
                else -> "N/A"
            }
        } catch (e: Exception) {
            cellSignal = "ERR"; cellType = "N/A"; cellData = "NO"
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
            cameraNames = emptyList(); cameraCount = 0
        }
    }

    private fun openCamera(index: Int) {
        closeCamera()
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val ids = cm.cameraIdList
            if (index >= ids.size) return
            val camId = ids[index]

            backgroundThread = HandlerThread("CameraBG").also { it.start() }
            backgroundHandler = Handler(backgroundThread!!.looper)

            val texture = TextureView(this)
            texture.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            val root = window.decorView as? FrameLayout
            val contentRoot = findViewById<View>(android.R.id.content) as? ViewGroup

            texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: android.view.SurfaceTexture, width: Int, height: Int) {
                    st.setDefaultBufferSize(width, height)
                }
                override fun onSurfaceTextureSizeChanged(st: android.view.SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: android.view.SurfaceTexture): Boolean { return true }
                override fun onSurfaceTextureUpdated(st: android.view.SurfaceTexture) {}
            }

            contentRoot?.addView(texture) ?: return
            textureView = texture

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                cm.openCamera(camId, object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        cameraDevice = device
                        val st = texture.surfaceTexture ?: return
                        startPreview(device, st)
                    }
                    override fun onDisconnected(device: CameraDevice) { device.close() }
                    override fun onError(device: CameraDevice, error: Int) { device.close() }
                }, backgroundHandler)
            }
        } catch (e: Exception) { Log.e("DT", "Camera", e) }
    }

    private fun startPreview(device: CameraDevice, st: android.view.SurfaceTexture) {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val camId = device.cameraId
            val chars = cm.getCameraCharacteristics(camId)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
            val sizes = map.getOutputSizes(Surface::class.java)
            val size = sizes.firstOrNull() ?: return

            st.setDefaultBufferSize(size.width, size.height)
            val surface = Surface(st)
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            builder.addTarget(surface)
            device.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        try {
                            builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
                        } catch (e: Exception) { Log.e("DT", "Preview", e) }
                    }
                    override fun onConfigureFailed(session: CameraCaptureSession) {}
                },
                backgroundHandler
            )
        } catch (e: Exception) { Log.e("DT", "Preview", e) }
    }

    fun closeCamera() {
        try { cameraDevice?.close(); cameraDevice = null } catch (e: Exception) {}
        try { backgroundThread?.quitSafely(); backgroundThread = null } catch (e: Exception) {}
        backgroundHandler = null
        try {
            val contentRoot = findViewById<View>(android.R.id.content) as? ViewGroup
            textureView?.let { contentRoot?.removeView(it) }
            textureView = null
        } catch (e: Exception) {}
    }

    fun playSpeaker(top: Boolean) {
        try {
            try { toneGen?.release() } catch (e: Exception) {}
            // Use STREAM_VOICE_CALL for earpiece (top), STREAM_MUSIC for loudspeaker (bottom)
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
                selectedTest = 0
                drawPaths.clear()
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
                    if (location.accuracy < 15f) gpsStatus = "EXCELLENT"
                    else if (location.accuracy < 50f) gpsStatus = "GOOD"
                    else gpsStatus = "POOR"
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

            when (selectedTest) {
                0 -> {
                    val btns = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
                    var y = h * 0.13f
                    val bh = h * 0.058f
                    for (i in btns) {
                        val r = RectF(pad, y, w - pad, y + bh)
                        if (r.contains(e.x, e.y)) {
                            selectedTest = i
                            drawPaths.clear()
                            if (i == 6) startGps()
                            if (i == 7) openCamera(0)
                            if (i == 8) checkCellular()
                            invalidateView()
                            return true
                        }
                        y += bh + h * 0.01f
                    }
                }
                1 -> {
                    when (e.action) {
                        MotionEvent.ACTION_DOWN -> { currentPath = Path().apply { moveTo(e.x, e.y) } }
                        MotionEvent.ACTION_MOVE -> { currentPath?.lineTo(e.x, e.y); invalidateView() }
                        MotionEvent.ACTION_UP -> {
                            currentPath?.let { drawPaths.add(it) }
                            currentPath = null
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
                        val idx = displayColors.indexOf(displayColor)
                        displayColor = displayColors[(idx + 1) % displayColors.size]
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
            }
            return true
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
                canvas.drawText("TAP TO CHANGE | FULL SCREEN", w / 2, h - 40f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = txtColor; textSize = 20f
                        textAlign = Paint.Align.CENTER; alpha = 150
                    })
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
                canvas.drawText("TAP = next cam | BACK = menu", w / 2, h - 45f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE; textSize = w * 0.026f
                        textAlign = Paint.Align.CENTER; setShadowLayer(4f, 1f, 1f, Color.BLACK)
                    })
                return
            }

            canvas.drawColor(Color.parseColor("#0D1117"))
            canvas.drawText("DEVICE TESTER", w / 2, h * 0.05f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = w * 0.048f
                    textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                })

            when (selectedTest) {
                0 -> {
                    var y = h * 0.13f
                    val bh = h * 0.058f
                    val items = listOf(
                        Pair("DRAW / TOUCH TEST", Color.parseColor("#58A6FF")),
                        Pair("SPEAKER (TOP + BOTTOM)", Color.parseColor("#4CAF50")),
                        Pair("WIFI / BT / MAC", Color.parseColor("#FF9800")),
                        Pair("CELLULAR (DATA + SIGNAL)", Color.parseColor("#AB47BC")),
                        Pair("DISPLAY (FULLSCREEN)", Color.parseColor("#E040FB")),
                        Pair("BUTTONS TEST", Color.parseColor("#F44336")),
                        Pair("GPS TEST", Color.parseColor("#00BCD4")),
                        Pair("CAMERA (LIVE)", Color.parseColor("#FF5722"))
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
                    canvas.drawText("Strokes: ${drawPaths.size} | BACK = clear + menu", w / 2, h - 40f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
                }
                2 -> {
                    val active = speakerTop || speakerBottom
                    val sc = if (active) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9")
                    canvas.drawText(
                        if (speakerTop) "EARPIECE PLAYING!" else "TAP LEFT = TOP",
                        w / 4, h * 0.35f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sc; textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText(
                        if (speakerBottom) "SPEAKER PLAYING!" else "TAP RIGHT = BOTTOM",
                        w * 3f / 4, h * 0.55f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sc; textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawLine(w / 2, h * 0.15f, w / 2, h * 0.8f,
                        Paint().apply { color = Color.parseColor("#30363D"); strokeWidth = 1f })
                    canvas.drawText("BACK = menu", w / 2, h - 40f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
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
                    if (wifiHidden) canvas.drawText("(privacy)", w - pad, h * 0.32f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#FF9800"); textSize = w * 0.028f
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
                    canvas.drawText("BACK = menu", w / 2, h - 40f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
                }
                8 -> {
                    val sigColor = when {
                        cellStrength >= 20 -> Color.parseColor("#4CAF50")
                        cellStrength >= 10 -> Color.parseColor("#FF9800")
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
                    // Signal bars
                    val barW = w * 0.06f
                    val barH = h * 0.08f
                    val baseY = h * 0.7f
                    val maxBars = 5
                    val filledBars = (cellStrength.toFloat() / 31f * maxBars).toInt().coerceIn(0, maxBars)
                    for (i in 0 until maxBars) {
                        val barColor = if (i < filledBars) sigColor else Color.parseColor("#30363D")
                        val barH2 = barH * (0.4f + 0.6f * (i + 1) / maxBars.toFloat())
                        canvas.drawRoundRect(
                            w/2 - (maxBars * barW * 1.2f) + i * barW * 1.2f,
                            baseY - barH2,
                            w/2 - (maxBars * barW * 1.2f) + i * barW * 1.2f + barW,
                            baseY,
                            4f, 4f,
                            Paint().apply { color = barColor }
                        )
                    }
                    canvas.drawText("BACK = menu", w / 2, h - 40f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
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
                    canvas.drawText("BACK = menu", w / 2, h - 40f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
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
                    canvas.drawText("Walk outside for best fix", w / 2, h - 40f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.026f
                            textAlign = Paint.Align.CENTER
                        })
                }
            }
        }
    }
}
