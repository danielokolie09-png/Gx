package com.example.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object OverlayStateBus {
    private val _isOverlayRunning = MutableStateFlow(false)
    val isOverlayRunning: StateFlow<Boolean> = _isOverlayRunning.asStateFlow()

    private val _externalLayerChange = MutableStateFlow<Pair<String, Int>?>(null)
    val externalLayerChange: StateFlow<Pair<String, Int>?> = _externalLayerChange.asStateFlow()

    fun setOverlayRunning(running: Boolean) {
        _isOverlayRunning.value = running
    }

    fun notifyLayerChangedFromOverlay(schematicId: String, layer: Int) {
        _externalLayerChange.value = schematicId to layer
    }
}
