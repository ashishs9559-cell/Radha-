package com.example.overlay

import com.example.data.OrbState

enum class FloatingOverlayMode {
    HIDDEN,
    EXPANDED,
    MINIMIZED
}

data class RadhaOverlayUiState(
    val mode: FloatingOverlayMode = FloatingOverlayMode.HIDDEN,
    val orbState: OrbState = OrbState.IDLE,
    val statusText: String = "",
    val transcriptPreview: String = "",
    val rmsLevel: Float = 0f
)
