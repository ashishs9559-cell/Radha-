package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.security.SecurityConfirmationGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.Locale

data class UiElementSnapshot(
    val index: Int,
    val label: String,
    val role: String,
    val viewId: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: Rect
)

data class AccessibilityScreenSnapshot(
    val packageName: String,
    val elements: List<UiElementSnapshot>,
    val isProtectedContext: Boolean
) {
    fun toPromptSummary(maxElements: Int = 38): String {
        if (elements.isEmpty()) return "Screen appears empty or unreadable."
        return elements.take(maxElements).joinToString("\n") { el ->
            val tags = buildList {
                if (el.clickable) add("clickable")
                if (el.editable) add("editable")
                if (el.scrollable) add("scrollable")
            }.joinToString(",")
            val tagStr = if (tags.isNotEmpty()) " [$tags]" else ""
            "[${el.index}] (${el.role}$tagStr) \"${el.label}\""
        }
    }

    fun toSpokenOverview(): String {
        val visibleLabels = elements
            .map { it.label.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .take(8)
        if (visibleLabels.isEmpty()) {
            return "अभी स्क्रीन पर कोई पठनीय टेक्स्ट या बटन दिखाई नहीं दे रहा है।"
        }
        val appShort = packageName.substringAfterLast('.')
        return "स्क्रीन ($appShort) पर यह दिखाई दे रहा है: ${visibleLabels.joinToString(", ")}।"
    }
}

class RadhaAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "RadhaAccessService"
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        @Volatile
        private var serviceRef: WeakReference<RadhaAccessibilityService>? = null

        fun currentInstance(): RadhaAccessibilityService? = serviceRef?.get()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef = WeakReference(this)
        _isConnected.value = true
        Log.i(TAG, "RadhaAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Snapshots are pulled on demand only when the user issues a screen command.
    }

    override fun onInterrupt() {
        Log.w(TAG, "RadhaAccessibilityService interrupted")
    }

    override fun onDestroy() {
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    fun captureScreenSnapshot(): AccessibilityScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty()
        val elements = mutableListOf<UiElementSnapshot>()
        val rawNodes = collectInteractiveNodes(root)
        val combinedTextBuilder = StringBuilder()

        rawNodes.forEachIndexed { idx, node ->
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim().orEmpty()
            } else {
                ""
            }
            val label = when {
                text.isNotBlank() -> text
                desc.isNotBlank() -> desc
                hint.isNotBlank() -> hint
                else -> ""
            }.take(90)

            if (label.isNotBlank()) {
                combinedTextBuilder.append(label).append(' ')
            }

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val role = node.className?.toString()?.substringAfterLast('.') ?: "View"
            val viewId = node.viewIdResourceName?.substringAfterLast('/').orEmpty()

            if (label.isNotBlank() || node.isEditable || node.isClickable) {
                elements.add(
                    UiElementSnapshot(
                        index = idx,
                        label = label.ifBlank { viewId.ifBlank { role } },
                        role = role,
                        viewId = viewId,
                        clickable = node.isClickable || hasClickableParent(node),
                        editable = node.isEditable,
                        scrollable = node.isScrollable,
                        bounds = rect
                    )
                )
            }
        }

        val protectedContext = SecurityConfirmationGuard.isProtectedUiContext(
            packageName = pkg,
            combinedNodeText = combinedTextBuilder.toString()
        )
        return AccessibilityScreenSnapshot(
            packageName = pkg,
            elements = elements,
            isProtectedContext = protectedContext
        )
    }

    fun clickNodeByIndex(index: Int): Boolean {
        val root = rootInActiveWindow ?: return false
        val snapshot = captureScreenSnapshot() ?: return false
        if (snapshot.isProtectedContext) return false

        val rawNodes = collectInteractiveNodes(root)
        val target = rawNodes.getOrNull(index) ?: return false
        return clickNodeOrParent(target)
    }

    fun clickByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val snapshot = captureScreenSnapshot() ?: return false
        if (snapshot.isProtectedContext) return false

        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        if (cleanQuery.isBlank()) return false

        val rawNodes = collectInteractiveNodes(root)
        val exactMatch = rawNodes.firstOrNull { node ->
            nodeLabel(node).equals(cleanQuery, ignoreCase = true)
        }
        val partialMatch = exactMatch ?: rawNodes.firstOrNull { node ->
            nodeLabel(node).lowercase(Locale.ROOT).contains(cleanQuery)
        }
        return partialMatch?.let { clickNodeOrParent(it) } ?: false
    }

    fun typeText(nodeIndex: Int?, textToEnter: String, submitSearch: Boolean = true): Boolean {
        val root = rootInActiveWindow ?: return false
        val snapshot = captureScreenSnapshot() ?: return false
        if (snapshot.isProtectedContext) return false

        val rawNodes = collectInteractiveNodes(root)
        val targetEditable = when {
            nodeIndex != null -> {
                val indexed = rawNodes.getOrNull(nodeIndex)
                if (indexed != null && indexed.isEditable) {
                    indexed
                } else {
                    indexed?.also { clickNodeOrParent(it) }
                    findFocusedOrFirstEditable(root, rawNodes)
                }
            }
            else -> findFocusedOrFirstEditable(root, rawNodes)
        } ?: return false

        targetEditable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        targetEditable.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToEnter)
        }
        val typed = targetEditable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (typed && submitSearch && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            targetEditable.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return typed
    }

    fun scrollScreen(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollableNode = findFirstScrollable(root)
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        if (scrollableNode != null && scrollableNode.performAction(action)) {
            return true
        }
        return dispatchSwipeGesture(forward)
    }

    fun navigateBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun navigateHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var cursor: AccessibilityNodeInfo? = node
        var depth = 0
        while (cursor != null && depth < 5) {
            if (cursor.isClickable && cursor.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            cursor = cursor.parent
            depth++
        }
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (!bounds.isEmpty) {
            return dispatchTapGesture(bounds.centerX().toFloat(), bounds.centerY().toFloat())
        }
        return false
    }

    private fun dispatchTapGesture(x: Float, y: Float): Boolean {
        if (x <= 0f || y <= 0f) return false
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun dispatchSwipeGesture(scrollDownContent: Boolean): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = if (scrollDownContent) dm.heightPixels * 0.72f else dm.heightPixels * 0.32f
        val endY = if (scrollDownContent) dm.heightPixels * 0.28f else dm.heightPixels * 0.74f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun findFocusedOrFirstEditable(
        root: AccessibilityNodeInfo,
        rawNodes: List<AccessibilityNodeInfo>
    ): AccessibilityNodeInfo? {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused
        return rawNodes.firstOrNull { it.isEditable }
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(node)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current.isScrollable && current.isVisibleToUser) {
                return current
            }
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }

    private fun collectInteractiveNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && result.size < 65) {
            val current = queue.removeFirst()
            if (current.isVisibleToUser) {
                val hasText = nodeLabel(current).isNotBlank()
                if (hasText || current.isClickable || current.isEditable || current.isScrollable) {
                    result.add(current)
                }
                for (i in 0 until current.childCount) {
                    current.getChild(i)?.let { queue.addLast(it) }
                }
            }
        }
        return result
    }

    private fun hasClickableParent(node: AccessibilityNodeInfo): Boolean {
        var cursor = node.parent
        var depth = 0
        while (cursor != null && depth < 3) {
            if (cursor.isClickable) return true
            cursor = cursor.parent
            depth++
        }
        return false
    }

    private fun nodeLabel(node: AccessibilityNodeInfo): String {
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotBlank()) return text
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotBlank()) return desc
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val hint = node.hintText?.toString()?.trim().orEmpty()
            if (hint.isNotBlank()) return hint
        }
        return ""
    }
}
