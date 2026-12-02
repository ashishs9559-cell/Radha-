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
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.security.SecurityConfirmationGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class ScreenUiElement(
    val index: Int,
    val className: String,
    val viewId: String,
    val text: String,
    val contentDescription: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: Rect
) {
    val label: String
        get() = text.ifBlank { contentDescription }.ifBlank { viewId }
}

data class ScreenSnapshot(
    val packageName: String,
    val elements: List<ScreenUiElement>,
    val isProtectedContext: Boolean
) {
    fun toPromptSummary(maxElements: Int = 45): String {
        if (elements.isEmpty()) {
            return "Active package: $packageName (No readable interactive elements visible)."
        }
        val sb = StringBuilder()
        sb.appendLine("Active package: $packageName")
        elements.take(maxElements).forEach { el ->
            val flags = buildList {
                if (el.clickable) add("clickable")
                if (el.editable) add("editable")
                if (el.scrollable) add("scrollable")
            }.joinToString(",")
            val displayLabel = el.label.replace("\n", " ").take(80)
            val idSuffix = el.viewId.substringAfter(":id/", el.viewId).takeIf { it.isNotBlank() }
            sb.appendLine(
                "[${el.index}] ($flags) label=\"$displayLabel\"" +
                    (if (idSuffix != null) " id=$idSuffix" else "")
            )
        }
        return sb.toString()
    }
}

class RadhaAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "RadhaA11yService"

        @Volatile
        var instance: RadhaAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        @Volatile
        var latestPackageName: String = ""
            private set

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expectedComponent = ComponentName(context, RadhaAccessibilityService::class.java)
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val componentName = ComponentName.unflattenFromString(splitter.next())
                if (componentName != null && componentName == expectedComponent) {
                    return true
                }
            }
            return false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.i(TAG, "RadhaAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            latestPackageName = pkg
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "RadhaAccessibilityService interrupted")
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    fun captureScreenSnapshot(): ScreenSnapshot {
        val root = rootInActiveWindow ?: return ScreenSnapshot(
            packageName = latestPackageName,
            elements = emptyList(),
            isProtectedContext = SecurityConfirmationGuard.isProtectedUiContext(latestPackageName, "")
        )
        val pkg = root.packageName?.toString().orEmpty().ifBlank { latestPackageName }
        val elements = mutableListOf<ScreenUiElement>()
        val combinedText = StringBuilder()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || elements.size >= 70) return
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName.orEmpty()
            val clickable = node.isClickable
            val editable = node.isEditable
            val scrollable = node.isScrollable

            if (text.isNotBlank()) combinedText.append(' ').append(text)
            if (desc.isNotBlank()) combinedText.append(' ').append(desc)

            val bounds = Rect()
            node.getBoundsInScreen(bounds)

            val hasMeaningfulContent = (text.isNotBlank() || desc.isNotBlank() || editable || scrollable) &&
                !bounds.isEmpty &&
                node.isVisibleToUser

            if (hasMeaningfulContent && (clickable || editable || scrollable || text.isNotBlank() || desc.isNotBlank())) {
                elements.add(
                    ScreenUiElement(
                        index = elements.size,
                        className = node.className?.toString().orEmpty().substringAfterLast('.'),
                        viewId = viewId,
                        text = text,
                        contentDescription = desc,
                        clickable = clickable,
                        editable = editable,
                        scrollable = scrollable,
                        bounds = bounds
                    )
                )
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChild(i), depth + 1)
            }
        }

        traverse(root, 0)
        val isProtected = SecurityConfirmationGuard.isProtectedUiContext(pkg, combinedText.toString())
        return ScreenSnapshot(
            packageName = pkg,
            elements = elements,
            isProtectedContext = isProtected
        )
    }

    fun tapNodeByQuery(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        if (cleanQuery.isBlank()) return false

        val snapshot = captureScreenSnapshot()
        if (snapshot.isProtectedContext) {
            Log.w(TAG, "Blocked tap on protected UI context: $pkg")
            return false
        }

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, candidates)

        // Exact match first, then substring match across text, contentDescription, or resource-id
        val orderedMatches = candidates.filter { node ->
            node.isVisibleToUser && matchesQuery(node, cleanQuery)
        }.sortedByDescending { node ->
            val t = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val d = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            when {
                t == cleanQuery || d == cleanQuery -> 3
                node.isClickable -> 2
                else -> 1
            }
        }

        for (match in orderedMatches) {
            if (clickNodeOrAncestor(match)) {
                return true
            }
        }
        return false
    }

    fun tapSearchButton(): Boolean {
        val searchAliases = listOf(
            "search",
            "search youtube",
            "search or type",
            "खोजें",
            "सर्च",
            "search_button",
            "menu_search"
        )
        for (alias in searchAliases) {
            if (tapNodeByQuery(alias)) return true
        }
        return false
    }

    fun enterTextInSearchOrFocusedField(
        textToEnter: String,
        submitSearch: Boolean = true
    ): Boolean {
        val root = rootInActiveWindow ?: return false
        val snapshot = captureScreenSnapshot()
        if (snapshot.isProtectedContext) {
            Log.w(TAG, "Blocked text entry on protected UI context")
            return false
        }

        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)

        val targetEditable = nodes.firstOrNull { it.isEditable && it.isFocused && it.isVisibleToUser }
            ?: nodes.firstOrNull {
                it.isEditable && it.isVisibleToUser && (
                    it.viewIdResourceName.orEmpty().contains("search", ignoreCase = true) ||
                        it.hintText?.toString().orEmpty().contains("search", ignoreCase = true) ||
                        it.contentDescription?.toString().orEmpty().contains("search", ignoreCase = true)
                    )
            }
            ?: nodes.firstOrNull { it.isEditable && it.isVisibleToUser }
            ?: return false

        targetEditable.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        targetEditable.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                textToEnter
            )
        }
        val setOk = targetEditable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (submitSearch) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val imeOk = targetEditable.performAction(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
                )
                if (imeOk) return true
            }
            // Fallback: tap an explicit submit/search button or first autocomplete suggestion matching query
            tapNodeByQuery("search") || tapNodeByQuery(textToEnter)
        }
        return setOk
    }

    fun tapFirstPlayableResult(searchQuery: String = ""): Boolean {
        val root = rootInActiveWindow ?: return false
        val snapshot = captureScreenSnapshot()
        if (snapshot.isProtectedContext) return false

        val pkg = snapshot.packageName.lowercase(Locale.ROOT)
        val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val topHeaderCutoff = (screenHeight * 0.16f).toInt()

        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)

        val queryWords = searchQuery.lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .filter { it.length >= 3 }

        val candidateVideos = nodes.filter { node ->
            if (!node.isVisibleToUser) return@filter false
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            if (bounds.top < topHeaderCutoff || bounds.height() < 80 || bounds.width() < 200) {
                return@filter false
            }
            if (node.isEditable) return@filter false
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            val combined = "$text $desc".trim()
            val viewId = node.viewIdResourceName.orEmpty().lowercase(Locale.ROOT)

            if (combined.contains("Sponsored", ignoreCase = true) ||
                combined.contains("Ad ·", ignoreCase = true)
            ) {
                return@filter false
            }

            if (pkg.contains("youtube")) {
                node.isClickable && (
                    combined.length >= 12 ||
                        viewId.contains("video") ||
                        viewId.contains("thumbnail")
                    )
            } else {
                node.isClickable && (
                    combined.isNotBlank() ||
                        queryWords.any { combined.contains(it, ignoreCase = true) }
                    )
            }
        }

        for (candidate in candidateVideos) {
            if (clickNodeOrAncestor(candidate)) {
                return true
            }
        }
        return false
    }

    fun scrollScreen(directionUp: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val snapshot = captureScreenSnapshot()
        if (snapshot.isProtectedContext) return false

        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        val scrollable = nodes.firstOrNull { it.isScrollable && it.isVisibleToUser }
        if (scrollable != null) {
            val action = if (directionUp) {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            if (scrollable.performAction(action)) return true
        }

        // Gesture swipe fallback
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = if (directionUp) dm.heightPixels * 0.35f else dm.heightPixels * 0.72f
        val endY = if (directionUp) dm.heightPixels * 0.75f else dm.heightPixels * 0.30f
        return performSwipeGesture(cx, startY, cx, endY)
    }

    fun navigateBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun navigateHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    private fun collectNodes(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null || out.size >= 180) return
        out.add(node)
        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), out)
        }
    }

    private fun matchesQuery(node: AccessibilityNodeInfo, cleanQuery: String): Boolean {
        val t = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val d = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val id = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase(Locale.ROOT).orEmpty()
        return t.contains(cleanQuery) || d.contains(cleanQuery) || id == cleanQuery || id.contains(cleanQuery)
    }

    private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops < 5) {
            if (current.isClickable) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
            current = current.parent
            hops++
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            return performTapGesture(rect.exactCenterX(), rect.exactCenterY())
        }
        return false
    }

    private fun performTapGesture(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun performSwipeGesture(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }
}
