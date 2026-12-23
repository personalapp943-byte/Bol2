package com.voice10.agent

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OtaConfig {
    private const val CONFIG_URL = "https://raw.githubusercontent.com/personalapp943-byte/Voice10/main/config.json"

    @Volatile var version: Int = 1
    @Volatile var geminiModel: String = "gemini-3.5-flash-lite"
    @Volatile var maxSteps: Int = 12
    @Volatile var stepDelayMs: Long = 1200L
    @Volatile var systemRules: String =
        "1. Verify from the screen that the user's ACTUAL goal is completed before returning done:true. " +
        "2. Never repeat the exact same (x,y) if the screen didn't change; try click(text), scroll, or back. " +
        "3. Understand casual Hindi/Hinglish naturally."

    fun refreshAsync() {
        Thread {
            try {
                val conn = URL(CONFIG_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(text)
                    version = json.optInt("version", version)
                    geminiModel = json.optString("gemini_model", geminiModel)
                    maxSteps = json.optInt("max_steps", maxSteps)
                    stepDelayMs = json.optLong("step_delay_ms", stepDelayMs)
                    systemRules = json.optString("system_rules", systemRules)
                }
                conn.disconnect()
            } catch (_: Exception) { }
        }.start()
    }
}
