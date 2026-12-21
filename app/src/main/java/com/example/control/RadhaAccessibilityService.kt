package com.example.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.security.SecurityConfirmationGuard
import java.util.Locale

class RadhaAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "RadhaAccessibility"

        @Volatile
        var instance: RadhaAccessibilityService? = null
            private set

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            return try {
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val expected = ComponentName(context, RadhaAccessibilityService::class.java).flattenToString()
                val shortExpected = "${context.packageName}/.${RadhaAccessibilityService::class.java.simpleName}"
                enabledServices.split(':').any { entry ->
                    entry.equals(expected, ignoreCase = true) ||
                        entry.equals(shortExpected, ignoreCase = true) ||
                        entry.endsWith("/${RadhaAccessibilityService::class.java.name}", ignoreCase = true)
                }
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "RadhaAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Event-driven updates are read on-demand when the user invokes screen commands.
    }

    override fun onInterrupt() {
        Log.w(TAG, "RadhaAccessibilityService interrupted")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) {
            instance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun navigateBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun navigateHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    fun openQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun lockScreen(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }

    fun takeScreenshotAction(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }
    }

    fun toggleSplitScreen(): Boolean = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)

    fun scrollScreen(up: Boolean): Boolean {
        val root = rootInActiveWindow
        if (root != null) {
            val scrollable = findFirstScrollable(root)
            if (scrollable != null) {
                val action = if (up) {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                }
                if (scrollable.performAction(action)) {
                    return true
                }
            }
        }
        return performSwipeScroll(up = up)
    }

    fun tapByTextOrDescription(rawTarget: String): Result<String> {
        val target = rawTarget.trim()
        if (target.isEmpty()) return Result.failure(IllegalArgumentException("Empty target"))
        val root = rootInActiveWindow ?: return Result.failure(IllegalStateException("No active screen"))
        val pkg = root.packageName?.toString().orEmpty()
        val nodes = collectAllNodes(root)
        val combinedText = nodes.mapNotNull { nodeText(it) }.joinToString(" ")
        if (SecurityConfirmationGuard.isProtectedUiContext(pkg, combinedText)) {
            return Result.failure(SecurityException("Protected system or payment screen"))
        }

        val targetLower = target.lowercase(Locale.ROOT)
        val candidate = nodes.firstOrNull { node ->
            val t = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val d = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            t == targetLower || d == targetLower
        } ?: nodes.firstOrNull { node ->
            val t = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val d = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            (t.contains(targetLower) && t.length <= 80) || (d.contains(targetLower) && d.length <= 80)
        } ?: return Result.failure(NoSuchElementException("Could not find '$target' on screen"))

        val label = nodeText(candidate) ?: target
        if (clickNodeOrParent(candidate)) {
            return Result.success(label)
        }
        return if (tapBoundsCenter(candidate)) {
            Result.success(label)
        } else {
            Result.failure(IllegalStateException("Target '$label' is not clickable"))
        }
    }

    fun enterText(rawValue: String, submit: Boolean = false): Result<Unit> {
        val root = rootInActiveWindow ?: return Result.failure(IllegalStateException("No active screen"))
        val pkg = root.packageName?.toString().orEmpty()
        val nodes = collectAllNodes(root)
        val combinedText = nodes.mapNotNull { nodeText(it) }.joinToString(" ")
        if (SecurityConfirmationGuard.isProtectedUiContext(pkg, combinedText)) {
            return Result.failure(SecurityException("Protected system or PIN/password screen"))
        }

        val inputNode = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: nodes.firstOrNull { it.isEditable && it.isVisibleToUser }
            ?: return Result.failure(NoSuchElementException("No editable text field found"))

        inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, rawValue)
        }
        val typed = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!typed) {
            return Result.failure(IllegalStateException("Could not enter text into active field"))
        }
        if (submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            inputNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return Result.success(Unit)
    }

    fun collectVisibleScreenSummary(maxItems: Int = 30): Result<Pair<String, List<String>>> {
        val root = rootInActiveWindow ?: return Result.failure(IllegalStateException("No active screen"))
        val pkg = root.packageName?.toString().orEmpty()
        val nodes = collectAllNodes(root)
        val visibleItems = nodes.asSequence()
            .filter { it.isVisibleToUser }
            .mapNotNull { nodeText(it) }
            .distinct()
            .take(maxItems)
            .toList()
        val combined = visibleItems.joinToString(" ")
        if (SecurityConfirmationGuard.isProtectedUiContext(pkg, combined)) {
            return Result.failure(SecurityException("Protected system or sensitive screen"))
        }
        return Result.success(pkg to visibleItems)
    }

    fun tapFirstPlayableSearchResult(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        val nodes = collectAllNodes(root)
        val combined = nodes.mapNotNull { nodeText(it) }.joinToString(" ")
        if (SecurityConfirmationGuard.isProtectedUiContext(pkg, combined)) return false

        val queryWords = query.lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .filter { it.length >= 3 }

        val match = nodes.firstOrNull { node ->
            if (!node.isVisibleToUser) return@firstOrNull false
            val text = (nodeText(node) ?: "").lowercase(Locale.ROOT)
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            // Skip top search bar area (< 240px from top)
            bounds.top > 240 &&
                text.length in 6..160 &&
                (queryWords.isEmpty() || queryWords.any { w -> text.contains(w) })
        } ?: return false

        return clickNodeOrParent(match) || tapBoundsCenter(match)
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun tapBoundsCenter(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty) return false
        val path = Path().apply {
            moveTo(rect.exactCenterX(), rect.exactCenterY())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun performSwipeScroll(up: Boolean): Boolean {
        val dm = resources.displayMetrics
        val centerX = dm.widthPixels * 0.5f
        val startY = if (up) dm.heightPixels * 0.30f else dm.heightPixels * 0.75f
        val endY = if (up) dm.heightPixels * 0.78f else dm.heightPixels * 0.25f
        val path = Path().apply {
            moveTo(centerX, startY)
            lineTo(centerX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 300L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun findFirstScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isScrollable && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun collectAllNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(120)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && result.size < 350) {
            val node = queue.removeFirst()
            result.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return result
    }

    private fun nodeText(node: AccessibilityNodeInfo): String? {
        val t = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val d = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return t ?: d
    }
}
