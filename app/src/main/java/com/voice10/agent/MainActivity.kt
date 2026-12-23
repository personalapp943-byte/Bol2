package com.voice10.agent

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val bg = Color.rgb(12, 17, 32)
    private val card = Color.rgb(25, 34, 55)
    private val blue = Color.rgb(66, 133, 244)
    private val green = Color.rgb(35, 190, 135)
    private lateinit var status: TextView

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun text(value: String, size: Float, color: Int): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
        }
    }

    private fun button(label: String, color: Int, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(color, 14)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { action() }
        }
    }

    private fun section(label: String): TextView {
        return text(label, 17f, Color.WHITE).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(18), 0, dp(9))
        }
    }

    private fun addCard(parent: LinearLayout, child: View) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card)
            setPadding(dp(16), dp(15), dp(16), dp(15))
            addView(child)
        }
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
    }

    private fun startAssistant() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            status.text = "Microphone permission allow karein, phir Start dabayein."
            return
        }

        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            status.text = "Pehle Overlay permission ON karein."
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ))
            return
        }

        val serviceIntent = Intent(this, FloatingOverlayService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent)
        else startService(serviceIntent)

        status.text = "Bol Assistant start ho raha hai..."
        Toast.makeText(this, "Bol Assistant Started", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("voice10_prefs", Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(30))
        }
        scroll.addView(content)
        root.addView(scroll)

        content.addView(text("BOL", 34f, Color.WHITE).apply {
            typeface = Typeface.DEFAULT_BOLD
        })
        content.addView(text("YOUR AI PHONE ASSISTANT  •  VERSION 7.0", 11f,
            Color.rgb(145, 170, 210)).apply {
            setPadding(0, dp(3), 0, dp(20))
        })

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(34, 65, 115), 22)
            setPadding(dp(18), dp(24), dp(18), dp(24))
        }
        hero.addView(text("◉", 42f, Color.WHITE).apply { gravity = Gravity.CENTER })
        hero.addView(text("Hello, I'm Bol", 23f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
        })
        hero.addView(text("Speak naturally. I'll try to complete your task.",
            13f, Color.rgb(220, 230, 250)).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, dp(14))
        })
        hero.addView(button("▶   START ASSISTANT", green) { startAssistant() })
        content.addView(hero)

        status = text("Status: Assistant stopped", 13f, Color.rgb(150, 220, 180))
        status.setPadding(dp(3), dp(15), dp(3), dp(10))
        content.addView(status)

        content.addView(section("SETUP"))
        val setup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        setup.addView(button("1. Enable Accessibility Service", blue) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        setup.addView(button("2. Allow Floating Window", blue) {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this@MainActivity)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")))
            } else Toast.makeText(this@MainActivity, "Overlay already allowed", Toast.LENGTH_SHORT).show()
        })
        setup.addView(button("STOP ASSISTANT", Color.rgb(170, 55, 65)) {
            stopService(Intent(this, FloatingOverlayService::class.java))
            status.text = "Status: Assistant stopped"
        })
        addCard(content, setup)

        content.addView(section("GEMINI AI"))
        val keyInput = EditText(this).apply {
            hint = "Paste Gemini API Key"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 14f
            setSingleLine(true)
            setText(prefs.getString("gemini_api_key", ""))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(42, 51, 72), 12)
        }
        val keyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(keyInput)
            addView(button("SAVE API KEY", blue) {
                val key = keyInput.text.toString().trim()
                if (key.isNotEmpty()) {
                    prefs.edit().putString("gemini_api_key", key).apply()
                    Toast.makeText(this@MainActivity, "API Key Saved", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this@MainActivity, "API Key enter karein", Toast.LENGTH_SHORT).show()
            })
        }
        addCard(content, keyBox)

        content.addView(section("ASSISTANT CAPABILITIES"))
        val features = text(
            "🎙 Hindi, English & Hinglish voice commands\n\n" +
            "📱 Open apps, tap, scroll, type and navigate\n\n" +
            "🧠 Gemini AI multi-step task execution\n\n" +
            "▶ YouTube search and screen-based actions\n\n" +
            "🔦 Torch, volume, alarm, timer and settings\n\n" +
            "🗂 Task memory and error recovery\n\n" +
            "🪟 Floating assistant and Termux Bridge",
            14f, Color.rgb(220, 228, 242)
        )
        addCard(content, features)

        content.addView(section("MAINTENANCE"))
        content.addView(button("CLEAR AI TASK MEMORY", Color.rgb(90, 95, 115)) {
            PersistentMemory(this).clear()
            Toast.makeText(this, "Task memory cleared", Toast.LENGTH_SHORT).show()
        })
        content.addView(button("CHECK OTA CONFIG", Color.rgb(55, 110, 155)) {
            OtaConfig.refreshAsync()
            status.text = "OTA config refresh requested"
        })
        content.addView(text("Bol AI Assistant • 7.0", 11f,
            Color.GRAY).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(25), 0, dp(8))
        })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized && Build.VERSION.SDK_INT >= 23) {
            status.text = if (Settings.canDrawOverlays(this))
                "Status: Overlay permission available"
            else "Status: Overlay permission required"
        }
    }
}
