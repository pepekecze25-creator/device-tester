package com.pepekece.devicetester

import android.Manifest
import android.content.Context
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
import android.os.Bundle
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.ScrollView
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
    private var cameraNames: List<String> = emptyList()
    private var selectedCam = 0
    private var touchPoints = mutableListOf<RectF>()
    private var displayColor = Color.WHITE
    private var lastButtons = "--"
    private var gpsStatus = "Acquiring..."
    private var gpsAccuracy = "--"
    private var gpsLat = "--"
    private var gpsLon = "--"
    private var viewRef: View? = null

    private val displayColors = listOf(
        Color.WHITE, Color.BLACK, Color.RED, Color.GREEN,
        Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        try {
            val p = window.attributes
            p.screenBrightness = 1f
            window.attributes = p
        } catch (e: Exception) {}

        requestPerm()
        checkWiFi()
        listCameras()

        val sv = ScrollView(this)
        val tv = TestView(this)
        sv.addView(tv)
        setContentView(sv)
        viewRef = tv
    }

    private fun invalidateView() {
        viewRef?.postInvalidate()
    }

    private fun requestPerm() {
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
    }

    private fun checkWiFi() {
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork
            if (net != null) {
                val caps = cm.getNetworkCapabilities(net)
                wifiConn = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) "YES" else "NO"
            }
        } catch (e: Exception) { wifiConn = "ERR" }

        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mac = wm.connectionInfo.macAddress
            if (mac != null && mac != "02:00:00:00:00:00") {
                wifiMac = mac
                wifiDead = false
            } else {
                wifiMac = "UNAVAILABLE"
                wifiDead = true
            }
        } catch (e: Exception) {
            wifiMac = "ERROR"
            wifiDead = false
        }

        try {
            val bt = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            if (bt != null && bt.isEnabled) {
                btMac = bt.address
                btDead = btMac == "00:00:00:00:00:00"
            } else {
                btMac = "DISABLED"
                btDead = true
            }
        } catch (e: Exception) {
            btMac = "N/A"
            btDead = false
        }
    }

    private fun listCameras() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            val ids = cm.cameraIdList
            cameraNames = ids.map { id ->
                val info = cm.getCameraCharacteristics(id)
                val facing = info.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING)
                when (facing) {
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
                    else -> "REAR"
                }
            }
        } catch (e: Exception) {
            cameraNames = emptyList()
        }
    }

    fun playSpeaker(top: Boolean) {
        try {
            toneGen?.release()
            val stream = if (top) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
            toneGen = ToneGenerator(stream, 100)
            toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 1500)
            if (top) speakerTop = true else speakerBottom = true
            viewRef?.postDelayed({
                try {
                    toneGen?.stopTone()
                    toneGen?.release()
                    toneGen = null
                } catch (e: Exception) {}
                speakerTop = false
                speakerBottom = false
                invalidateView()
            }, 1500)
            invalidateView()
        } catch (e: Exception) {
            invalidateView()
        }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            if (selectedTest != 0) {
                selectedTest = 0
                touchPoints.clear()
                invalidateView()
                return true
            }
        }
        lastButtons = "Key: $keyCode"
        invalidateView()
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        try {
            toneGen?.stopTone()
            toneGen?.release()
        } catch (e: Exception) {}
        toneGen = null
    }

    private fun startGps() {
        gpsStatus = "Acquiring..."
        invalidateView()
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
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

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val w = width.toFloat()
            val h = height.toFloat()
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
                            touchPoints.clear()
                            if (i == 6) startGps()
                            invalidateView()
                            return true
                        }
                        y += bh + h * 0.012f
                    }
                }
                1 -> {
                    if (e.action == MotionEvent.ACTION_DOWN) {
                        touchPoints.add(RectF(e.x - 30f, e.y - 30f, e.x + 30f, e.y + 30f))
                        invalidateView()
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
                        displayColor = displayColors[(displayColors.indexOf(displayColor) + 1) % displayColors.size]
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
                        invalidateView()
                    }
                    return true
                }
            }
            return true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = w * 0.05f

            if (selectedTest == 4) {
                canvas.drawColor(displayColor)
                canvas.drawText("TAP TO CHANGE COLOR", w / 2, h - 50f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (displayColor in listOf(Color.WHITE, Color.YELLOW, Color.CYAN))
                            Color.BLACK else Color.WHITE
                        textSize = 22f
                        textAlign = Paint.Align.CENTER
                        alpha = 180
                    })
                return
            }

            if (selectedTest == 7) {
                canvas.drawColor(Color.BLACK)
                val name = cameraNames.getOrElse(selectedCam) { "Camera $selectedCam" }
                canvas.drawText("CAMERA TEST", w / 2, h * 0.1f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE; textSize = w * 0.04f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                    })
                canvas.drawText(name, w / 2, h * 0.5f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#58A6FF"); textSize = w * 0.045f
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                    })
                canvas.drawText("${selectedCam + 1}/${cameraNames.size} cameras", w / 2, h * 0.6f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#8B949E"); textSize = w * 0.03f
                        textAlign = Paint.Align.CENTER
                    })
                canvas.drawText("TAP = next camera | BACK = menu", w / 2, h - 50f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                        textAlign = Paint.Align.CENTER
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
                        "TOUCH TEST" to Color.parseColor("#58A6FF"),
                        "SPEAKER (TOP + BOTTOM)" to Color.parseColor("#4CAF50"),
                        "WIFI / BT / MAC" to Color.parseColor("#FF9800"),
                        "DISPLAY (DEAD PIXELS)" to Color.parseColor("#E040FB"),
                        "BUTTONS TEST" to Color.parseColor("#F44336"),
                        "GPS TEST" to Color.parseColor("#00BCD4"),
                        "CAMERA (ALL LENSES)" to Color.parseColor("#FF5722")
                    )
                    for ((label, color) in items) {
                        canvas.drawRoundRect(pad, y, w - pad, y + bh, 12f, 12f,
                            Paint().apply { color = Color.parseColor("#161B22") })
                        canvas.drawRoundRect(pad, y, w - pad, y + bh, 12f, 12f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE; strokeWidth = 2f; color = color
                            })
                        canvas.drawText(label, w / 2, y + bh * 0.65f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = color; textSize = w * 0.033f
                                textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                            })
                        y += bh + h * 0.012f
                    }
                }
                1 -> {
                    canvas.drawText("Tap anywhere - dots show touch points", w / 2, h * 0.15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                    for (p in touchPoints) {
                        canvas.drawCircle(p.centerX(), p.centerY(), 30f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); alpha = 180 })
                        canvas.drawCircle(p.centerX(), p.centerY(), 18f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                    }
                    canvas.drawText("Points: ${touchPoints.size}  |  BACK = menu", w / 2, h - 50f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                }
                2 -> {
                    val sc = if (speakerTop || speakerBottom) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9")
                    canvas.drawText(
                        if (speakerTop) "TOP SPEAKER PLAYING!" else "TAP LEFT = TOP SPEAKER",
                        w / 4, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = sc; textSize = w * 0.035f
                            textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                        })
                    canvas.drawText(
                        if (speakerBottom) "BOTTOM SPEAKER PLAYING!" else "TAP RIGHT = BOTTOM SPEAKER",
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
                    canvas.drawText("Press physical buttons to see them here:", w / 2, h * 0.2f,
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
                    canvas.drawText("Walk outside for best fix | BACK=menu", w / 2, h - 50f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#8B949E"); textSize = w * 0.028f
                            textAlign = Paint.Align.CENTER
                        })
                }
            }
        }
    }
}
