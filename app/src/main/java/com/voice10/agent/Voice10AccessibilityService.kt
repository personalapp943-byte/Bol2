package com.voice10.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class Voice10AccessibilityService : AccessibilityService() {

    companion object {
        var instance: Voice10AccessibilityService? = null
        var lastNumberedNodes = mutableListOf<Triple<Int, String, Pair<Float, Float>>>()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    private fun getTargetRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            for (win in windows) {
                val root = win.root ?: continue
                val pkg = root.packageName?.toString()?.lowercase() ?: ""
                if (pkg == "com.android.systemui" || pkg.contains("overlay")) continue
                roots.add(root)
            }
        }
        if (roots.isEmpty()) rootInActiveWindow?.let { roots.add(it) }
        return roots
    }

    fun readScreenWithCoordinates(): String {
        val items = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        val ignoreWords = setOf(
            "Voice Access Overlay", "Command likhein...", "SEND",
            "MIC OFF", "MIC ON", "Drag corner to resize", "—", "X", "◢"
        )
        val dm = resources.displayMetrics
        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null || items.size >= 110) return
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "")
                .trim().replace(Regex("\\s+"), " ")
            if (label.isNotEmpty() && label.length <= 60 && label !in ignoreWords) {
                val r = Rect(); node.getBoundsInScreen(r)
                val cx = r.centerX(); val cy = r.centerY()
                if (cx > 0 && cy > 0 && cx <= dm.widthPixels && cy <= dm.heightPixels) {
                    val key = "${label}_${cx / 15}_${cy / 15}"
                    if (seen.add(key)) {
                        items.add("${if (node.isClickable) "*" else ""}$label [$cx,$cy]")
                    }
                }
            }
            for (i in 0 until node.childCount) traverse(node.getChild(i))
        }
        for (r in getTargetRoots()) traverse(r)
        val pkg = rootInActiveWindow?.packageName?.toString() ?: "unknown"
        return "APP($pkg) SCREEN(${dm.widthPixels}x${dm.heightPixels}): " + items.joinToString(" | ")
    }

    fun getNumberedItems(): String {
        lastNumberedNodes.clear()
        val output = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        var count = 0
        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null || count >= 45) return
            if (node.isClickable) {
                val r = Rect(); node.getBoundsInScreen(r)
                val cx = r.centerX(); val cy = r.centerY()
                val key = "${cx / 15}_${cy / 15}"
                if (r.width() > 0 && r.height() > 0 && seen.add(key)) {
                    val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "Button").trim()
                    count++
                    lastNumberedNodes.add(Triple(count, label, Pair(cx.toFloat(), cy.toFloat())))
                    output.add("$count. $label [$cx,$cy]")
                }
            }
            for (i in 0 until node.childCount) traverse(node.getChild(i))
        }
        for (r in getTargetRoots()) traverse(r)
        return if (output.isNotEmpty()) output.joinToString(" | ") else "Koi clickable item nahi mila"
    }

    fun clickByText(target: String): String {
        val lower = target.trim().lowercase()
        var found: AccessibilityNodeInfo? = null
        fun search(node: AccessibilityNodeInfo?) {
            if (node == null || found != null) return
            val t = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").lowercase()
            if (t.contains(lower) && !t.contains("voice access overlay")) {
                found = node
                return
            }
            for (i in 0 until node.childCount) search(node.getChild(i))
        }
        for (r in getTargetRoots()) search(r)
        val n = found ?: return "Not found: $target"
        val b = Rect(); n.getBoundsInScreen(b)
        var clickNode: AccessibilityNodeInfo? = n
        while (clickNode != null && !clickNode.isClickable) clickNode = clickNode.parent
        if (clickNode != null && clickNode.isClickable) {
            clickNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } else {
            tap(b.centerX().toFloat(), b.centerY().toFloat())
        }
        return "Clicked: $target at (${b.centerX()},${b.centerY()})"
    }

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 80)).build(),
            null, null
        )
    }

    fun longClick(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 700)).build(),
            null, null
        )
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 350): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build(),
            null, null
        )
    }

    fun doGlobal(name: String): Boolean {
        return when (name.lowercase()) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "quicksettings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            "power" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            "split" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) else false
            "lock" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) else false
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) else false
            else -> false
        }
    }

    fun typeText(text: String): String {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null) {
            val args = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            return "Typed: $text"
        }
        return "No input box found"
    }
}
