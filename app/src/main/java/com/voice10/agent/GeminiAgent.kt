package com.voice10.agent

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GeminiAgent(private val apiKey: String) {

    fun decideNextAction(
        goal: String,
        screenText: String,
        historyJson: String,
        memoryContext: String = ""
    ): JSONObject {
        val model = OtaConfig.geminiModel.ifBlank { "gemini-3.5-flash-lite" }
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")

        val prompt = """
            You are Voice10, an ALL-IN-ONE Android Phone Voice Agent.
            Complete the user's goal step-by-step using the available actions.
            ${if (OtaConfig.systemRules.isNotBlank()) "\nOTA BRAIN RULES (Follow strictly):\n${OtaConfig.systemRules}\n" else ""}

            IMPORTANT COORDINATE RULE:
            The screen items below include their exact [x,y] center coordinates in the format:
            Label [x,y] | Label2 [x,y]
            When clicking a button, icon, or item visible on screen, PREFER using {"action":"tap","x":123,"y":456} with those exact [x,y] coordinates!

            Available actions (return STRICT JSON ONLY, no markdown, no extra text):
            - {"action": "tap", "x": "215", "y": "1440"}
            - {"action": "click", "text": "Search"}
            - {"action": "doubleclick", "text": "Photo"}
            - {"action": "longclick", "text": "Message"}
            - {"action": "swipe", "x1": "360", "y1": "1200", "x2": "360", "y2": "400", "ms": "350"}
            - {"action": "scroll", "dir": "down"}
            - {"action": "open", "app": "YouTube"}
            - {"action": "numbers"}
            - {"action": "clicknum", "n": "3"}
            - {"action": "grid", "cell": "5"}
            - {"action": "type", "text": "Hello"}
            - {"action": "sys", "name": "back"}
            - {"action": "sys", "name": "home"}
            - {"action": "sys", "name": "recents"}
            - {"action": "sys", "name": "notifications"}
            - {"action": "torch", "on": "1"}
            - {"action": "volume", "dir": "up"}
            - {"action": "ringer", "mode": "vibrate"}
            - {"action": "battery"}
            - {"action": "info"}
            - {"action": "youtube", "q": "Aaj Tak Live"}
            - {"action": "whatsapp", "num": "9876543210", "text": "Hello"}
            - {"action": "sms", "num": "9876543210", "text": "Hello"}
            - {"action": "call", "num": "9876543210"}
            - {"action": "map", "q": "Bhopal"}
            - {"action": "google", "q": "Weather today"}
            - {"action": "url", "link": "https://google.com"}
            - {"action": "camera"}
            - {"action": "gallery"}
            - {"action": "alarm", "h": "7", "m": "30", "label": "Wake up"}
            - {"action": "timer", "sec": "60"}
            - {"action": "calendar", "title": "Meeting"}
            - {"action": "settings", "page": "wifi"}
            - {"action": "clip", "text": "Hello"}
            - {"action": "speak", "text": "Namaste"}
            - {"action": "toast", "msg": "Done"}
            - {"action": "wait", "ms": "1200"}
            - {"done": true, "reply": "Short Hinglish summary of what was completed"}

            LONG-TERM TASK MEMORY:
            $memoryContext

            YOUTUBE PLAYBACK RULES:
            - If the user says play, chalao, lagao, or सुनाओ, search YouTube first.
            - After results appear, inspect the new screen and tap the first relevant video or song.
            - Searching is NOT playing. Never say done merely because results appeared.
            - Verify that the selected video/song has opened or playback has started.
            - If a result is unsuitable, choose another relevant visible result.

            VOICE ACCESS STYLE CONTROL:
            - Understand Hindi, Hinglish and natural conversational commands.
            - For commands like show numbers, use the numbers action.
            - For commands like click number 3, use clicknum with n=3.
            - Use screen labels with click before guessing coordinates.
            - Use tap coordinates only when the screen provides coordinates.
            - Understand back, home, recents, notifications and quick settings.
            - For scrolling, use the scroll action in the requested direction.
            - Never claim a phone action succeeded without checking the screen.

            ERROR RECOVERY RULES:
            - Inspect the latest screen after every action.
            - If an action fails, do not blindly repeat it.
            - Try a different safe method based on the visible screen.
            - Remember previous task context when it is relevant.
            - Never claim success unless the screen supports it.
            - Ask for confirmation before sending important messages,
              deleting important data, or making payments.

            Current User Goal: $goal
            Current Screen: ${screenText.take(3000)}
            Previous Steps Taken: $historyJson

            Decide the SINGLE best next action. Return ONLY valid JSON.
        """.trimIndent()

        val body = JSONObject().put(
            "contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            )
        )

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey.trim())
            doOutput = true
            connectTimeout = 15000
            readTimeout = 20000
        }

        OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val response = stream.bufferedReader().readText()
        if (code !in 200..299) {
            return JSONObject().put("done", true).put("error", true).put("reply", "HTTP $code: ${response.take(180)}")
        }

        val rawText = JSONObject(response)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
            .getJSONObject(0).getString("text").trim()

        val start = rawText.indexOf('{')
        val end = rawText.lastIndexOf('}')
        return if (start != -1 && end > start) {
            JSONObject(rawText.substring(start, end + 1))
        } else {
            JSONObject().put("done", true).put("reply", rawText.take(200))
        }
    }
}
