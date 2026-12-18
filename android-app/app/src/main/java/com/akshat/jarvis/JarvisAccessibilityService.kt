package com.akshat.jarvis

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * User-enabled accessibility bridge for visible, explicitly requested navigation.
 * Screen content stays on-device; this service does not log or upload node text.
 */
class JarvisAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "Accessibility bridge connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    suspend fun waitForForegroundPackage(packageName: String): Boolean =
        withContext(Dispatchers.Main.immediate) {
            repeat(35) {
                if (rootInActiveWindow?.packageName?.toString() == packageName) {
                    return@withContext true
                }
                delay(100)
            }
            false
        }

    fun scroll(forward: Boolean): Boolean {
        checkMainThread()
        val root = rootInActiveWindow ?: return false
        return findScrollable(root)?.performAction(
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
        ) ?: false
    }

    fun activateVisibleLabel(label: String): Boolean {
        checkMainThread()
        require(label.isNotBlank()) { "Name the visible control." }
        require(!isSensitiveControl(label)) {
            "That control can make a sensitive change and isn't available by voice."
        }
        return activateMatchingLabel(label)
    }

    suspend fun searchInCurrentApp(query: String): String = withContext(Dispatchers.Main.immediate) {
        require(query.isNotBlank()) { "Say what you want to search for." }
        require(query.length <= 120) { "Search text is too long." }
        var field = rootInActiveWindow?.let(::findSearchField)
        if (field == null && (activateVisibleLabel("Search") || activateVisibleLabel("Find"))) {
            delay(350)
            field = rootInActiveWindow?.let(::findSearchField)
        }
        val searchField = field ?: error(
            "I couldn't find a search field. Open the app's Search screen and try again."
        )
        if (!enterText(searchField, query)) error("I couldn't enter text in the search field.")
        submitSearch(searchField)
        "Searching for $query."
    }

    suspend fun openChatOrContact(name: String): String = withContext(Dispatchers.Main.immediate) {
        require(name.isNotBlank()) { "Say the chat or contact name." }
        require(name.length <= 100) { "That name is too long." }
        if (activateMatchingLabel(name)) return@withContext "Opened $name."

        var field = rootInActiveWindow?.let(::findSearchField)
        if (field == null && (activateVisibleLabel("Search") || activateVisibleLabel("Find"))) {
            delay(350)
            field = rootInActiveWindow?.let(::findSearchField)
        }
        val searchField = field ?: error(
            "I couldn't find a chat or search field. Open the app's chat list and try again."
        )
        if (!enterText(searchField, name)) error("I couldn't enter the chat name in search.")
        submitSearch(searchField)
        delay(900)
        if (activateMatchingLabel(name)) "Opened $name."
        else "I searched for $name. The results are open; say open $name again if the chat is visible."
    }

    private fun enterText(field: AccessibilityNodeInfo, value: String): Boolean {
        if (!field.isFocused) field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                value,
            )
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun submitSearch(field: AccessibilityNodeInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    private fun findSearchField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        return nodes.firstOrNull { node ->
            if (!node.isVisibleToUser || !node.isEnabled || !node.isEditable) return@firstOrNull false
            val label = listOfNotNull(
                node.text?.toString(),
                node.hintText?.toString(),
                node.contentDescription?.toString(),
            ).joinToString(" ").lowercase(Locale.ROOT)
            label.contains("search") || label.contains("find")
        }
    }

    private fun activateMatchingLabel(label: String): Boolean {
        checkMainThread()
        if (isSensitiveControl(label)) return false
        val root = rootInActiveWindow ?: return false
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        val normalized = label.trim().lowercase(Locale.ROOT)
        val candidates = nodes.asSequence()
            .filter { node ->
                if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) return@filter false
                val labels = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                    .map { it.trim().lowercase(Locale.ROOT) }
                labels.any { it == normalized } || labels.any { it.contains(normalized) }
            }
            .mapNotNull(::clickableAncestor)
            .distinctBy { it.hashCode() }
        return candidates.firstOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isEnabled && node.isClickable && !node.isEditable) return node
        return node.parent?.let(::clickableAncestor)
    }

    private fun findScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isScrollable && node.isEnabled) return node
        for (index in 0 until node.childCount) {
            val found = node.getChild(index)?.let(::findScrollable)
            if (found != null) return found
        }
        return null
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo,
        destination: MutableList<AccessibilityNodeInfo>,
    ) {
        destination += node
        for (index in 0 until node.childCount) {
            node.getChild(index)?.let { collectNodes(it, destination) }
        }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "Accessibility actions must run on the main thread."
        }
    }

    private fun isSensitiveControl(label: String): Boolean =
        SENSITIVE_CONTROL.containsMatchIn(label)

    companion object {
        private const val TAG = "JARVIS_ACCESS"
        private val SENSITIVE_CONTROL = Regex(
            "\\b(send|pay|purchase|buy|delete|remove|transfer|submit|confirm|sign out|log out|" +
                "post|publish|share|follow|unfollow|like|call|block|report)\\b",
            RegexOption.IGNORE_CASE,
        )

        @Volatile private var instance: JarvisAccessibilityService? = null

        fun current(): JarvisAccessibilityService? = instance
    }
}
