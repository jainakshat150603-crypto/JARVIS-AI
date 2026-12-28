package com.akshat.jarvis

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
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
    private data class Draft(val packageName: String, val text: String)

    private var lastSearch: Pair<String, String>? = null
    private var draft: Draft? = null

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

    fun goBack(): Boolean {
        checkMainThread()
        draft = null
        return performGlobalAction(GLOBAL_ACTION_BACK)
    }

    fun goHome(): Boolean {
        checkMainThread()
        lastSearch = null
        draft = null
        return performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun openRecentApps(): Boolean {
        checkMainThread()
        draft = null
        return performGlobalAction(GLOBAL_ACTION_RECENTS)
    }

    fun openNotifications(): Boolean {
        checkMainThread()
        return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    }

    fun openQuickSettings(): Boolean {
        checkMainThread()
        return performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
    }

    fun lockScreen(): Boolean {
        checkMainThread()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        lastSearch = null
        draft = null
        return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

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
        draft = null
        var field = rootInActiveWindow?.let(::findSearchField)
        if (field == null && (activateVisibleLabel("Search") || activateVisibleLabel("Find"))) {
            repeat(5) {
                field = rootInActiveWindow?.let(::findSearchField)
                if (field != null) return@repeat
                delay(80)
            }
        }
        val searchField = field ?: error(
            "I couldn't find a search field. Open the app's Search screen and try again."
        )
        if (!enterText(searchField, query)) error("I couldn't enter text in the search field.")
        submitSearch(searchField)
        val packageName = rootInActiveWindow?.packageName?.toString()
            ?: error("I lost the current app while searching. Try again.")
        lastSearch = query to packageName
        "Searching for $query."
    }

    suspend fun openLastSearchResult(): String = withContext(Dispatchers.Main.immediate) {
        val (query, searchedPackage) = lastSearch
            ?: error("Search for the person first, or say open chat with their name.")
        if (rootInActiveWindow?.packageName?.toString() != searchedPackage) {
            lastSearch = null
            error("The app changed. Search for the person in this app first.")
        }
        openChatOrContact(query)
    }

    suspend fun openChatOrContact(name: String): String = withContext(Dispatchers.Main.immediate) {
        require(name.isNotBlank()) { "Say the chat or contact name." }
        require(name.length <= 100) { "That name is too long." }
        draft = null
        if (activateMatchingLabel(name)) return@withContext "Opened $name."

        var field = rootInActiveWindow?.let(::findSearchField)
        if (field == null && (activateVisibleLabel("Search") || activateVisibleLabel("Find"))) {
            repeat(5) {
                field = rootInActiveWindow?.let(::findSearchField)
                if (field != null) return@repeat
                delay(80)
            }
        }
        val searchField = field ?: error(
            "I couldn't find a chat or search field. Open the app's chat list and try again."
        )
        if (!enterText(searchField, name)) error("I couldn't enter the chat name in search.")
        submitSearch(searchField)
        repeat(10) {
            if (activateMatchingLabel(name)) return@withContext "Opened $name."
            delay(100)
        }
        "I searched for $name. The results are open; say open $name again if the chat is visible."
    }

    fun typeIntoCurrentField(value: String): String {
        checkMainThread()
        check(!getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            "Unlock on the phone with its PIN or biometrics before dictating text."
        }
        require(value.isNotBlank()) { "Say the text after 'type'." }
        require(value.length <= 500) { "Dictated text is too long. Use 500 characters or fewer." }
        val root = rootInActiveWindow ?: error("Unlock the phone and open a text field first.")
        val field = findWritableField(root)
            ?: error("Open a chat or select a text field before saying 'type'.")
        if (!enterText(field, value)) error("I couldn't type into this app's text field.")
        val currentRoot = rootInActiveWindow ?: error("I lost the current app while typing. Try again.")
        val packageName = currentRoot.packageName?.toString()
            ?: error("I lost the current app while typing. Try again.")
        val visibleText = findWritableField(currentRoot)?.text?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: error("I couldn't verify the text in this app. Please check the draft.")
        draft = Draft(packageName, visibleText)
        return "Text entered. It has not been sent."
    }

    fun prepareDraftForSend(): String {
        checkMainThread()
        requireCurrentDraft()
        Log.i(TAG, "Send draft ready for confirmation")
        return "Send the typed message? Say yes or confirm send, or cancel."
    }

    fun sendConfirmedDraft(): String {
        checkMainThread()
        requireCurrentDraft()
        val root = rootInActiveWindow ?: error("Open the chat before sending.")
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        val field = findWritableField(root) ?: error("Open the chat before sending.")
        val fieldBounds = Rect().also(field::getBoundsInScreen)
        val sendControls = nodes.asSequence()
            .filter { it.isVisibleToUser && it.isEnabled && !it.isEditable }
            .filter { node ->
                val labelMatches = listOfNotNull(node.text, node.contentDescription).any { label ->
                    label.toString().trim().lowercase(Locale.ROOT) in setOf("send", "send message")
                }
                val id = node.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
                labelMatches || id.endsWith(":id/send") || id.endsWith(":id/send_button")
            }
            .mapNotNull(::clickableAncestor)
            .distinctBy { it.hashCode() }
            .map { control ->
                val bounds = Rect().also(control::getBoundsInScreen)
                control to kotlin.math.abs(bounds.centerY() - fieldBounds.centerY())
            }
            .filter { it.second <= 400 }
            .sortedBy { it.second }
            .toList()
        Log.i(TAG, "Matching Send controls near draft: ${sendControls.size}")
        val control = sendControls.firstOrNull()?.first
            ?: error("I couldn't find Send beside the current draft. Open the chat and try again.")
        if (!control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            error("The app did not accept the Send tap. The draft is still there.")
        }
        draft = null
        Log.i(TAG, "Confirmed Send tap accepted")
        return "I tapped Send. Check the chat for delivery."
    }

    private fun requireCurrentDraft() {
        val saved = draft ?: error("I have no recent JARVIS draft. Say type, then your message.")
        val root = rootInActiveWindow ?: error("Open the chat before sending.")
        if (root.packageName?.toString() != saved.packageName) {
            draft = null
            error("You changed apps. Type the message again in the current chat.")
        }
        val field = findWritableField(root) ?: error("I can't see the chat's text field.")
        if (field.text?.toString() != saved.text) {
            draft = null
            error("The draft changed after typing. Say type, then the message again.")
        }
    }

    private fun findWritableField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        val fields = nodes.filter { it.isVisibleToUser && it.isEnabled && it.isEditable && !it.isPassword }
            .filterNot(::isSearchField)
        return fields.firstOrNull { it.isFocused }
            ?: fields.firstOrNull { node ->
                val label = listOfNotNull(node.hintText, node.contentDescription)
                    .joinToString(" ").lowercase(Locale.ROOT)
                listOf("message", "reply", "type", "write").any(label::contains)
            }
            ?: fields.singleOrNull()
    }

    fun activateMediaControl(labels: List<String>): Boolean {
        checkMainThread()
        return labels.any(::activateMatchingLabel)
    }

    suspend fun openLastVisibleResult(): String = withContext(Dispatchers.Main.immediate) {
        val (query, searchedPackage) = lastSearch
            ?: error("Search for a video first, then say play the result.")
        if (rootInActiveWindow?.packageName?.toString() != searchedPackage) {
            lastSearch = null
            error("The app changed. Search in the current app again.")
        }
        repeat(10) {
            if (activateMatchingLabel(query)) return@withContext "Opened the result."
            delay(200)
        }
        error("I found the search, but not a matching visible result. Say its title to open it.")
    }

    private fun isSearchField(node: AccessibilityNodeInfo): Boolean {
        val label = listOfNotNull(node.hintText, node.contentDescription)
            .joinToString(" ").lowercase(Locale.ROOT)
        return label.contains("search") || label.contains("find")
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
        val matches = nodes.asSequence()
            .filter { it.isVisibleToUser && it.isEnabled && !it.isEditable }
            .map { node ->
                val labels = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                    .map { it.trim().lowercase(Locale.ROOT) }
                node to when {
                    labels.any { it == normalized } -> 0
                    labels.any { it.contains(normalized) } -> 1
                    else -> 2
                }
            }
            .filter { it.second < 2 }
            .sortedBy { it.second }
            .mapNotNull { clickableAncestor(it.first) }
            .distinctBy { it.hashCode() }
        return matches.firstOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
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
