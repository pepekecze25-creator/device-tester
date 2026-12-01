package com.pepekece.devicetester

import android.content.Context
import android.graphics.*
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.bluetooth.BluetoothAdapter
import android.telephony.TelephonyManager
import android.os.Bundle
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager

class MainActivity : AppCompatActivity() {

    enum class TestMode { MENU, TOUCH, SPEAKER, WIFI, DISPLAY, BUTTONS, GPS }
    var mode: TestMode = TestMode.MENU
    var displayColor: Int = Color.WHITE
    var touchPoints: MutableList<RectF> = mutableListOf()
    var touchCount: Int = 0
    var buttonEvents: MutableList<String> = mutableListOf()
    var wifiStatus: String = "Checking..."
    var wifiDetail: String = ""
    var wifiMac: String = "--"
    var wifiMacDead: Boolean = false
    var btMac: String = "--"
    var btMacDead: Boolean = false
    var imei: String = "--"
    var speakerPlaying: Boolean = false
    private var toneGen: ToneGenerator? = null

    // GPS
    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null
    private var lastFix: Location? = null
    private var gpsTestStart: Long = 0
    var gpsStatusText: String = "Waiting..."
    var gpsStatusColor: Int = Color.parseColor("#2196F3")
    var gpsLat: String = "--"
    var gpsLon: String = "--"
    var gpsAcc: String = "--"
    var gpsAlt: String = "--"
    var gpsTtff: String = "--"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )
        try {
            val params = window.attributes
            params.screenBrightness = 1f
            window.attributes = params
        } catch (e: Exception) {}
        checkWiFi()
        setContentView(MainView(this))
    }

    private fun checkWiFi() {
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork
            if (net != null) {
                val caps = cm.getNetworkCapabilities(net)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                    wifiStatus = "CONNECTED"
                    val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    val ip = wm.connectionInfo.ipAddress
                    wifiDetail = "IP: ${ip shr 24 & 0xFF}.${ip shr 16 & 0xFF}.${ip shr 8 & 0xFF}.${ip & 0xFF}"
                } else if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) {
                    wifiStatus = "MOBILE DATA"
                    wifiDetail = ""
                } else {
                    wifiStatus = "NO CONNECTION"
                    wifiDetail = ""
                }
            } else {
                wifiStatus = "NO CONNECTION"
                wifiDetail = ""
            }
        } catch (e: Exception) {
            wifiStatus = "ERROR"
        }

        // WiFi MAC
        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mac = wm.connectionInfo.macAddress ?: "00:00:00:00:00:00"
            wifiMac = mac
            wifiMacDead = mac == "00:00:00:00:00:00" || mac == "--"
        } catch (e: Exception) {
            wifiMac = "N/A"
            wifiMacDead = false
        }

        // Bluetooth MAC
        try {
            val bt = BluetoothAdapter.getDefaultAdapter()
            if (bt != null) {
                val mac = bt.address ?: "00:00:00:00:00:00"
                btMac = mac
                btMacDead = mac == "00:00:00:00:00:00"
            } else {
                btMac = "NO BT"
                btMacDead = true
            }
        } catch (e: Exception) {
            btMac = "N/A"
            btMacDead = false
        }

        // IMEI
        try {
            val tm = applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            imei = tm.deviceId ?: "N/A"
        } catch (e: Exception) {
            imei = "N/A"
        }
    }

    private fun startGPS() {
        requestPerm()
        locationManager = getSystemService(LOCATION_SERVICE) as? LocationManager
        gpsTestStart = System.currentTimeMillis()
        lastFix = null
        gpsLat = "--"; gpsLon = "--"; gpsAcc = "--"; gpsAlt = "--"; gpsTtff = "--"
        gpsStatusText = "ACQUIRING..."
        gpsStatusColor = Color.parseColor("#2196F3")

        val listener: LocationListener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                lastFix = location
                gpsLat = "%.5f".format(location.latitude)
                gpsLon = "%.5f".format(location.longitude)
                gpsAcc = "${location.accuracy.toInt()}m"
                gpsAlt = "${location.altitude.toInt()}m"
                val ttff = (System.currentTimeMillis() - gpsTestStart) / 1000
                gpsTtff = "${ttff}s"
                val acc = location.accuracy
                if (acc < 15f) {
                    gpsStatusText = "EXCELLENT"
                    gpsStatusColor = Color.parseColor("#4CAF50")
                } else if (acc < 50f) {
                    gpsStatusText = "WORKING"
                    gpsStatusColor = Color.parseColor("#4CAF50")
                } else {
                    gpsStatusText = "POOR"
                    gpsStatusColor = Color.parseColor("#FF9800")
                }
                (setContentView as? MainView)?.invalidate()
            }
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        locationListener = listener
        try {
            locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, listener, Looper.getMainLooper())
        } catch (e: Exception) {}
    }

    private fun stopGPS() {
        val l = locationListener ?: return
        locationManager?.removeUpdates(l)
    }

    private fun requestPerm() {
        val needed = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION).filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) ActivityCompat.requestPermissions(this, needed.toTypedArray(), 1)
    }

    fun playTestTone() {
        try {
            toneGen?.release()
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_NORMAL
            toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 2000)
            speakerPlaying = true
            (setContentView as? MainView)?.postDelayed({
                toneGen?.stopTone(); toneGen?.release(); toneGen = null; speakerPlaying = false
                (setContentView as? MainView)?.invalidate()
            }, 2000)
        } catch (e: Exception) {}
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (mode == TestMode.BUTTONS) {
            val names = mapOf(
                android.view.KeyEvent.KEYCODE_VOLUME_UP to "VOLUME UP",
                android.view.KeyEvent.KEYCODE_VOLUME_DOWN to "VOLUME DOWN",
                android.view.KeyEvent.KEYCODE_POWER to "POWER",
                android.view.KeyEvent.KEYCODE_DPAD_UP to "D-PAD UP",
                android.view.KeyEvent.KEYCODE_DPAD_DOWN to "D-PAD DOWN",
                android.view.KeyEvent.KEYCODE_DPAD_LEFT to "D-PAD LEFT",
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT to "D-PAD RIGHT"
            )
            buttonEvents.add(0, names[keyCode] ?: "KEY $keyCode")
            if (buttonEvents.size > 8) buttonEvents.removeAt(buttonEvents.size - 1)
            (setContentView as? MainView)?.invalidate()
            return true
        }
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_B || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_START) {
            if (mode == TestMode.GPS) stopGPS()
            if (mode != TestMode.MENU) {
                mode = TestMode.MENU
                (setContentView as? MainView)?.invalidate()
                return true
            }
        }
        if (mode == TestMode.SPEAKER) {
            if (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A || keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER) {
                playTestTone()
                (setContentView as? MainView)?.invalidate()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        try { toneGen?.stopTone(); toneGen?.release(); toneGen = null } catch (e: Exception) {}
        stopGPS()
    }

    private val displayColorList = listOf(Color.WHITE, Color.BLACK, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)

    inner class MainView(ctx: Context) : View(ctx) {
        init { isClickable = true }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (mode == TestMode.TOUCH) {
                if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_POINTER_DOWN) {
                    touchPoints.add(RectF(event.x - 30, event.y - 30, event.x + 30, event.y + 30))
                    touchCount++
                    if (touchPoints.size > 100) touchPoints.removeAt(0)
                    invalidate()
                }
                return true
            }

            if (mode == TestMode.MENU) {
                val w = width.toFloat()
                val h = height.toFloat()
                val pad = w * 0.06f
                val btnH = h * 0.06f
                var y = h * 0.16f
                val gap = h * 0.012f

                val modes = listOf(TestMode.TOUCH, TestMode.SPEAKER, TestMode.WIFI, TestMode.DISPLAY, TestMode.BUTTONS, TestMode.GPS)
                for (m in modes) {
                    val rect = RectF(pad, y, w - pad, y + btnH)
                    if (rect.contains(event.x, event.y)) {
                        if (m == TestMode.TOUCH) { touchPoints = mutableListOf(); touchCount = 0 }
                        if (m == TestMode.BUTTONS) buttonEvents = mutableListOf()
                        if (m == TestMode.DISPLAY) displayColor = Color.WHITE
                        if (m == TestMode.GPS) startGPS()
                        mode = m
                        invalidate()
                        return true
                    }
                    y += btnH + gap
                }
            }

            if (mode == TestMode.DISPLAY) {
                val idx = (displayColorList.indexOf(displayColor) + 1) % displayColorList.size
                displayColor = displayColorList[idx]
                invalidate()
                return true
            }

            if (mode == TestMode.SPEAKER && !speakerPlaying) {
                playTestTone()
                return true
            }

            if (mode == TestMode.WIFI) {
                checkWiFi()
                invalidate()
                return true
            }

            if (mode == TestMode.GPS) {
                startGPS()
                return true
            }

            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = w * 0.06f

            if (mode == TestMode.DISPLAY) {
                canvas.drawColor(displayColor)
                canvas.drawText("TAP TO CHANGE", w * 0.5f, h - 40f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (displayColor in listOf(Color.WHITE, Color.YELLOW, Color.CYAN)) Color.BLACK else Color.WHITE
                        textSize = 20f; textAlign = Paint.Align.CENTER; alpha = 150
                    })
                return
            }

            canvas.drawColor(Color.parseColor("#0D1117"))

            // Title
            canvas.drawText("DEVICE TESTER", w * 0.5f, h * 0.06f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.055f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

            when (mode) {
                TestMode.MENU -> {
                    var y = h * 0.16f
                    val btnH = h * 0.06f
                    val gap = h * 0.012f
                    val items = listOf(
                        "TOUCH TEST" to Color.parseColor("#58A6FF"),
                        "SPEAKER TEST" to Color.parseColor("#4CAF50"),
                        "WIFI TEST" to Color.parseColor("#FF9800"),
                        "DISPLAY TEST" to Color.parseColor("#E040FB"),
                        "BUTTONS TEST" to Color.parseColor("#F44336"),
                        "GPS TEST" to Color.parseColor("#00BCD4")
                    )
                    for ((label, color) in items) {
                        canvas.drawRoundRect(pad, y, w - pad, y + btnH, 12f, 12f, Paint().apply { color = Color.parseColor("#161B22") })
                        canvas.drawRoundRect(pad, y, w - pad, y + btnH, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = color })
                        canvas.drawText(label, w * 0.5f, y + btnH * 0.62f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color; textSize = w * 0.033f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                        y += btnH + gap
                    }
                    val wc = if (wifiStatus == "CONNECTED") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                    canvas.drawText("WiFi: $wifiStatus", w * 0.5f, h * 0.93f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = wc; textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
                    canvas.drawText("Brightness: 100% | Screen: Always On", w * 0.5f, h * 0.96f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.023f; textAlign = Paint.Align.CENTER })
                }

                TestMode.TOUCH -> {
                    canvas.drawText("Tap anywhere - dots show touch points", w * 0.5f, h * 0.12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
                    val grid = Paint().apply { color = Color.parseColor("#1a1a2e"); strokeWidth = 1f; style = Paint.Style.STROKE }
                    val step = w / 8f
                    var gx = 0f; while (gx < w) { canvas.drawLine(gx, 0f, gx, h, grid); gx += step }
                    var gy = 0f; while (gy < h) { canvas.drawLine(0f, gy, w, gy, grid); gy += step }
                    for (rp in touchPoints) {
                        canvas.drawCircle(rp.centerX(), rp.centerY(), 25f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); alpha = 200 })
                        canvas.drawCircle(rp.centerX(), rp.centerY(), 15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                    }
                    canvas.drawText("Touches: $touchCount | BACK = menu", w * 0.5f, h * 0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
                }

                TestMode.SPEAKER -> {
                    canvas.drawText("SPEAKER TEST", w * 0.5f, h * 0.3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4CAF50"); textSize = w * 0.045f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    if (speakerPlaying) {
                        canvas.drawText(">>> BEEPING <<<", w * 0.5f, h * 0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.05f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    } else {
                        canvas.drawText("TAP or press A to play", w * 0.5f, h * 0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.035f; textAlign = Paint.Align.CENTER })
                        canvas.drawText("Hear it? Both speakers?", w * 0.5f, h * 0.55f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
                    }
                    canvas.drawText("BACK = menu", w * 0.5f, h * 0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
                }

                TestMode.WIFI -> {
                    canvas.drawText("CONNECTIVITY TEST", w * 0.5f, h * 0.13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); textSize = w * 0.045f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

                    val wc = if (wifiStatus == "CONNECTED") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                    canvas.drawText("WiFi: $wifiStatus", w * 0.5f, h * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = wc; textSize = w * 0.04f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    if (wifiDetail.isNotEmpty()) canvas.drawText(wifiDetail, w * 0.5f, h * 0.28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.03f; textAlign = Paint.Align.CENTER })

                    // WiFi MAC
                    val macColor = if (wifiMacDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                    canvas.drawText("WiFi MAC: $wifiMac", pad + 10f, h * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = macColor; textSize = w * 0.032f })
                    if (wifiMacDead) canvas.drawText("XX WIFI CHIP DEAD XX", w - pad - 10f, h * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F44336"); textSize = w * 0.032f; textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD })

                    // BT MAC
                    val btColor = if (btMacDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                    canvas.drawText("BT MAC: $btMac", pad + 10f, h * 0.44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = btColor; textSize = w * 0.032f })
                    if (btMacDead) canvas.drawText("XX BT CHIP DEAD XX", w - pad - 10f, h * 0.44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F44336"); textSize = w * 0.032f; textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD })

                    // IMEI
                    canvas.drawText("IMEI: $imei", pad + 10f, h * 0.50f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f })

                    canvas.drawText("Tap to re-check | BACK = menu", w * 0.5f, h * 0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
                }

                TestMode.BUTTONS -> {
                    canvas.drawText("Press any physical button", w * 0.5f, h * 0.13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
                    if (buttonEvents.isEmpty()) {
                        canvas.drawText("Waiting...", w * 0.5f, h * 0.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.04f; textAlign = Paint.Align.CENTER })
                    } else {
                        var by = h * 0.22f
                        for (btn in buttonEvents) {
                            canvas.drawRoundRect(pad, by, w - pad, by + h * 0.055f, 8f, 8f, Paint().apply { color = Color.parseColor("#161B22") })
                            canvas.drawRoundRect(pad, by, w - pad, by + h * 0.055f, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#4CAF50") })
                            canvas.drawText(btn, w * 0.5f, by + h * 0.042f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.035f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                            by += h * 0.065f
                        }
                    }
                    canvas.drawText("BACK = menu", w * 0.5f, h * 0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
                }

                TestMode.GPS -> {
                    // Status circle
                    val cr = w * 0.12f
                    val ccx = w / 2f
                    val ccy = h * 0.25f
                    canvas.drawCircle(ccx, ccy, cr * 1.15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gpsStatusColor; alpha = 30 })
                    canvas.drawCircle(ccx, ccy, cr, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gpsStatusColor; alpha = 50 })
                    canvas.drawCircle(ccx, ccy, cr, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; color = gpsStatusColor })

                    canvas.drawText(gpsStatusText, w * 0.5f, h * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gpsStatusColor; textSize = w * 0.055f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

                    // Data
                    val rowH = h * 0.04f
                    var dy = h * 0.52f
                    for ((l, v) in listOf("Lat" to gpsLat, "Lon" to gpsLon, "Acc" to gpsAcc, "Alt" to gpsAlt, "TTFF" to gpsTtff)) {
                        canvas.drawText(l, pad + 10f, dy + rowH * 0.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f })
                        canvas.drawText(v, w - pad - 10f, dy + rowH * 0.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.032f; textAlign = Paint.Align.RIGHT })
                        dy += rowH
                    }

                    canvas.drawText("Tap to restart | BACK = menu", w * 0.5f, h * 0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
                }

                else -> {}
            }
        }
    }
}
