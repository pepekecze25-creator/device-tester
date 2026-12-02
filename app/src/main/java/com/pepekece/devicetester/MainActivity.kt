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
import android.media.ImageReader
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceTexture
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
        } catch (e: Exception) { Log.w("DT", "UI", e) }
        try {
            val p = window.attributes
            p.screenBrightness = 1f
            window.attributes = p
        } catch (e: Exception) {}

        requestPerm()
        checkWiFi()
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
                wifiMac = mac; wifiDead = false
            } else { wifiMac = "UNAVAILABLE"; wifiDead = true }
        } catch (e: Exception) { wifiMac = "ERROR"; wifiDead = false }

        try {
            val bt = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            if (bt != null && bt.isEnabled) {
                btMac = bt.address ?: "N/A"
                btDead = btMac == "00:00:00:00:00:00"
            } else { btMac = "DISABLED"; btDead = true }
        } catch (e: Exception) { btMac = "N/A"; btDead = false }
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
            val root = findViewById<FrameLayout>(android.R.id.content)

            texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    st.setDefaultBufferSize(width, height)
                    startPreview(camId, st)
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { return true }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
            root.addView(texture)
            textureView = texture

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                cm.openCamera(camId, object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        cameraDevice = device
                        val st = texture.surfaceTexture
                        if (st != null) startPreview(camId, st)
                    }
                    override fun onDisconnected(device: CameraDevice) { device.close() }
                    override fun onError(device: CameraDevice, error: Int) { device.close() }
                }, backgroundHandler)
            }
        } catch (e: Exception) { Log.e("DT", "Camera open", e) }
    }

    private fun startPreview(camId: String, st: SurfaceTexture) {
        try {
            val device = cameraDevice ?: return
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val chars = cm.getCameraCharacteristics(camId)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
            val sizes = map.getOutputSizes(Surface::class.java)
            val size = sizes.firstOrNull() ?: return

            st.setDefaultBufferSize(size.width, size.height)
            val surface = Surface(st)
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            builder.addTarget(surface)
            val sessionBuilder = device.createCaptureSession(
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
        try {
            cameraDevice?.close()
            cameraDevice = null
        } catch (e: Exception) {}
        try {
            backgroundThread?.quitSafely()
            backgroundThread = null
        } catch (e: Exception) {}
        backgroundHandler = null
        try {
            val root = findViewById<FrameLayout>(android.R.id.content)
            textureView?.let { root.removeView(it) }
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
                    val btns = intArrayOf(1, 2, 3, 4, 5, 6, 7)
                    var y = h * 0.14f
                    val bh = h * 0.065f
                    for (i in btns) {
                        val r = RectF(pad, y, w - pad, y + bh)
                        if (r.contains(e.x, e.y)) {
                            selectedTest = i
                            drawPaths.clear()
                            if (i == 6) startGps()
                            if (i == 7) openCamera(0)
                            invalidateView()
                            return true
                        }
                        y += bh + h * 0.012f
                    }
                }
                1 -> {
                    // DRAWING MODE
                    when (e.action) {
                        MotionEvent.ACTION_DOWN -> {
                            currentPath = Path().apply { moveTo(e.x, e.y) }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            currentPath?.lineTo(e.x, e.y)
                            invalidateView()
                        }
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
                canvas.drawText("TAP TO CHANGE COLOR", w / 2, h - 50f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = txtColor; textSize = 22f
                        textAlign = Paint.Align.CENTER; alpha = 180
                    })
                return
            }

            if (selectedTest == 7) {
                // Camera is shown via TextureView overlay
                // Just draw label on top
                val name = if (selectedCam < cameraNames.size) cameraNames[selectedCam] else "Camera $selectedCam"
                canvas.drawColor(Color.TRANSPARENT)
                canvas.drawText("CAM: $name  (${selectedCam + 1}/$cameraCount)", w / 2, 50f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE; textSize = w * 0.035f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        setShadowLayer(4f, 1f, 1f, Color.BLACK)
                    })
                canvas.drawText("TAP = next | BACK = menu", w / 2, h - 50f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE; textSize = w * 0.028f
                        textAlign = Paint.Align.CENTER; setShadowLayer(4f, 1f, 1f, Color.BLACK)
                    })
                return
            }

            canvas.drawColor(Color.parseColor("#0D1117"))
            canvas.drawText("DEVICE TESTER", w / 2, h * 0.055f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = w * 0.05f
                    textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                })

            when (selectedTest) {
                0 -> {
                    var y = h * 0.14f
                    val bh = h * 0.065f
                    val items = listOf(
                        Pair("DRAW / TOUCH TEST", Color.parseColor("#58A6FF")),
                        Pair("SPEAKER (TOP + BOTTOM)", Color.parseColor("#4CAF50")),
                        Pair("WIFI / BT / MAC", Color.parseColor("#FF9800")),
                        Pair("DISPLAY (DEAD PIXELS)", Color.parseColor("#E040FB")),
                        Pair("BUTTONS TEST", Color.parseColor("#F44336")),
                        Pair("GPS TEST", Color.parseColor("#00BCD4")),
                        Pair("CAMERA (LIVE PREVIEW)", Color.parseColor("#FF5722"))
                    )
                    for ((label, btnColor) in items) {
                        canvas.drawRoundRect(pad, y, w - pad, y + bh, 12f, 12f,
                            Paint().apply { color = Color.parseColor("#161B22") })
                        canvas.drawRoundRect(pad, y, w - pad, y + bh, 12f, 12f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE; strokeWidth = 2f; color = btnColor
                            })
                        canvas.drawText(label, w / 2, y + bh * 0.65f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = btnColor; textSize = w * 0.033f
                                textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                            })
                        y += bh + h * 0.012f
                    }
                }
                1 -> {
                    canvas.drawText("Draw with your finger!", w / 2, h * 0.08f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE; strokeWidth = 8f
                        color = Color.parseColor("#58A6FF"); strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    for (p in drawPaths) canvas.drawPath(p, paint)
                    currentPath?.let { canvas.drawPath(it, paint) }
                    if (drawPaths.isEmpty() && currentPath == null) {
                        canvas.drawText("Lines: 0  |  BACK = clear + menu", w / 2, h - 50f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                                textAlign = Paint.Align.CENTER
                            })
                    } else {
                        canvas.drawText("Lines: ${drawPaths.size}  |  BACK = clear + menu", w / 2, h - 50f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                                textAlign = Paint.Align.CENTER
                            })
                    }
                }
                2 -> {
                    val active = speakerTop || speakerBottom
                    val sc = if (active) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9")
                    canvas.drawText(
                        if (speakerTop) "TOP PLAYING!" else "TAP LEFT",
                        w / 4, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sc; textSize = w * 0.035f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText(
                        if (speakerBottom) "BOTTOM PLAYING!" else "TAP RIGHT",
                        w * 3f / 4, h * 0.6f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sc; textSize = w * 0.035f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawLine(w / 2, h * 0.2f, w / 2, h * 0.8f,
                        Paint().apply { color = Color.parseColor("#30363D"); strokeWidth = 1f })
                    canvas.drawText("BACK = menu", w / 2, h - 50f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                }
                3 -> {
                    val wc = if (wifiConn == "YES") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                    canvas.drawText("WIFI: $wifiConn", w / 2, h * 0.2f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = wc; textSize = w * 0.05f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    val mc = if (wifiDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                    canvas.drawText("WiFi MAC: $wifiMac", pad, h * 0.35f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mc; textSize = w * 0.032f })
                    if (wifiDead) canvas.drawText("DEAD", w - pad, h * 0.35f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#F44336"); textSize = w * 0.04f
                            textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD
                        })
                    val bc = if (btDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                    canvas.drawText("BT MAC: $btMac", pad, h * 0.48f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bc; textSize = w * 0.032f })
                    if (btDead) canvas.drawText("DEAD", w - pad, h * 0.48f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#F44336"); textSize = w * 0.04f
                            textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("BACK = menu", w / 2, h - 50f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                }
                5 -> {
                    canvas.drawText("Press buttons to see them:", w / 2, h * 0.2f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER
                        })
                    canvas.drawText(lastButtons, w / 2, h * 0.5f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#58A6FF"); textSize = w * 0.04f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("BACK = menu", w / 2, h - 50f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                }
                6 -> {
                    canvas.drawText("GPS TEST", w / 2, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#00BCD4"); textSize = w * 0.045f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText(gpsStatus, w / 2, h * 0.35f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#4CAF50"); textSize = w * 0.04f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText("Accuracy: $gpsAccuracy", w / 2, h * 0.5f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER
                        })
                    canvas.drawText("Lat: $gpsLat  Lon: $gpsLon", w / 2, h * 0.6f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#C9D1D9"); textSize = w * 0.032f
                            textAlign = Paint.Align.CENTER
                        })
                    canvas.drawText("Walk outside for best fix", w / 2, h - 50f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                }
            }
        }
    }
}
