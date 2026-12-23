package com.voice10.agent

import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("voice10_prefs", Context.MODE_PRIVATE)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 60, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Bol AI Assistant"
            textSize = 20f
            setPadding(0, 0, 0, 24)
        }

        val keyLabel = TextView(this).apply { text = "Gemini API Key:" }
        val keyInput = EditText(this).apply {
            hint = "AIzaSy..."
            setText(prefs.getString("gemini_api_key", ""))
        }

        val btnSaveKey = Button(this).apply {
            text = "Save API Key"
            setOnClickListener {
                val key = keyInput.text.toString().trim()
                prefs.edit().putString("gemini_api_key", key).apply()
                Toast.makeText(this@MainActivity, "API Key Saved!", Toast.LENGTH_SHORT).show()
            }
        }

        val btnAcc = Button(this).apply {
            text = "1. Enable Accessibility Service"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val btnOverlayPerm = Button(this).apply {
            text = "2. Allow Overlay Permission"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
                    Toast.makeText(this@MainActivity, "Microphone permission allow karein, phir Start dabayein.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                } else {
                    Toast.makeText(this@MainActivity, "Overlay permission already ON!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnStartOverlay = Button(this).apply {
            text = "3. START BOL AI ASSISTANT"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Pehle Overlay permission ON karein!", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                startService(Intent(this@MainActivity, FloatingOverlayService::class.java))
                Toast.makeText(this@MainActivity, "Voice10 Overlay Started!", Toast.LENGTH_SHORT).show()
            }
        }

        val btnStopOverlay = Button(this).apply {
            text = "STOP Overlay"
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingOverlayService::class.java))
                Toast.makeText(this@MainActivity, "Overlay Stopped", Toast.LENGTH_SHORT).show()
            }
        }

        layout.addView(title)
        layout.addView(keyLabel)
        layout.addView(keyInput)
        layout.addView(btnSaveKey)
        layout.addView(btnAcc)
        layout.addView(btnOverlayPerm)
        layout.addView(btnStartOverlay)
        layout.addView(btnStopOverlay)

        val btnClearMemory = Button(this).apply {
            text = "Clear AI Task Memory"
            setOnClickListener {
                PersistentMemory(this@MainActivity).clear()
                Toast.makeText(
                    this@MainActivity,
                    "AI task memory cleared",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        layout.addView(btnClearMemory)
        val otaStatus = TextView(this).apply {
            text = "OTA Brain: Checking..."
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }
        layout.addView(otaStatus)
        OtaConfig.refreshAsync()
        otaStatus.postDelayed({
            otaStatus.text = "OTA Brain: v${OtaConfig.version} ✅ (${OtaConfig.geminiModel})"
        }, 2500)
        setContentView(layout)
    }
}
