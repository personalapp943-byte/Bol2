package com.voice10.agent

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Toast
import org.json.JSONObject
import java.util.Locale

class ActionExecutor(private val ctx: Context, private val acc: Voice10AccessibilityService) {

    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale("hi", "IN")
        }
    }

    fun speak(text: String): String {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "voice10")
        return "Speaking: $text"
    }

    fun execute(step: JSONObject): String {
        val dm = ctx.resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        return when (step.optString("action", "")) {
            "tap" -> {
                val x = step.optDouble("x", w / 2.0).toFloat()
                val y = step.optDouble("y", h / 2.0).toFloat()
                acc.tap(x, y); "Tapped ($x,$y)"
            }
            "click" -> acc.clickByText(step.optString("text", ""))
            "doubleclick" -> {
                val x = step.optDouble("x", w / 2.0).toFloat()
                val y = step.optDouble("y", h / 2.0).toFloat()
                acc.tap(x, y)
                Thread.sleep(100)
                acc.tap(x, y)
                "Double clicked at ($x,$y)"
            }
            "longclick" -> {
                val x = step.optDouble("x", w / 2.0).toFloat()
                val y = step.optDouble("y", h / 2.0).toFloat()
                acc.longClick(x, y)
                "Long clicked at ($x,$y)"
            }
            "swipe" -> {
                acc.swipe(
                    step.optDouble("x1", w / 2.0).toFloat(),
                    step.optDouble("y1", h * 0.8).toFloat(),
                    step.optDouble("x2", w / 2.0).toFloat(),
                    step.optDouble("y2", h * 0.2).toFloat(),
                    step.optLong("ms", 350L)
                ); "Swiped"
            }
            "scroll" -> {
                when (step.optString("dir", "down")) {
                    "up" -> acc.swipe(w / 2, h * 0.3f, w / 2, h * 0.8f, 350)
                    "left" -> acc.swipe(w * 0.8f, h / 2, w * 0.2f, h / 2, 300)
                    "right" -> acc.swipe(w * 0.2f, h / 2, w * 0.8f, h / 2, 300)
                    "top" -> repeat(4) { acc.swipe(w / 2, h * 0.25f, w / 2, h * 0.85f, 200); Thread.sleep(100) }
                    "bottom" -> repeat(4) { acc.swipe(w / 2, h * 0.85f, w / 2, h * 0.25f, 200); Thread.sleep(100) }
                    else -> acc.swipe(w / 2, h * 0.8f, w / 2, h * 0.3f, 350)
                }; "Scrolled"
            }
            "numbers" -> acc.getNumberedItems()
            "clicknum" -> {
                val n = step.optInt("n", -1)
                val item = Voice10AccessibilityService.lastNumberedNodes.firstOrNull { it.first == n }
                if (item != null) { acc.tap(item.third.first, item.third.second); "Clicked #$n" }
                else "Invalid number"
            }
            "grid" -> {
                val cell = step.optInt("cell", 5).coerceIn(1, 9)
                val col = (cell - 1) % 3; val row = (cell - 1) / 3
                acc.tap((col + 0.5f) * (w / 3f), (row + 0.5f) * (h / 3f))
                "Grid tapped $cell"
            }
            "type" -> acc.typeText(step.optString("text", ""))
            "sys" -> { val n = step.optString("name", "home"); acc.doGlobal(n); "System $n" }
            "torch" -> {
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val on = step.optString("on", "1") in listOf("1", "on", "true")
                cm.setTorchMode(cm.cameraIdList[0], on)
                if (on) "Torch ON" else "Torch OFF"
            }
            "volume" -> {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                when (step.optString("dir", "up")) {
                    "up" -> am.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "down" -> am.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "mute" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                    "max" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
                }; "Volume updated"
            }
            "ringer" -> {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.ringerMode = when (step.optString("mode", "normal")) {
                    "silent" -> AudioManager.RINGER_MODE_SILENT
                    "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                    else -> AudioManager.RINGER_MODE_NORMAL
                }; "Ringer updated"
            }
            "battery" -> {
                val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                "Battery: $pct%"
            }
            "info" -> "Model: ${Build.BRAND} ${Build.MODEL} | Android: ${Build.VERSION.RELEASE}"
            "youtube" -> {
                val q = Uri.encode(step.optString("q", ""))
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$q")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    setPackage("com.google.android.youtube")
                }
                ctx.startActivity(i); "YouTube opened"
            }
            "whatsapp" -> {
                var num = step.optString("num", "").replace(Regex("[^0-9]"), "")
                if (num.length == 10) num = "91$num"
                val txt = Uri.encode(step.optString("text", ""))
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$num?text=$txt")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i); "WhatsApp opened"
            }
            "call" -> {
                val i = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${step.optString("num", "")}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i); "Dialing"
            }
            "sms" -> {
                val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${step.optString("num", "")}")).apply {
                    putExtra("sms_body", step.optString("text", ""))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i); "SMS opened"
            }
            "map" -> {
                val q = Uri.encode(step.optString("q", ""))
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Map opened"
            }
            "google" -> {
                val q = Uri.encode(step.optString("q", ""))
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Google search opened"
            }
            "url" -> {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(step.optString("link", "https://google.com"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "URL opened"
            }
            "camera" -> {
                ctx.startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Camera opened"
            }
            "gallery" -> {
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setType("image/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Gallery opened"
            }
            "alarm" -> {
                val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, step.optInt("h", 7))
                    putExtra(AlarmClock.EXTRA_MINUTES, step.optInt("m", 0))
                    putExtra(AlarmClock.EXTRA_MESSAGE, step.optString("label", "Voice Alarm"))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i); "Alarm set"
            }
            "timer" -> {
                val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, step.optInt("sec", 60))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i); "Timer set"
            }
            "calendar" -> {
                val i = Intent(Intent.ACTION_INSERT).apply {
                    type = "vnd.android.cursor.dir/event"
                    putExtra(CalendarContract.Events.TITLE, step.optString("title", "Voice Event"))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i); "Calendar opened"
            }
            "settings" -> {
                val action = when (step.optString("page", "main")) {
                    "wifi" -> Settings.ACTION_WIFI_SETTINGS
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                    "sound" -> Settings.ACTION_SOUND_SETTINGS
                    "display" -> Settings.ACTION_DISPLAY_SETTINGS
                    "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                    "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                    else -> Settings.ACTION_SETTINGS
                }
                ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Settings opened"
            }
            "open" -> {
                val name = step.optString("app", "").lowercase()
                val pm = ctx.packageManager
                val apps = pm.getInstalledApplications(0)
                val target = apps.firstOrNull { pm.getApplicationLabel(it).toString().lowercase().contains(name) }
                val launch = target?.let { pm.getLaunchIntentForPackage(it.packageName) }
                if (launch != null) { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(launch); "Opened $name" }
                else "App not found: $name"
            }
            "clip" -> {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val txt = step.optString("text", "")
                if (txt.isNotEmpty()) cm.setPrimaryClip(ClipData.newPlainText("voice10", txt))
                "Clipboard updated"
            }
            "speak" -> speak(step.optString("text", ""))
            "toast" -> {
                val msg = step.optString("msg", "Done")
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                "Toast: $msg"
            }
            "wait" -> { Thread.sleep(step.optLong("ms", 1200L).coerceAtMost(5000L)); "Waited" }
            else -> "Done"
        }
    }
}
