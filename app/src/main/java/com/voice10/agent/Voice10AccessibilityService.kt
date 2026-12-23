package com.voice10.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class Voice10AccessibilityService : AccessibilityService() {
    companion object { var instance: Voice10AccessibilityService? = null }
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { super.onDestroy(); instance = null }

    fun readScreenWithCoordinates(): String {
        val items = mutableListOf<String>()
        val seen = mutableSetOf<String>()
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
        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null || items.size >= 100) return
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
            if (label.isNotEmpty() && label.length <= 60) {
                val r = Rect(); node.getBoundsInScreen(r)
                val cx = r.centerX(); val cy = r.centerY()
                if (cx > 0 && cy > 0 && seen.add("${label}_${cx/15}_${cy/15}")) {
                    items.add("${if (node.isClickable) "*" else ""}$label [$cx,$cy]")
                }
            }
            for (i in 0 until node.childCount) traverse(node.getChild(i))
        }
        for (r in roots) traverse(r)
        return "APP(${rootInActiveWindow?.packageName ?: "unknown"}): " + items.joinToString(" | ")
    }

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 80)).build(), null, null)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 350): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build(), null, null)
    }
}
