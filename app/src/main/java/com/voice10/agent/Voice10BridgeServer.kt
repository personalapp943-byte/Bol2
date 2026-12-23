package com.voice10.agent

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import kotlin.concurrent.thread

class Voice10BridgeServer(
    private val ctx: Context,
    private val onMicToggle: ((Boolean) -> Unit)? = null
) {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null

    fun start() {
        if (running) return
        running = true
        thread {
            try {
                serverSocket = ServerSocket(8080, 50, InetAddress.getByName("127.0.0.1"))
                while (running) {
                    val socket = serverSocket?.accept() ?: break
                    thread {
                        try {
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), "UTF-8"))
                            val writer = OutputStreamWriter(socket.getOutputStream(), "UTF-8")
                            val requestLine = reader.readLine() ?: ""
                            val res = handleRequest(requestLine)
                            val bytes = res.toByteArray(Charsets.UTF_8)
                            writer.write(
                                "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: text/plain; charset=utf-8\r\n" +
                                "Access-Control-Allow-Origin: *\r\n" +
                                "Content-Length: ${bytes.size}\r\n" +
                                "Connection: close\r\n\r\n" + res
                            )
                            writer.flush()
                            writer.close()
                            reader.close()
                        } catch (_: Exception) {
                        } finally {
                            try { socket.close() } catch (_: Exception) {}
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                running = false
            }
        }
    }

    fun stop() {
        running = false
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
    }

    private fun getParam(req: String, key: String): String {
        val regex = Regex("[?&]$key=([^&\\s]+)")
        val m = regex.find(req) ?: return ""
        return try { URLDecoder.decode(m.groupValues[1], "UTF-8").trim() } catch (_: Exception) { "" }
    }

    private fun handleRequest(req: String): String {
        if (req.contains("/ping")) return "OK (Voice10 Port 8080 Live)"
        if (req.contains("/status")) {
            val accOk = Voice10AccessibilityService.instance != null
            return "Port8080=ON | Accessibility=$accOk"
        }
        if (req.contains("/config")) {
            val f = File("/sdcard/Voice10/config.json")
            return if (f.exists()) f.readText() else "No config.json found at /sdcard/Voice10/config.json"
        }
        if (req.contains("/mic")) {
            val on = getParam(req, "on") == "1"
            onMicToggle?.invoke(on)
            return "Wake-Word Mic set to: $on"
        }

        val acc = Voice10AccessibilityService.instance
            ?: return "Error: Accessibility Service ON karein"
        val executor = ActionExecutor(ctx, acc)

        if (req.contains("/read")) {
            return acc.readScreenWithCoordinates()
        }

        val step = JSONObject()
        when {
            req.contains("/tap") -> {
                step.put("action", "tap")
                step.put("x", getParam(req, "x"))
                step.put("y", getParam(req, "y"))
            }
            req.contains("/click") -> {
                step.put("action", "click")
                step.put("text", getParam(req, "text"))
            }
            req.contains("/swipe") -> {
                step.put("action", "swipe")
                step.put("x1", getParam(req, "x1"))
                step.put("y1", getParam(req, "y1"))
                step.put("x2", getParam(req, "x2"))
                step.put("y2", getParam(req, "y2"))
                step.put("ms", getParam(req, "ms").ifEmpty { "350" })
            }
            req.contains("/scroll") -> {
                step.put("action", "scroll")
                step.put("dir", getParam(req, "dir").ifEmpty { "down" })
            }
            req.contains("/open") -> {
                step.put("action", "open")
                step.put("app", getParam(req, "app"))
            }
            req.contains("/type") -> {
                step.put("action", "type")
                step.put("text", getParam(req, "text"))
            }
            req.contains("/action") || req.contains("/sys") -> {
                step.put("action", "sys")
                step.put("name", getParam(req, "name"))
            }
            req.contains("/torch") -> {
                step.put("action", "torch")
                step.put("on", getParam(req, "on").ifEmpty { "1" })
            }
            req.contains("/volume") -> {
                step.put("action", "volume")
                step.put("dir", getParam(req, "dir").ifEmpty { "up" })
            }
            req.contains("/youtube") -> {
                step.put("action", "youtube")
                step.put("q", getParam(req, "q"))
            }
            else -> return acc.readScreenWithCoordinates()
        }
        return executor.execute(step)
    }
}
