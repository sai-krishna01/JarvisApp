package com.jarvis.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Lets Jarvis press Home/Back/Recents/Screenshot, and walks through the system
 * "App info > Force stop > OK" screens to genuinely close an app.
 */
class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: JarvisAccessibilityService? = null
        @Volatile private var armedUntil = 0L
        @Volatile private var stage = 0

        fun arm() {
            armedUntil = System.currentTimeMillis() + 10_000
            stage = 1
        }
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (stage == 0) return
        if (System.currentTimeMillis() > armedUntil) {
            stage = 0
            return
        }
        val root = rootInActiveWindow ?: return
        when (stage) {
            1 -> {
                val btn = root.findAccessibilityNodeInfosByText("Force stop")
                    .firstOrNull { clickableParent(it) != null }
                if (btn != null) {
                    val target = clickableParent(btn)!!
                    if (target.isEnabled) {
                        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        stage = 2
                    } else {
                        finish() // app wasn't running
                    }
                }
            }
            2 -> {
                val ok = root.findAccessibilityNodeInfosByText("OK").firstOrNull { clickableParent(it) != null }
                    ?: root.findAccessibilityNodeInfosByText("Force stop").lastOrNull { clickableParent(it) != null }
                if (ok != null) {
                    clickableParent(ok)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    finish()
                }
            }
        }
    }

    private fun finish() {
        stage = 0
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun clickableParent(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = n
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable) return cur
            cur = cur.parent
            depth++
        }
        return null
    }
}
