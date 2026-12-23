package com.voice10.agent

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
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
    private lateinit var contentContainer: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var cmdInput: EditText
    private lateinit var micBtn: Button
    private lateinit var params: WindowManager.LayoutParams
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isRunningAgent = false
    private var isMicOn = false
    private var isMinimized = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        initSpeechRecognizer()
        createOverlay()
    }

    private fun setOverlayFocusable(focusable: Boolean) {
        val flagNotFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (focusable) {
            params.flags = params.flags and flagNotFocusable.inv()
        } else {
            params.flags = params.flags or flagNotFocusable
        }
        try {
            windowManager.updateViewLayout(overlayView, params)
        } catch (_: Exception) {}
    }

    private fun initSpeechRecognizer() {
        mainHandler.post {
            if (SpeechRecognizer.isRecognitionAvailable(this)) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(p: Bundle?) { updateStatus("Listening...") }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() { updateStatus("Processing voice...") }
                        override fun onError(error: Int) {
                            isMicOn = false
                            micBtn.text = "MIC OFF"
                            micBtn.setBackgroundColor(Color.parseColor("#555555"))
                            updateStatus("Mic ready (err $error)")
                        }
                        override fun onResults(results: Bundle?) {
                            val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
                            isMicOn = false
                            micBtn.text = "MIC OFF"
                            micBtn.setBackgroundColor(Color.parseColor("#555555"))
                            if (spoken.isNotEmpty()) {
                                cmdInput.setText(spoken)
                                if (!isRunningAgent) runAgentLoop(spoken)
                            }
                        }
                        override fun onPartialResults(p: Bundle?) {}
                        override fun onEvent(eventType: Int, p: Bundle?) {}
                    })
                }
            }
        }
    }

    private fun toggleMic() {
        setOverlayFocusable(false)
        if (isMicOn) {
            speechRecognizer?.stopListening()
            isMicOn = false
            micBtn.text = "MIC OFF"
            micBtn.setBackgroundColor(Color.parseColor("#555555"))
            updateStatus("Mic OFF")
        } else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            }
            isMicOn = true
            micBtn.text = "MIC ON"
            micBtn.setBackgroundColor(Color.parseColor("#2E7D32"))
            speechRecognizer?.startListening(intent)
        }
    }

    private fun createOverlay() {
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            440,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 140
        }

        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E61A1A1A"))
            setPadding(12, 8, 12, 8)
        }

        // Top Bar (Compact Draggable + Minimize + Close)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 4)
        }

        val title = TextView(this).apply {
            text = "Voice10"
            setTextColor(Color.WHITE)
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val minBtn = Button(this).apply {
            text = "—"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#444444"))
            textSize = 10f
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(54, 46).apply { rightMargin = 6 }
            setOnClickListener {
                setOverlayFocusable(false)
                isMinimized = !isMinimized
                contentContainer.visibility = if (isMinimized) View.GONE else View.VISIBLE
            }
        }

        val closeBtn = Button(this).apply {
            text = "X"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC3333"))
            textSize = 10f
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(54, 46)
            setOnClickListener { stopSelf() }
        }

        header.addView(title)
        header.addView(minBtn)
        header.addView(closeBtn)

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Compact Command Input (Focus only when tapped)
        cmdInput = EditText(this).apply {
            hint = "Command likhein..."
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2E2E2E"))
            textSize = 11f
            setPadding(10, 6, 10, 6)
            isSingleLine = true
            setOnTouchListener { v, _ ->
                setOverlayFocusable(true)
                v.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                false
            }
        }

        // Compact Button Row: SEND + MIC OFF/ON
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 6, 0, 0)
        }

        val sendBtn = Button(this).apply {
            text = "SEND"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#007AFF"))
            textSize = 10f
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, 56, 1f).apply { rightMargin = 6 }
            setOnClickListener {
                val cmd = cmdInput.text.toString().trim()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(cmdInput.windowToken, 0)
                setOverlayFocusable(false)
                if (cmd.isNotEmpty() && !isRunningAgent) {
                    cmdInput.setText("")
                    runAgentLoop(cmd)
                }
            }
        }

        micBtn = Button(this).apply {
            text = "MIC OFF"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#555555"))
            textSize = 10f
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, 56, 1f)
            setOnClickListener { toggleMic() }
        }

        btnRow.addView(sendBtn)
        btnRow.addView(micBtn)

        // Bottom Row: 3-Line Status + Resize Handle ◢
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, 4, 0, 0)
        }

        statusView = TextView(this).apply {
            text = "Ready"
            setTextColor(Color.parseColor("#A5D6A7"))
            textSize = 10f
            maxLines = 3
            minLines = 3
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val resizeHandle = TextView(this).apply {
            text = "◢"
            setTextColor(Color.LTGRAY)
            textSize = 13f
            setPadding(8, 0, 0, 0)
        }

        footer.addView(statusView)
        footer.addView(resizeHandle)

        contentContainer.addView(cmdInput)
        contentContainer.addView(btnRow)
        contentContainer.addView(footer)

        overlayView.addView(header)
        overlayView.addView(contentContainer)

        // Drag to Move (Header)
        var initialX = 0; var initialY = 0
        var initialTouchX = 0f; var initialTouchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    setOverlayFocusable(false)
                    initialX = params.x; initialY = params.y
                    initialTouchX = event.rawX; initialTouchY = event.rawY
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

        // Drag corner to Resize (◢)
        var startW = 440; var startRx = 0f
        resizeHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startW = if (params.width > 0) params.width else overlayView.width
                    startRx = event.rawX
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.width = (startW + (event.rawX - startRx).toInt()).coerceIn(320, 960)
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
        speechRecognizer?.destroy()
        if (::overlayView.isInitialized) {
            windowManager.removeView(overlayView)
        }
    }
}
