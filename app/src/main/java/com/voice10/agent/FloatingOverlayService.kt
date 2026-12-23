package com.voice10.agent

import android.app.Service
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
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
    private lateinit var params: WindowManager.LayoutParams
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isRunningAgent = false
    private var isContinuousMic = true
    private var isAwakeForCommand = false
    private var isMinimized = false
    private var bridgeServer: Voice10BridgeServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startBolForegroundNotification() {
        val channelId = "bol_voice_assistant"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Bol Voice Assistant",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Bol AI Assistant is running")
            .setContentText("Voice control is active")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                1001,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(1001, notification)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startBolForegroundNotification()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        initSpeechRecognizer()
        createOverlay()
        bridgeServer = Voice10BridgeServer(this) { on ->
            mainHandler.post {
                isContinuousMic = on
                if (!on) {
                    speechRecognizer?.stopListening()
                    updateStatus("Mic Paused (Termux)")
                } else {
                    updateStatus("Say 'Hello'...")
                    restartListeningDelayed(500L)
                }
            }
        }.also { it.start() }
        restartListeningDelayed(800L)
    }

    private fun setOverlayFocusable(focusable: Boolean) {
        val flagNotFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        params.flags = if (focusable) {
            params.flags and flagNotFocusable.inv()
        } else {
            params.flags or flagNotFocusable
        }
        try { windowManager.updateViewLayout(overlayView, params) } catch (_: Exception) {}
    }

    private fun setOverlayVisible(visible: Boolean) {
        mainHandler.post {
            overlayView.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    private fun restartListeningDelayed(delayMs: Long = 600L) {
        if (!isContinuousMic || isRunningAgent) return
        mainHandler.postDelayed({
            if (isContinuousMic && !isRunningAgent) startListeningOnce()
        }, delayMs)
    }

    private fun startListeningOnce() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            }
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            restartListeningDelayed(1000L)
        }
    }

    private fun initSpeechRecognizer() {
        mainHandler.post {
            if (SpeechRecognizer.isRecognitionAvailable(this)) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(p: Bundle?) {
                            if (isAwakeForCommand) updateStatus("Command bolein...")
                            else updateStatus("Say 'Hello'...")
                        }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}
                        override fun onError(error: Int) {
                            if (isContinuousMic && !isRunningAgent) {
                                restartListeningDelayed(700L)
                            }
                        }
                        override fun onResults(results: Bundle?) {
                            val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()?.trim() ?: ""
                            if (spoken.isEmpty()) {
                                restartListeningDelayed(500L)
                                return
                            }
                            val lower = spoken.lowercase()
                            val hasWake = listOf(
                                "hello", "helo", "हेलो", "हैलो",
                                "jarvis", "जार्विस", "suno", "सुनो",
                                "bhai", "भाई", "dost", "दोस्त"
                            ).any { lower.contains(it) }

                            if (!isAwakeForCommand) {
                                if (hasWake) {
                                    val afterWake = spoken
                                        .replace(Regex("(?i)(hello|helo|हेलो|हैलो|jarvis|जार्विस|suno|सुनो|bhai|भाई|dost|दोस्त)"), "")
                                        .trim()
                                    if (afterWake.length >= 2) {
                                        cmdInput.setText(afterWake)
                                        runAgentLoop(afterWake)
                                    } else {
                                        isAwakeForCommand = true
                                        updateStatus("Haan bolein...")
                                        restartListeningDelayed(350L)
                                    }
                                } else {
                                    restartListeningDelayed(400L)
                                }
                            } else {
                                isAwakeForCommand = false
                                cmdInput.setText(spoken)
                                runAgentLoop(spoken)
                            }
                        }
                        override fun onPartialResults(p: Bundle?) {}
                        override fun onEvent(eventType: Int, p: Bundle?) {}
                    })
                }
            }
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
            420,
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

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 4)
        }

        val title = TextView(this).apply {
            text = "Voice10 (Port 8080)"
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

        cmdInput = EditText(this).apply {
            hint = "Command likhein ya 'Hello' bolein..."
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

        val sendBtn = Button(this).apply {
            text = "SEND"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#007AFF"))
            textSize = 10f
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 54).apply {
                topMargin = 6
            }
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

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, 4, 0, 0)
        }

        statusView = TextView(this).apply {
            text = "Say 'Hello'..."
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
        contentContainer.addView(sendBtn)
        contentContainer.addView(footer)

        overlayView.addView(header)
        overlayView.addView(contentContainer)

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

        var startW = 420; var startRx = 0f
        resizeHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startW = if (params.width > 0) params.width else overlayView.width
                    startRx = event.rawX
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.width = (startW + (event.rawX - startRx).toInt()).coerceIn(300, 960)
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
        mainHandler.post { speechRecognizer?.stopListening() }
        setOverlayVisible(false)

        thread {
            var finalReply = "Kaam poora hua!"
            var taskCompleted = false
            val memory = PersistentMemory(this)
            memory.startTask(goal)

            try {
                val agent = GeminiAgent(apiKey)
                val memoryContext = memory.buildContext(goal)
                val executor = ActionExecutor(this, acc)
                val history = JSONArray()

                for (stepNum in 1..OtaConfig.maxSteps) {
                    val screen = acc.readScreenWithCoordinates()
                    val step = agent.decideNextAction(goal, screen, history.toString(), memoryContext)

                    if (step.optBoolean("done", false)) {
                        finalReply = step.optString("reply", "Kaam poora hua!")
                        taskCompleted = !step.optBoolean("error", false)
                        break
                    }

                    val result = executor.execute(step)
                    history.put(
                        JSONObject()
                            .put("step", stepNum)
                            .put("action", step)
                            .put("result", result)
                    )
                    Thread.sleep(1100)
                }
            } catch (e: Exception) {
                finalReply = "Error: ${e.message}"
            } finally {
                memory.finishTask(goal, finalReply, taskCompleted)
                isRunningAgent = false
                setOverlayVisible(true)
                updateStatus("AI: $finalReply")
                mainHandler.post {
                    Toast.makeText(this, finalReply, Toast.LENGTH_SHORT).show()
                }
                restartListeningDelayed(900L)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isContinuousMic = false
        bridgeServer?.stop()
        speechRecognizer?.destroy()
        if (::overlayView.isInitialized) {
            windowManager.removeView(overlayView)
        }
    }
}
