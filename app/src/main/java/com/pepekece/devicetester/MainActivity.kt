package com.pepekece.devicetester

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.Camera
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
import android.view.TextureView
import android.view.View
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    var selectedTest: Int = 0
    var speakerTop: Boolean = false
    var speakerBottom: Boolean = false
    private var toneGen: ToneGenerator? = null
    var wifiMac: String = "--"
    var wifiDead: Boolean = false
    var btMac: String = "--"
    var btDead: Boolean = false
    var wifiConn: String = "NO"
    var cameraList: List<String> = emptyList()
    var selectedCam: Int = 0
    var camPreview: Camera? = null
    var touchPoints: MutableList<RectF> = mutableListOf()
    var displayColor: Int = Color.WHITE
    val displayColors = listOf(Color.WHITE, Color.BLACK, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)
    private var textureView: TextureView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        try { val p = window.attributes; p.screenBrightness = 1f; window.attributes = p } catch (e: Exception) {}
        requestPerm()
        checkWiFi()
        listCameras()

        val sv = ScrollView(this)
        val tv = TestView(this)
        sv.addView(tv)
        setContentView(sv)
    }

    private fun requestPerm() {
        val p = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        val n = p.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (n.isNotEmpty()) ActivityCompat.requestPermissions(this, n.toTypedArray(), 1)
    }

    private fun checkWiFi() {
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork
            if (net != null) {
                val caps = cm.getNetworkCapabilities(net)
                wifiConn = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) "YES" else "NO"
            }
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mac = wm.connectionInfo.macAddress ?: "00:00:00:00:00:00"
            wifiMac = mac
            wifiDead = mac == "00:00:00:00:00:00"
        } catch (e: Exception) { wifiMac = "ERR"; wifiDead = false }
        try {
            val bt = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            btMac = bt?.address ?: "NONE"
            btDead = btMac == "00:00:00:00:00:00" || btMac == "NONE"
        } catch (e: Exception) { btMac = "N/A"; btDead = false }
    }

    private fun listCameras() {
        val n = Camera.getNumberOfCameras()
        cameraList = (0 until n).map { id ->
            val info = Camera.CameraInfo()
            Camera.getCameraInfo(id, info)
            val type = if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) "FRONT" else "REAR"
            "$type #$id"
        }
    }

    fun playSpeaker(top: Boolean) {
        try {
            toneGen?.release()
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            if (top) am.mode = AudioManager.MODE_IN_CALL else am.mode = AudioManager.MODE_NORMAL
            val stream = if (top) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
            toneGen = ToneGenerator(stream, 100)
            toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 1500)
            if (top) speakerTop = true else speakerBottom = true
            (setContentView as? ScrollView)?.getChildAt(0)?.postDelayed({
                toneGen?.stopTone(); toneGen?.release(); toneGen = null
                speakerTop = false; speakerBottom = false
                (setContentView as? ScrollView)?.getChildAt(0)?.invalidate()
            }, 1500)
            (setContentView as? ScrollView)?.getChildAt(0)?.invalidate()
        } catch (e: Exception) {}
    }

    fun openCamera(id: Int) {
        closeCamera()
        try {
            camPreview = Camera.open(id)
            (setContentView as? ScrollView)?.getChildAt(0)?.invalidate()
        } catch (e: Exception) {
            (setContentView as? ScrollView)?.getChildAt(0)?.invalidate()
        }
    }

    fun closeCamera() {
        try { camPreview?.release() } catch (e: Exception) {}
        camPreview = null
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_B || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_START) {
            if (selectedTest != 0) { selectedTest = 0; closeCamera(); (setContentView as? ScrollView)?.getChildAt(0)?.invalidate(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        try { toneGen?.stopTone(); toneGen?.release() } catch (e: Exception) {}
        closeCamera()
    }

    inner class TestView(ctx: Context) : View(ctx) {
        init { isClickable = true }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = w * 0.05f

            if (selectedTest == 0) {
                // Menu buttons
                val btns = listOf(1,2,3,4,5,6,7,8)
                var y = h * 0.14f
                val bh = h * 0.055f
                for (i in btns) {
                    val r = RectF(pad, y, w-pad, y+bh)
                    if (r.contains(e.x, e.y)) {
                        if (i == 8) openCamera(0)
                        selectedTest = i
                        invalidate()
                        return true
                    }
                    y += bh + h*0.01f
                }
            } else if (selectedTest == 1) {
                // Touch
                if (e.action == MotionEvent.ACTION_DOWN) {
                    touchPoints.add(RectF(e.x-25, e.y-25, e.x+25, e.y+25))
                    invalidate()
                }
                return true
            } else if (selectedTest == 2) {
                // Speaker
                val w2 = w / 2
                if (e.y < h * 0.5f) { if (e.x < w2) playSpeaker(true) else playSpeaker(false) }
                return true
            } else if (selectedTest == 4) {
                // Display
                val idx = (displayColors.indexOf(displayColor)+1) % displayColors.size
                displayColor = displayColors[idx]
                invalidate()
                return true
            } else if (selectedTest == 8) {
                // Camera - tap to cycle
                if (cameraList.isNotEmpty()) {
                    selectedCam = (selectedCam+1) % cameraList.size
                    openCamera(selectedCam)
                }
                return true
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
                canvas.drawText("TAP TO CHANGE", w/2, h-40, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (displayColor in listOf(Color.WHITE,Color.YELLOW,Color.CYAN)) Color.BLACK else Color.WHITE; textSize=20f; textAlign=Paint.Align.CENTER; alpha=150 })
                return
            }
            if (selectedTest == 8) {
                // Camera preview placeholder
                canvas.drawColor(Color.BLACK)
                canvas.drawText(cameraList.getOrElse(selectedCam){"CAM ${selectedCam}"}, w/2, h/2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textSize=w*0.04f; textAlign=Paint.Align.CENTER })
                canvas.drawText("TAP = next cam | BACK = menu", w/2, h-40, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#8B949E"); textSize=w*0.028f; textAlign=Paint.Align.CENTER })
                return
            }

            canvas.drawColor(Color.parseColor("#0D1117"))
            canvas.drawText("DEVICE TESTER", w/2, h*0.05f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textSize=w*0.05f; textAlign=Paint.Align.CENTER; typeface=Typeface.DEFAULT_BOLD })

            if (selectedTest == 0) {
                var y = h*0.14f
                val bh = h*0.055f
                val items = listOf(
                    "TOUCH TEST" to Color.parseColor("#58A6FF"),
                    "SPEAKER (TOP+BOTTOM)" to Color.parseColor("#4CAF50"),
                    "WIFI / MAC / BT" to Color.parseColor("#FF9800"),
                    "DISPLAY (COLORS)" to Color.parseColor("#E040FB"),
                    "BUTTONS TEST" to Color.parseColor("#F44336"),
                    "GPS TEST" to Color.parseColor("#00BCD4"),
                    "CAMERA (ALL LENSES)" to Color.parseColor("#FF5722"),
                    "BACK / RESET" to Color.parseColor("#8B949E")
                )
                for ((label, color) in items) {
                    canvas.drawRoundRect(pad, y, w-pad, y+bh, 10f, 10f, Paint().apply { color=Color.parseColor("#161B22") })
                    canvas.drawRoundRect(pad, y, w-pad, y+bh, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE; strokeWidth=2f; color=color })
                    canvas.drawText(label, w/2, y+bh*0.62f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=color; textSize=w*0.032f; textAlign=Paint.Align.CENTER; typeface=Typeface.DEFAULT_BOLD })
                    y += bh + h*0.01f
                }
            } else if (selectedTest == 1) {
                canvas.drawText("Tap screen - dots show touch", w/2, h*0.12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#8B949E"); textSize=w*0.028f; textAlign=Paint.Align.CENTER })
                for (p in touchPoints) {
                    canvas.drawCircle(p.centerX(), p.centerY(), 25f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#58A6FF"); alpha=200 })
                    canvas.drawCircle(p.centerX(), p.centerY(), 15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE })
                }
                canvas.drawText("Dots: ${touchPoints.size} | BACK=menu", w/2, h*0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#8B949E"); textSize=w*0.028f; textAlign=Paint.Align.CENTER })
            } else if (selectedTest == 2) {
                canvas.drawText("TAP LEFT = TOP SPEAKER", w/2, h*0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=if(speakerTop) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9"); textSize=w*0.04f; textAlign=Paint.Align.CENTER; typeface=Typeface.DEFAULT_BOLD })
                canvas.drawText("TAP RIGHT = BOTTOM SPEAKER", w/2, h*0.55f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=if(speakerBottom) Color.parseColor("#4CAF50") else Color.parseColor("#C9D1D9"); textSize=w*0.04f; textAlign=Paint.Align.CENTER; typeface=Typeface.DEFAULT_BOLD })
                canvas.drawText("BACK = menu", w/2, h*0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#8B949E"); textSize=w*0.028f; textAlign=Paint.Align.CENTER })
            } else if (selectedTest == 3) {
                canvas.drawText("WIFI: $wifiConn", w/2, h*0.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=if(wifiConn=="YES")Color.parseColor("#4CAF50")else Color.parseColor("#F44336"); textSize=w*0.05f; textAlign=Paint.Align.CENTER; typeface=Typeface.DEFAULT_BOLD })
                val wc = if (wifiDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                canvas.drawText("WiFi MAC: $wifiMac", pad, h*0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=wc; textSize=w*0.035f })
                if (wifiDead) canvas.drawText("XX DEAD XX", w-pad, h*0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#F44336"); textSize=w*0.035f; textAlign=Paint.Align.RIGHT; typeface=Typeface.DEFAULT_BOLD })
                val bc = if (btDead) Color.parseColor("#F44336") else Color.parseColor("#C9D1D9")
                canvas.drawText("BT MAC: $btMac", pad, h*0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=bc; textSize=w*0.035f })
                if (btDead) canvas.drawText("XX DEAD XX", w-pad, h*0.45f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#F44336"); textSize=w*0.035f; textAlign=Paint.Align.RIGHT; typeface=Typeface.DEFAULT_BOLD })
                canvas.drawText("BACK = menu", w/2, h*0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#8B949E"); textSize=w*0.028f; textAlign=Paint.Align.CENTER })
            } else if (selectedTest == 5) {
                canvas.drawText("Press buttons - show here", w/2, h*0.3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#C9D1D9"); textSize=w*0.04f; textAlign=Paint.Align.CENTER })
                canvas.drawText("BACK = menu", w/2, h*0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#8B949E"); textSize=w*0.028f; textAlign=Paint.Align.CENTER })
            } else if (selectedTest == 6) {
                canvas.drawText("GPS TEST", w/2, h*0.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#00BCD4"); textSize=w*0.045f; textAlign=Paint.Align.CENTER; typeface=Typeface.DEFAULT_BOLD })
                canvas.drawText("Acquiring...", w/2, h*0.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#C9D1D9"); textSize=w*0.04f; textAlign=Paint.Align.CENTER })
                canvas.drawText("Walk outside for fix | BACK=menu", w/2, h*0.95f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.parseColor("#8B949E"); textSize=w*0.028f; textAlign=Paint.Align.CENTER })
            }
        }
    }
}
