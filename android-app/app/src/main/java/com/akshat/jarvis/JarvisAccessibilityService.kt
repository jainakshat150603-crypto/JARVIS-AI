package com.akshat.jarvis

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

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

    private enum class SwipeDirection { DOWN, UP, LEFT, RIGHT }

    /** Scroll names describe content movement. Swipe names describe finger movement. */
    suspend fun scroll(forward: Boolean): Boolean =
        performSwipe(if (forward) SwipeDirection.DOWN else SwipeDirection.UP, preferScrollAction = true)

    suspend fun swipeHorizontal(left: Boolean): Boolean =
        performSwipe(if (left) SwipeDirection.LEFT else SwipeDirection.RIGHT, preferScrollAction = false)

    suspend fun swipeVertical(up: Boolean): Boolean =
        performSwipe(if (up) SwipeDirection.UP else SwipeDirection.DOWN, preferScrollAction = false)

    /** Use a direct touch gesture for "swipe"; a scroll action is preferred for "scroll". */
    private suspend fun performSwipe(
        direction: SwipeDirection,
        preferScrollAction: Boolean,
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        if (getSystemService(KeyguardManager::class.java).isDeviceLocked) return@withContext false
        val root = rootInActiveWindow ?: return@withContext false
        val packageName = root.packageName?.toString() ?: return@withContext false
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        val candidates = nodes.filter { it.isVisibleToUser && it.isEnabled && it.isScrollable }
        val directionalAction = when (direction) {
            SwipeDirection.DOWN -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
            SwipeDirection.UP -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
            SwipeDirection.LEFT -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id
            SwipeDirection.RIGHT -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id
        }
        val preferred = if (preferScrollAction) candidates.firstOrNull { node ->
            node.actionList.any { it.id == directionalAction }
        } else null
        val horizontal = direction == SwipeDirection.LEFT || direction == SwipeDirection.RIGHT
        val node = if (preferScrollAction) {
            preferred ?: candidates.firstOrNull { candidate ->
                val bounds = Rect().also(candidate::getBoundsInScreen)
                if (horizontal) bounds.width() > bounds.height() else bounds.height() > bounds.width()
            } ?: root
        } else root
        if (rootInActiveWindow?.packageName?.toString() != packageName) return@withContext false
        draft = null
        if (preferred != null && node.performAction(directionalAction)) {
            Log.i(TAG, "Directional scroll accepted by $packageName")
            return@withContext true
        }
        val fallbackAction = if (direction == SwipeDirection.DOWN || direction == SwipeDirection.LEFT)
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (preferScrollAction && node.isScrollable && node.performAction(fallbackAction)) {
            Log.i(TAG, "Scroll action accepted by $packageName")
            return@withContext true
        }
        val bounds = Rect().also(node::getBoundsInScreen)
        if (bounds.width() < 160 || bounds.height() < 160) return@withContext false
        val centerX = bounds.exactCenterX()
        val centerY = bounds.exactCenterY()
        val startX = when (direction) {
            SwipeDirection.LEFT -> bounds.left + bounds.width() * 0.8f
            SwipeDirection.RIGHT -> bounds.left + bounds.width() * 0.2f
            else -> centerX
        }
        val endX = when (direction) {
            SwipeDirection.LEFT -> bounds.left + bounds.width() * 0.2f
            SwipeDirection.RIGHT -> bounds.left + bounds.width() * 0.8f
            else -> centerX
        }
        val startY = when (direction) {
            SwipeDirection.DOWN -> bounds.top + bounds.height() * 0.8f
            SwipeDirection.UP -> bounds.top + bounds.height() * 0.2f
            else -> centerY
        }
        val endY = when (direction) {
            SwipeDirection.DOWN -> bounds.top + bounds.height() * 0.2f
            SwipeDirection.UP -> bounds.top + bounds.height() * 0.8f
            else -> centerY
        }
        check(((serviceInfo?.capabilities ?: 0) and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0) {
            "Android has not enabled swipe gestures for JARVIS. Turn screen navigation off and on in Accessibility settings."
        }
        val path = Path().apply { moveTo(startX, startY); lineTo(endX, endY) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320))
            .build()
        val completed = withTimeoutOrNull(3000L) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                val accepted = dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(true)
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }, Handler(Looper.getMainLooper()))
                if (!accepted && continuation.isActive) continuation.resume(false)
            }
        } ?: false
        if (completed) Log.i(TAG, "Bounded gesture accepted by $packageName")
        completed
    }

    fun activateVisibleLabel(label: String): Boolean {
        checkMainThread()
        require(label.isNotBlank()) { "Name the visible control." }
        require(!isSensitiveControl(label)) {
            "That control can make a sensitive change and isn't available by voice."
        }
        return activateMatchingLabel(label)
    }

    fun tapNamedControl(label: String): String {
        checkMainThread()
        val target = label.trim()
        require(target.isNotEmpty() && target.length <= 100) { "Name a short, visible control to tap." }
        require(!isSensitiveControl(target)) {
            "That control can make a sensitive change. Use its app directly for this action."
        }
        check(!getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            "Unlock the phone before tapping a control."
        }
        val root = rootInActiveWindow ?: error("I can't see the current screen. Enable screen navigation.")
        val foregroundPackage = root.packageName?.toString()
            ?: error("I can't identify the current app.")
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        val normalized = target.lowercase(Locale.ROOT)
            .removeSuffix(" button").removeSuffix(" icon").trim()
        val matches = nodes.asSequence()
            .filter { it.isVisibleToUser && it.isEnabled && !it.isEditable && !it.isPassword }
            .mapNotNull { node ->
                val labels = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                    .map { it.trim().lowercase(Locale.ROOT) }
                val rank = when {
                    labels.any { it == normalized } -> 0
                    labels.any { it.contains(normalized) } -> 1
                    else -> return@mapNotNull null
                }
                val control = clickableAncestor(node) ?: return@mapNotNull null
                val controlLabels = listOfNotNull(control.text?.toString(), control.contentDescription?.toString())
                if (controlLabels.any(::isSensitiveControl)) return@mapNotNull null
                control to rank
            }
            .toList()
        val bestRank = matches.minOfOrNull { it.second }
            ?: error("I couldn't find a tappable control named $target on this screen.")
        val controls = matches.filter { it.second == bestRank }.map { it.first }
            .distinctBy { it.hashCode() }
        if (controls.size != 1) {
            error("I found multiple controls matching $target. Say a more specific name.")
        }
        if (rootInActiveWindow?.packageName?.toString() != foregroundPackage) {
            error("The app changed before I could tap. Try again.")
        }
        if (!controls.single().performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            error("The current app didn't accept the tap on $target.")
        }
        draft = null
        Log.i(TAG, "Named control tap accepted by $foregroundPackage")
        return "Tapped $target. Check the screen for the result."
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

    suspend fun prepareDraftForSend(): String = withContext(Dispatchers.Main.immediate) {
        val (root, field) = awaitCurrentDraft()
        if (findSendControl(root, field) == null) {
            error("I can see the draft, but not a safe Send button beside a chat message field.")
        }
        Log.i(TAG, "Send draft ready for confirmation")
        "I typed the message in this chat. Should I send it? Say confirm send or cancel."
    }

    suspend fun sendConfirmedDraft(): String = withContext(Dispatchers.Main.immediate) {
        val (root, field) = awaitCurrentDraft()
        val control = findSendControl(root, field)
            ?: error("I cannot find Send beside the current chat draft.")
        if (!control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            error("The app did not accept the Send tap. The draft is still there.")
        }
        draft = null
        Log.i(TAG, "Confirmed Send tap accepted")
        "I tapped Send. Check the chat for delivery."
    }

    private suspend fun awaitCurrentDraft(): Pair<AccessibilityNodeInfo, AccessibilityNodeInfo> {
        val saved = draft ?: error("I have no recent JARVIS draft. Say type, then your message.")
        repeat(15) {
            val root = rootInActiveWindow
            if (root?.packageName?.toString() == saved.packageName) {
                val field = findWritableField(root)
                if (field != null) {
                    if (field.text?.toString() != saved.text) {
                        error("The draft changed after typing. Say type, then the message again.")
                    }
                    return root to field
                }
            }
            delay(100)
        }
        error("Return to the chat containing the draft, then say send the message again.")
    }

    private fun findSendControl(
        root: AccessibilityNodeInfo,
        field: AccessibilityNodeInfo,
    ): AccessibilityNodeInfo? {
        val composerLabel = listOfNotNull(
            field.hintText, field.contentDescription, field.viewIdResourceName,
        ).joinToString(" ").lowercase(Locale.ROOT)
        val packageName = root.packageName?.toString().orEmpty()
        val whatsappEntry = packageName in setOf("com.whatsapp", "com.whatsapp.w4b") &&
            field.viewIdResourceName.orEmpty().lowercase(Locale.ROOT).endsWith(":id/entry")
        val likelyComposer = whatsappEntry ||
            Regex("message|reply|chat|compose|संदेश|जवाब").containsMatchIn(composerLabel)
        val fieldBounds = Rect().also(field::getBoundsInScreen)
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)

        data class Candidate(
            val control: AccessibilityNodeInfo,
            val distanceY: Int,
            val distanceX: Int,
            val semantic: Boolean,
        )

        val candidates = nodes.asSequence()
            .filter { it.isVisibleToUser && it.isEnabled && !it.isEditable && !it.isPassword }
            .mapNotNull { node ->
                val labels = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                    .map { it.trim().lowercase(Locale.ROOT) }
                val id = node.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)
                val semantic = labels.any { it == "send" || it == "send message" || it == "भेजें" } ||
                    id.endsWith(":id/send") ||
                    id.endsWith(":id/send_button") ||
                    id.endsWith(":id/message_send") ||
                    id.endsWith(":id/send_message")
                val control = clickableAncestor(node) ?: return@mapNotNull null
                if (control.isEditable || control.isPassword) return@mapNotNull null
                val bounds = Rect().also(control::getBoundsInScreen)
                val distanceY = kotlin.math.abs(bounds.centerY() - fieldBounds.centerY())
                val distanceX = kotlin.math.abs(bounds.left - fieldBounds.right)
                val iconSized = bounds.width() in 20..240 && bounds.height() in 20..240
                val isToRightOfComposer = bounds.centerX() >= fieldBounds.right - 24
                val nearby = distanceY <= maxOf(180, fieldBounds.height() * 2) &&
                    isToRightOfComposer && iconSized
                val excluded = labels.any {
                    it.contains("attach") || it.contains("camera") || it.contains("microphone") ||
                        it.contains("voice") || it.contains("emoji") || it == "plus" ||
                        it == "add" || it.contains("gallery") || it.contains("sticker")
                }
                if (excluded || !nearby || (!semantic && !likelyComposer)) return@mapNotNull null
                Candidate(control, distanceY, distanceX, semantic)
            }
            .distinctBy { it.control.hashCode() }
            .toList()
        val semantic = candidates.filter { it.semantic }
            .sortedWith(compareBy<Candidate> { it.distanceY }.thenBy { it.distanceX })
            .firstOrNull()
        val iconFallback = candidates.filterNot { it.semantic }
            .sortedWith(compareBy<Candidate> { it.distanceX }.thenBy { it.distanceY })
            .firstOrNull()
        val selected = semantic ?: iconFallback
        Log.i(
            TAG,
            "Send control candidates package=$packageName semantic=" +
                candidates.count { it.semantic } +
                " iconFallback=" + candidates.count { !it.semantic },
        )
        return selected?.control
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
