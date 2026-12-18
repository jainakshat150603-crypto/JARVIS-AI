package com.akshat.jarvis

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * User-enabled bridge for explicit, low-risk UI navigation requests.
 * Sensitive controls (send, pay, delete, purchase, account changes) are intentionally excluded.
 */
class JarvisAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "Accessibility bridge connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events are not persisted or sent to the backend.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun scroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        return findScrollable(root)?.performAction(
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        ) ?: false
    }

    fun activateVisibleLabel(label: String): Boolean {
        val normalized = label.trim().lowercase()
        require(normalized.isNotEmpty()) { "Say the visible control name." }
        require(SENSITIVE_LABELS.none { normalized.contains(it) }) {
            "That control can make a sensitive change and isn't available to voice activation."
        }
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(label)
        val target = matches.firstOrNull { it.isVisibleToUser && it.isEnabled } ?: return false
        return clickableAncestor(target)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun findScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isScrollable && node.isEnabled) return node
        for (i in 0 until node.childCount) {
            val found = node.getChild(i)?.let(::findScrollable)
            if (found != null) return found
        }
        return null
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isClickable && node.isEnabled && node.isVisibleToUser) return node
        return node.parent?.let(::clickableAncestor)
    }

    companion object {
        private const val TAG = "JARVIS_ACCESS"
        private val SENSITIVE_LABELS = setOf(
            "send", "pay", "purchase", "buy", "delete", "remove",
            "transfer", "confirm", "submit", "sign out", "log out",
        )
        @Volatile private var instance: JarvisAccessibilityService? = null

        fun current(): JarvisAccessibilityService? = instance
    }
}
