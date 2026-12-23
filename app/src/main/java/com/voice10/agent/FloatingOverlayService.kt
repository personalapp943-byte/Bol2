package com.voice10.agent

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class FloatingOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: LinearLayout
    private lateinit var statusView: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isRunningAgent = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createOverlay()
    }

    private fun createOverlay() {
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 180
        }

        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#DD1E1E1E"))
            setPadding(24, 18, 24, 18)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "Voice Access Overlay"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 0, 24, 0)
        }

        val closeBtn = Button(this).apply {
            text = "X"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC3333"))
            setPadding(12, 4, 12, 4)
            setOnClickListener { stopSelf() }
        }

        header.addView(title)
        header.addView(closeBtn)

        val cmdInput = EditText(this).apply {
            hint = "Command likhein..."
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#333333"))
            setPadding(16, 12, 16, 12)
            minWidth = 420
        }

        val sendBtn = Button(this).apply {
            text = "SEND"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#007AFF"))
            setOnClickListener {
                val cmd = cmdInput.text.toString().trim()
                if (cmd.isNotEmpty() && !isRunningAgent) {
                    cmdInput.setText("")
                    runAgentLoop(cmd)
                }
            }
        }

        statusView = TextView(this).apply {
            text = "Ready"
            setTextColor(Color.parseColor("#A5D6A7"))
            textSize = 12f
            setPadding(0, 8, 0, 0)
        }

        overlayView.addView(header)
        overlayView.addView(cmdInput)
        overlayView.addView(sendBtn)
        overlayView.addView(statusView)

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(overlayView, params)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(overlayView, params)
    }

    private fun updateStatus(msg: String) {
        mainHandler.post { statusView.text = msg }
    }

    private fun runAgentLoop(goal: String) {
        val prefs = getSharedPreferences("voice10_prefs", Context.MODE_PRIVATE)
        val apiKey = prefs.getString("gemini_api_key", "") ?: ""
        if (apiKey.isBlank()) {
            updateStatus("Error: API Key save karein!")
            return
        }

        val acc = Voice10AccessibilityService.instance
        if (acc == null) {
            updateStatus("Error: Accessibility ON karein!")
            return
        }

        isRunningAgent = true
        updateStatus("Thinking: $goal")

        thread {
            try {
                val agent = GeminiAgent(apiKey)
                val executor = ActionExecutor(this, acc)
                val history = JSONArray()

                for (stepNum in 1..10) {
                    val screen = acc.readScreenWithCoordinates()
                    val step = agent.decideNextAction(goal, screen, history.toString())

                    if (step.optBoolean("done", false)) {
                        val reply = step.optString("reply", "Kaam poora hua!")
                        updateStatus("AI: $reply")
                        mainHandler.post {
                            Toast.makeText(this, reply, Toast.LENGTH_LONG).show()
                        }
                        break
                    }

                    val action = step.optString("action", "")
                    updateStatus("Step $stepNum: $action")
                    val result = executor.execute(step)

                    history.put(
                        JSONObject()
                            .put("step", stepNum)
                            .put("action", step)
                            .put("result", result)
                    )
                    Thread.sleep(1200)
                }
            } catch (e: Exception) {
                updateStatus("Error: ${e.message}")
            } finally {
                isRunningAgent = false
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::overlayView.isInitialized) {
            windowManager.removeView(overlayView)
        }
    }
}
