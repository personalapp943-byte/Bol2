package com.voice10.agent

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.io.IOException

class GeminiAgent(private val apiKey: String) {

    private val allowedActions = setOf(
        "tap", "click", "doubleclick", "longclick",
        "swipe", "scroll", "open", "numbers",
        "clicknum", "grid", "type", "sys",
        "torch", "volume", "ringer", "battery",
        "info", "youtube", "whatsapp", "sms",
        "call", "map", "google", "url",
        "camera", "gallery", "alarm", "timer",
        "calendar", "settings", "clip",
        "speak", "toast", "wait"
    )

    fun decideNextAction(
        goal: String,
        screenText: String,
        historyJson: String,
        memoryContext: String = ""
    ): JSONObject {

        if (apiKey.isBlank()) {
            return failure("Gemini API key missing.")
        }

        val model = OtaConfig.geminiModel.ifBlank {
            "gemini-3.5-flash-lite"
        }

        val url = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        )

        val prompt = """
You are BOL, an advanced Android AI phone assistant.

Your job is to complete the user's task using the available Android actions.

LANGUAGE:
- Understand Hindi, English and Hinglish.
- Think carefully before choosing an action.
- Reply briefly in natural Hindi/Hinglish.

IMPORTANT:
- Return exactly ONE valid JSON object.
- Never return Markdown or explanations outside JSON.
- Never invent screen elements.
- Use exact visible coordinates when tapping.
- Inspect the latest screen after every action.
- Never claim that an action succeeded merely because it was attempted.
- If the screen does not prove success, continue checking.
- Do not repeat a failed action blindly.
- Use a different safe method when an action fails.
- If the task is genuinely complete, return done=true.
- If the task is blocked, explain the actual problem instead of claiming success.
- Do not claim YouTube playback started just because search results opened.
- Opening WhatsApp or SMS is not the same as sending a message.
- Never send important messages, delete important data, or make payments without user confirmation.

AVAILABLE ACTIONS:

{"action":"tap","x":215,"y":500}
{"action":"click","text":"Search"}
{"action":"doubleclick","text":"Photo"}
{"action":"longclick","text":"Message"}
{"action":"swipe","x1":360,"y1":1200,"x2":360,"y2":400,"ms":350}
{"action":"scroll","dir":"down"}
{"action":"open","app":"YouTube"}
{"action":"numbers"}
{"action":"clicknum","n":3}
{"action":"grid","cell":5}
{"action":"type","text":"Hello"}
{"action":"sys","name":"back"}
{"action":"sys","name":"home"}
{"action":"sys","name":"recents"}
{"action":"sys","name":"notifications"}
{"action":"torch","on":"1"}
{"action":"volume","dir":"up"}
{"action":"ringer","mode":"vibrate"}
{"action":"battery"}
{"action":"info"}
{"action":"youtube","q":"Aaj Tak Live"}
{"action":"whatsapp","num":"9876543210","text":"Hello"}
{"action":"sms","num":"9876543210","text":"Hello"}
{"action":"call","num":"9876543210"}
{"action":"map","q":"Bhopal"}
{"action":"google","q":"Weather today"}
{"action":"url","link":"https://google.com"}
{"action":"camera"}
{"action":"gallery"}
{"action":"alarm","h":7,"m":30,"label":"Wake up"}
{"action":"timer","sec":60}
{"action":"calendar","title":"Meeting"}
{"action":"settings","page":"wifi"}
{"action":"clip","text":"Hello"}
{"action":"speak","text":"Namaste"}
{"action":"toast","msg":"Done"}
{"action":"wait","ms":1200}

COMPLETION FORMAT:
{"done":true,"reply":"Task completed, with evidence."}

If more work is needed:
{"action":"tap","x":200,"y":400}

If the task cannot be completed:
{"done":true,"reply":"Explain the real problem honestly.","failed":true}

COORDINATE RULE:
The screen contains items in this format:
Label [x,y] | Label2 [x,y]
Prefer exact coordinates for visible buttons.

MEMORY:
$memoryContext

OTA RULES:
${OtaConfig.systemRules}

USER GOAL:
$goal

CURRENT SCREEN:
${screenText.take(4500)}

PREVIOUS ACTION HISTORY:
${historyJson.take(5000)}

Choose the single best next action now.
Return ONLY valid JSON.
        """.trimIndent()

