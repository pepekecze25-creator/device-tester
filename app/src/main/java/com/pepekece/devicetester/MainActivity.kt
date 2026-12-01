package com.pepekece.devicetester

import android.content.Context
import android.graphics.*
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Vibrator
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    enum class TestMode { MENU, TOUCH, SPEAKER, WIFI, DISPLAY, BUTTONS }
    var mode: TestMode = TestMode.MENU
    var displayColor: Int = Color.WHITE
    var touchPoints: MutableList<RectF> = mutableListOf()
    var touchCount: Int = 0
    var buttonEvents: MutableList<String> = mutableListOf()
    var wifiStatus: String = "Checking..."
    var wifiDetail: String = ""
    var speakerPlaying: Boolean = false
    private var toneGen: ToneGenerator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Set max brightness
        try {
            val uri = Settings.System_URI("screen_brightness")
        } catch (e: Exception) {}
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )
        // Set brightness to max
        setBrightness(255)

        // WiFi check
        checkWiFi()

        setContentView(MainView(this))
    }

    private fun setBrightness(value: Int) {
        try {
            val contentResolver = contentResolver
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
            val params = window.attributes
            params.screenBrightness = 1f
            window.attributes = params
        } catch (e: Exception) {}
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
                    wifiDetail = "No WiFi - using mobile"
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
    }

    fun playTestTone() {
        try {
            toneGen?.release()
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_NORMAL
            am.isMusicActive
            toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 2000)
            speakerPlaying = true
            // Stop after 2s
            (setContentView as? MainView)?.postDelayed({
                toneGen?.stopTone()
                toneGen?.release()
                toneGen = null
                speakerPlaying = false
                (setContentView as? MainView)?.invalidate()
            }, 2000)
        } catch (e: Exception) {}
    }

    fun stopTone() {
        try {
            toneGen?.stopTone()
            toneGen?.release()
            toneGen = null
            speakerPlaying = false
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
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT to "D-PAD RIGHT",
                android.view.KeyEvent.KEYCODE_CAMERA to "CAMERA/SHUTTER",
                android.view.KeyEvent.KEYCODE_HEADSETHOOK to "HEADSET"
            )
            val name = names[keyCode] ?: "KEY $keyCode"
            buttonEvents.add(0, name)
            if (buttonEvents.size > 8) buttonEvents.removeAt(buttonEvents.size - 1)
            (setContentView as? MainView)?.invalidate()
            return true
        }
        // Navigation in other modes
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_B || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_START) {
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
        stopTone()
    }

    // ─── VIEW ───
    inner class MainView(ctx: Context) : View(ctx) {

        init { isClickable = true }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val w = width.toFloat()
            val h = height.toFloat()

            if (mode == TestMode.TOUCH) {
                if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_POINTER_DOWN) {
                    val idx = if (event.action == MotionEvent.ACTION_POINTER_DOWN) event.actionIndex else 0
                    val x = if (idx == 0) event.x else event.getX(idx)
                    val y = if (idx == 0) event.y else event.getY(idx)
                    touchPoints.add(RectF(x - 30, y - 30, x + 30, y + 30))
                    touchCount++
                    if (touchPoints.size > 100) touchPoints.removeAt(0)
                    invalidate()
                }
                return true
            }

            // MENU mode - handle taps
            if (mode == TestMode.MENU) {
                val pad = w * 0.06f
                val btnW = w - 2 * pad
                val btnH = h * 0.07f
                var y = h * 0.18f
                val gap = h * 0.015f

                val buttons = listOf(
                    "TOUCH TEST" to TestMode.TOUCH,
                    "SPEAKER TEST" to TestMode.SPEAKER,
                    "WIFI TEST" to TestMode.WIFI,
                    "DISPLAY TEST" to TestMode.DISPLAY,
                    "BUTTONS TEST" to TestMode.BUTTONS
                )

                for ((label, targetMode) in buttons) {
                    val rect = RectF(pad, y, pad + btnW, y + btnH)
                    if (rect.contains(event.x, event.y)) {
                        if (targetMode == TestMode.TOUCH) touchPoints = mutableListOf(); touchCount = 0
                        if (targetMode == TestMode.BUTTONS) buttonEvents = mutableListOf()
                        if (targetMode == TestMode.DISPLAY) displayColor = Color.WHITE
                        mode = targetMode
                        invalidate()
                        return true
                    }
                    y += btnH + gap
                }
            }

            // DISPLAY mode - tap to change color
            if (mode == TestMode.DISPLAY) {
                val colors = listOf(Color.WHITE, Color.BLACK, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)
                val idx = (displayColors.indexOf(displayColor) + 1) % colors.size
                displayColor = colors[idx]
                invalidate()
                return true
            }

            // SPEAKER mode - tap to play
            if (mode == TestMode.SPEAKER && !speakerPlaying) {
                playTestTone()
                return true
            }

            return super.onTouchEvent(event)
        }

        private var displayColors = listOf(Color.WHITE, Color.BLACK, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = w * 0.06f

            when (mode) {
                TestMode.DISPLAY -> {
                    canvas.drawColor(displayColor)
                    // Small hint in corner
                    canvas.drawText("TAP TO CHANGE COLOR", w * 0.5f, h - 40f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (displayColor == Color.WHITE || displayColor == Color.YELLOW || displayColor == Color.CYAN) Color.BLACK else Color.WHITE
                            textSize = 20f; textAlign = Paint.Align.CENTER; alpha = 150
                        })
                }
                else -> {
                    canvas.drawColor(Color.parseColor("#0D1117"))
                    drawMenuOrTest(canvas, w, h, pad)
                }
            }
        }

        private fun drawMenuOrTest(canvas: Canvas, w: Float, h: Float, pad: Float) {
            // Title
            canvas.drawText("DEVICE TESTER", w * 0.5f, h * 0.08f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.06f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

            if (mode == TestMode.MENU) {
                var y = h * 0.18f
                val btnH = h * 0.07f
                val gap = h * 0.015f
                val btnW = w - 2 * pad

                val buttons = listOf(
                    "TOUCH TEST - tap screen grid" to Color.parseColor("#58A6FF"),
                    "SPEAKER TEST - play beep" to Color.parseColor("#4CAF50"),
                    "WIFI TEST - connectivity" to Color.parseColor("#FF9800"),
                    "DISPLAY TEST - colors" to Color.parseColor("#E040FB"),
                    "BUTTONS TEST - press keys" to Color.parseColor("#F44336")
                )

                for ((label, color) in buttons) {
                    canvas.drawRoundRect(pad, y, pad + btnW, y + btnH, 12f, 12f,
                        Paint().apply { color = Color.parseColor("#161B22") })
                    canvas.drawRoundRect(pad, y, pad + btnW, y + btnH, 12f, 12f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = color })
                    canvas.drawText(label, w * 0.5f, y + btnH * 0.62f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color; textSize = w * 0.035f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    y += btnH + gap
                }

                // WiFi status at bottom
                val wifiColor = if (wifiStatus == "CONNECTED") Color.parseColor("#4CAF50") else if (wifiStatus == "MOBILE DATA") Color.parseColor("#FF9800") else Color.parseColor("#F44336")
                canvas.drawText("WIFI: $wifiStatus ${wifiDetail}", w * 0.5f, h * 0.92f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = wifiColor; textSize = w * 0.03f; textAlign = Paint.Align.CENTER })

                canvas.drawText("BACK/START = menu | Brightness: 100%", w * 0.5f, h * 0.96f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.025f; textAlign = Paint.Align.CENTER })

            } else if (mode == TestMode.TOUCH) {
                canvas.drawText("TOUCH TEST", w * 0.5f, h * 0.05f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); textSize = w * 0.045f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                canvas.drawText("Tap anywhere on screen - dots appear where you touch", w * 0.5f, h * 0.1f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })

                // Grid background
                val gridPaint = Paint().apply { color = Color.parseColor("#1a1a2e"); strokeWidth = 1f; style = Paint.Style.STROKE }
                val step = w / 8f
                var gx = 0f
                while (gx < w) { canvas.drawLine(gx, 0f, gx, h, gridPaint); gx += step }
                var gy = 0f
                while (gy < h) { canvas.drawLine(0f, gy, w, gy, gridPaint); gy += step }

                // Touch points
                for (rp in touchPoints) {
                    canvas.drawCircle(rp.centerX(), rp.centerY(), 25f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#58A6FF"); alpha = 200 })
                    canvas.drawCircle(rp.centerX(), rp.centerY(), 15f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFFFF") })
                }

                canvas.drawText("Touches: $touchCount | BACK = menu", w * 0.5f, h * 0.95f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })

            } else if (mode == TestMode.SPEAKER) {
                canvas.drawText("SPEAKER TEST", w * 0.5f, h * 0.3f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4CAF50"); textSize = w * 0.045f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

                if (speakerPlaying) {
                    canvas.drawText(">>> PLAYING BEEP <<<", w * 0.5f, h * 0.45f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.05f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                    // Visual bars
                    val barW = w * 0.03f
                    val barGap = w * 0.02f
                    var bx = w * 0.3f
                    for (i in 0..10) {
                        val barH = (h * 0.02f) * (1 + (i % 3))
                        canvas.drawRect(bx, h * 0.55f - barH / 2, bx + barW, h * 0.55f + barH / 2,
                            Paint().apply { color = Color.parseColor("#4CAF50"); alpha = 150 + (i * 10) })
                        bx += barW + barGap
                    }
                } else {
                    canvas.drawText("TAP SCREEN or press A to play beep", w * 0.5f, h * 0.45f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.035f; textAlign = Paint.Align.CENTER })
                    canvas.drawText("Can you hear it? Try both speakers.", w * 0.5f, h * 0.55f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
                }

                canvas.drawText("BACK = menu", w * 0.5f, h * 0.95f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })

            } else if (mode == TestMode.WIFI) {
                canvas.drawText("WIFI TEST", w * 0.5f, h * 0.15f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9800"); textSize = w * 0.045f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

                val wifiColor = if (wifiStatus == "CONNECTED") Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
                canvas.drawText(wifiStatus, w * 0.5f, h * 0.35f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = wifiColor; textSize = w * 0.06f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

                if (wifiDetail.isNotEmpty()) {
                    canvas.drawText(wifiDetail, w * 0.5f, h * 0.45f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.035f; textAlign = Paint.Align.CENTER })
                }

                canvas.drawText("Tap to re-check", w * 0.5f, h * 0.6f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })
                canvas.drawText("BACK = menu", w * 0.5f, h * 0.95f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
            } else if (mode == TestMode.BUTTONS) {
                canvas.drawText("BUTTONS TEST", w * 0.5f, h * 0.08f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F44336"); textSize = w * 0.045f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                canvas.drawText("Press any physical button", w * 0.5f, h * 0.14f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.03f; textAlign = Paint.Align.CENTER })

                if (buttonEvents.isEmpty()) {
                    canvas.drawText("Waiting for button press...", w * 0.5f, h * 0.4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9D1D9"); textSize = w * 0.04f; textAlign = Paint.Align.CENTER })
                } else {
                    var by = h * 0.25f
                    for (btn in buttonEvents) {
                        canvas.drawRoundRect(pad, by, w - pad, by + h * 0.06f, 8f, 8f,
                            Paint().apply { color = Color.parseColor("#161B22") })
                        canvas.drawRoundRect(pad, by, w - pad, by + h * 0.06f, 8f, 8f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#4CAF50") })
                        canvas.drawText(btn, w * 0.5f, by + h * 0.045f,
                            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = w * 0.035f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })
                        by += h * 0.07f
                    }
                }

                canvas.drawText("BACK = menu", w * 0.5f, h * 0.95f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#8B949E"); textSize = w * 0.028f; textAlign = Paint.Align.CENTER })
            }
        }
    }
}
