package com.example.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.example.data.OrbState
import com.example.ui.theme.RadhaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

class RadhaFloatingOverlayManager(context: Context) {

    companion object {
        private const val TAG = "RadhaOverlayManager"
    }

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isAttached = false

    private val _state = MutableStateFlow(RadhaOverlayUiState())
    val state: StateFlow<RadhaOverlayUiState> = _state.asStateFlow()

    @Volatile
    var onOpenMainApp: (() -> Unit)? = null

    @Volatile
    var onCloseRequested: (() -> Unit)? = null

    @Volatile
    var onMicRequested: (() -> Unit)? = null

    @Volatile
    var onMinimizeRequested: (() -> Unit)? = null

    @Volatile
    var onExpandRequested: (() -> Unit)? = null

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(appContext)

    fun showExpanded(
        orbState: OrbState = OrbState.SPEAKING,
        statusText: String = "",
        transcriptPreview: String = ""
    ): Boolean {
        if (!canDrawOverlays()) return false
        _state.update {
            it.copy(
                mode = FloatingOverlayMode.EXPANDED,
                orbState = orbState,
                statusText = statusText,
                transcriptPreview = transcriptPreview
            )
        }
        runOnMain { attachOrResumeOverlay() }
        return true
    }

    fun showMinimized() {
        if (!canDrawOverlays()) return
        _state.update {
            it.copy(mode = FloatingOverlayMode.MINIMIZED)
        }
        runOnMain { attachOrResumeOverlay() }
    }

    fun updateStatus(
        orbState: OrbState? = null,
        statusText: String? = null,
        transcriptPreview: String? = null,
        rmsLevel: Float? = null
    ) {
        _state.update { current ->
            current.copy(
                orbState = orbState ?: current.orbState,
                statusText = statusText ?: current.statusText,
                transcriptPreview = transcriptPreview ?: current.transcriptPreview,
                rmsLevel = rmsLevel ?: current.rmsLevel
            )
        }
    }

    fun hide() {
        _state.value = RadhaOverlayUiState(mode = FloatingOverlayMode.HIDDEN)
        runOnMain {
            detachOverlayOnMain()
        }
    }

    fun destroy() {
        _state.value = RadhaOverlayUiState(mode = FloatingOverlayMode.HIDDEN)
        runOnMain {
            detachOverlayOnMain()
            lifecycleOwner?.onDestroy()
            lifecycleOwner = null
            composeView = null
            layoutParams = null
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun attachOrResumeOverlay() {
        if (!canDrawOverlays() || windowManager == null) return

        val (screenW, screenH) = getScreenDimensions()
        val density = appContext.resources.displayMetrics.density
        val defaultWidthPx = (204f * density).roundToInt()
        val defaultHeightPx = (275f * density).roundToInt()
        val marginEndPx = (14f * density).roundToInt()
        val marginBottomPx = (108f * density).roundToInt()

        if (layoutParams == null) {
            val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (screenW - defaultWidthPx - marginEndPx).coerceAtLeast(16)
                y = (screenH - defaultHeightPx - marginBottomPx).coerceAtLeast(80)
            }
        }

        if (lifecycleOwner == null) {
            lifecycleOwner = OverlayLifecycleOwner()
        }
        val owner = lifecycleOwner!!

        if (composeView == null) {
            composeView = ComposeView(appContext).apply {
                setBackgroundColor(Color.TRANSPARENT)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                owner.attachToView(this)
                setContent {
                    val uiState by state.collectAsState()
                    RadhaTheme {
                        if (uiState.mode != FloatingOverlayMode.HIDDEN) {
                            RadhaFloatingOverlayContent(
                                state = uiState,
                                onDrag = { dx, dy -> updateDragPositionOnMain(dx, dy) },
                                onAvatarTap = { onOpenMainApp?.invoke() },
                                onMinimize = {
                                    showMinimized()
                                    onMinimizeRequested?.invoke()
                                },
                                onExpand = {
                                    _state.update { it.copy(mode = FloatingOverlayMode.EXPANDED) }
                                    clampPositionOnMain()
                                    onExpandRequested?.invoke()
                                },
                                onClose = {
                                    onCloseRequested?.invoke() ?: hide()
                                },
                                onMicTap = { onMicRequested?.invoke() }
                            )
                        }
                    }
                }
            }
        }

        val view = composeView!!
        val params = layoutParams!!

        if (!isAttached) {
            try {
                owner.attachToView(view)
                owner.onStartAndResume()
                windowManager.addView(view, params)
                isAttached = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to attach floating overlay view", e)
            }
        } else {
            owner.onStartAndResume()
            clampPositionOnMain()
        }
    }

    private fun updateDragPositionOnMain(dx: Float, dy: Float) {
        val params = layoutParams ?: return
        val view = composeView ?: return
        if (!isAttached || windowManager == null) return

        val (screenW, screenH) = getScreenDimensions()
        val viewW = view.width.takeIf { it > 0 } ?: 220
        val viewH = view.height.takeIf { it > 0 } ?: 220

        val maxX = (screenW - viewW).coerceAtLeast(0)
        val maxY = (screenH - viewH).coerceAtLeast(0)

        params.x = (params.x + dx.roundToInt()).coerceIn(0, maxX)
        params.y = (params.y + dy.roundToInt()).coerceIn(0, maxY)

        try {
            windowManager.updateViewLayout(view, params)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update overlay drag layout", e)
        }
    }

    private fun clampPositionOnMain() {
        updateDragPositionOnMain(0f, 0f)
    }

    private fun detachOverlayOnMain() {
        val view = composeView
        lifecycleOwner?.onPauseAndStop()
        if (isAttached && view != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
                try {
                    windowManager.removeView(view)
                } catch (_: Exception) {
                }
            }
        }
        composeView = null
        isAttached = false
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager?.defaultDisplay?.getMetrics(metrics)
            (metrics.widthPixels.takeIf { it > 0 } ?: 1080) to
                (metrics.heightPixels.takeIf { it > 0 } ?: 2200)
        }
    }
}