        val body = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put("text", prompt)
                        )
                    )
                )
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.2)
                    .put("responseMimeType", "application/json")
            )

        var lastError = "Unknown Gemini error"

        repeat(2) { attempt ->

            var conn: HttpURLConnection? = null

            try {
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", apiKey.trim())
                    doOutput = true
                    connectTimeout = 15000
                    readTimeout = 25000
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(body.toString())
                }

                val code = conn.responseCode

                val stream = if (code in 200..299) {
                    conn.inputStream
                } else {
                    conn.errorStream
                }

                val response = stream?.bufferedReader()?.use {
                    it.readText()
                } ?: ""

                if (code !in 200..299) {
                    lastError = "Gemini HTTP $code: ${response.take(250)}"

                    if (code != 429 && code < 500) {
                        return failure(lastError)
                    }

                    if (attempt == 0) {
                        Thread.sleep(1000)
                        return@repeat
                    }

                    return failure(lastError)
                }

                val root = JSONObject(response)

                val candidates = root.optJSONArray("candidates")
                    ?: return failure("Gemini returned no candidates.")

                if (candidates.length() == 0) {
                    return failure("Gemini returned an empty response.")
                }

                val parts = candidates
                    .optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return failure("Gemini response format invalid.")

                val textBuilder = StringBuilder()

                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i)
                    if (part != null) {
                        textBuilder.append(
                            part.optString("text", "")
                        )
                    }
                }

                val rawText = textBuilder.toString().trim()

                if (rawText.isBlank()) {
                    return failure("Gemini returned empty text.")
                }

                val parsed = extractJson(rawText)
                    ?: return failure(
                        "Gemini returned invalid JSON: ${rawText.take(150)}"
                    )

                return validateAction(parsed)

            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName

                if (attempt == 0) {
                    try {
                        Thread.sleep(1000)
                    } catch (_: Exception) {
                    }
                }

            } finally {
                conn?.disconnect()
            }
        }

        return failure("Gemini connection failed: $lastError")
    }

    private fun extractJson(raw: String): JSONObject? {

        val start = raw.indexOf('{')
        if (start < 0) return null

        var depth = 0
        var inString = false
        var escaped = false

        for (i in start until raw.length) {
            val c = raw[i]

            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
                continue
            }

            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return try {
                            JSONObject(raw.substring(start, i + 1))
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }
        }

        return null
    }

    private fun validateAction(result: JSONObject): JSONObject {

        if (result.optBoolean("done", false)) {
            val reply = result.optString("reply", "").trim()

            if (reply.isBlank()) {
                return failure("Gemini returned an empty completion message.")
            }

            return JSONObject()
                .put("done", true)
                .put("reply", reply.take(500))
                .put("failed", result.optBoolean("failed", false))
        }

        val action = result.optString("action", "").lowercase()

        if (action !in allowedActions) {
            return failure("Gemini selected an unsupported action: $action")
        }

        if (action == "tap" &&
            (!result.has("x") || !result.has("y"))) {
            return failure("Tap action has missing coordinates.")
        }

        if (action == "type" &&
            !result.has("text")) {
            return failure("Type action has no text.")
        }

        if (action == "click" &&
            result.optString("text", "").isBlank()) {
            return failure("Click action has no target.")
        }

        if (action == "open" &&
            result.optString("app", "").isBlank()) {
            return failure("Open action has no app name.")
        }

        return result
    }

    private fun failure(message: String): JSONObject {
        return JSONObject()
            .put("done", true)
            .put("failed", true)
            .put("reply", message.take(400))
    }
}
