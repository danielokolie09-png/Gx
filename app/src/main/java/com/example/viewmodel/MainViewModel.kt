package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GmxSchematicApp
import com.example.data.SchematicRepository
import com.example.data.db.SchematicEntity
import com.example.data.prefs.UserPreferences
import com.example.minecraft.render.VoxelMeshData
import com.example.overlay.OverlayStateBus
import com.example.overlay.SchematicOverlayService
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val preferences: UserPreferences = UserPreferences(),
    val librarySchematics: List<SchematicEntity> = emptyList(),
    val activeSchematic: SchematicEntity? = null,
    val currentLayer: Int = 0,
    val isLayerByLayerMode: Boolean = true,
    val mesh3DData: VoxelMeshData? = null,
    val isImportingSchematic: Boolean = false,
    val schematicProgress: Float = 0f,
    val schematicProgressLabel: String = "",
    val isImportingTextures: Boolean = false,
    val textureProgress: Float = 0f,
    val textureProgressLabel: String = "",
    val isRenderingLayer: Boolean = false,
    val cacheSizeBytes: Long = 0L,
    val hasOverlayPermission: Boolean = false,
    val isOverlayRunning: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: SchematicRepository = (application as GmxSchematicApp).repository

    private val _uiState = MutableStateFlow(
        MainUiState(hasOverlayPermission = Settings.canDrawOverlays(application))
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val isLayerModeFlow = MutableStateFlow(true)
    private var meshJob: Job? = null
    private var lastMeshKey: String? = null

    init {
        observeData()
        refreshCacheSize()
    }

    private fun observeData() {
        viewModelScope.launch {
            combine(
                repository.preferences,
                repository.librarySchematics,
                OverlayStateBus.isOverlayRunning,
                isLayerModeFlow
            ) { prefs, list, overlayRunning, layerMode ->
                Quad(prefs, list, overlayRunning, layerMode)
            }.collect { (prefs, list, overlayRunning, layerMode) ->
                val active = prefs.activeSchematicId?.let { id ->
                    list.firstOrNull { it.id == id }
                }
                val clampedLayer = if (active != null && active.height > 0) {
                    prefs.activeLayer.coerceIn(0, active.height - 1)
                } else {
                    0
                }

                _uiState.update {
                    it.copy(
                        preferences = prefs,
                        librarySchematics = list,
                        activeSchematic = active,
                        currentLayer = clampedLayer,
                        isLayerByLayerMode = layerMode,
                        isOverlayRunning = overlayRunning
                    )
                }

                if (active != null) {
                    val effectiveLayerPart = if (layerMode) clampedLayer else -1
                    val meshKey = "${active.id}_${layerMode}_${effectiveLayerPart}_${prefs.texturePackVersion}"
                    if (meshKey != lastMeshKey) {
                        lastMeshKey = meshKey
                        buildMeshInternal(active, layerMode, clampedLayer)
                    }
                } else {
                    lastMeshKey = null
                    _uiState.update { it.copy(mesh3DData = null, isRenderingLayer = false) }
                }
            }
        }
    }

    private fun buildMeshInternal(
        schematic: SchematicEntity,
        singleLayerOnly: Boolean,
        layer: Int
    ) {
        meshJob?.cancel()
        meshJob = viewModelScope.launch {
            _uiState.update { it.copy(isRenderingLayer = true) }
            try {
                val mesh = repository.build3DMeshForSchematic(
                    schematic = schematic,
                    singleLayerOnly = singleLayerOnly,
                    layerIndex = layer
                )
                _uiState.update {
                    it.copy(
                        mesh3DData = mesh,
                        isRenderingLayer = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRenderingLayer = false,
                        errorMessage = e.message ?: "Failed to build 3D mesh"
                    )
                }
            }
        }
    }

    fun importSchematic(uri: Uri) {
        if (_uiState.value.isImportingSchematic) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingSchematic = true,
                    schematicProgress = 0.05f,
                    schematicProgressLabel = "Opening file…",
                    errorMessage = null
                )
            }
            try {
                val entity = repository.importSchematic(uri) { progress, label ->
                    _uiState.update {
                        it.copy(
                            schematicProgress = progress,
                            schematicProgressLabel = label
                        )
                    }
                }
                lastMeshKey = null
                _uiState.update {
                    it.copy(
                        isImportingSchematic = false,
                        schematicProgress = 1f,
                        schematicProgressLabel = "",
                        statusMessage = "Loaded ${entity.fileName} (${entity.width}×${entity.height}×${entity.length})"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isImportingSchematic = false,
                        schematicProgress = 0f,
                        schematicProgressLabel = "",
                        errorMessage = e.message ?: "Could not import schematic file"
                    )
                }
            }
        }
    }

    fun importTexturePack(uri: Uri) {
        if (_uiState.value.isImportingTextures) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingTextures = true,
                    textureProgress = 0.05f,
                    textureProgressLabel = "Reading pack archive…",
                    errorMessage = null
                )
            }
            try {
                val (name, count) = repository.importTexturePack(uri) { progress, label ->
                    _uiState.update {
                        it.copy(
                            textureProgress = progress,
                            textureProgressLabel = label
                        )
                    }
                }
                lastMeshKey = null
                _uiState.update {
                    it.copy(
                        isImportingTextures = false,
                        textureProgress = 1f,
                        textureProgressLabel = "",
                        statusMessage = "Imported $name ($count textures)"
                    )
                }
                refreshCacheSize()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isImportingTextures = false,
                        textureProgress = 0f,
                        textureProgressLabel = "",
                        errorMessage = e.message ?: "Could not import texture pack"
                    )
                }
            }
        }
    }

    fun setLayerByLayerMode(enabled: Boolean) {
        isLayerModeFlow.value = enabled
    }

    fun stepLayer(delta: Int) {
        val schematic = _uiState.value.activeSchematic ?: return
        if (!isLayerModeFlow.value) {
            isLayerModeFlow.value = true
        }
        val maxLayer = (schematic.height - 1).coerceAtLeast(0)
        val next = (_uiState.value.currentLayer + delta).coerceIn(0, maxLayer)
        if (next == _uiState.value.currentLayer) return
        viewModelScope.launch {
            repository.saveActiveLayer(schematic.id, next)
        }
    }

    fun openFromLibrary(schematic: SchematicEntity) {
        viewModelScope.launch {
            lastMeshKey = null
            repository.selectActiveSchematic(schematic)
        }
    }

    fun deleteSchematic(schematic: SchematicEntity) {
        viewModelScope.launch {
            repository.deleteSchematic(schematic)
            refreshCacheSize()
            _uiState.update { it.copy(statusMessage = "Deleted ${schematic.fileName}") }
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            repository.prefsRepo.setThemeMode(mode)
        }
    }

    fun setBlockSizePx(sizePx: Int) {
        viewModelScope.launch {
            repository.prefsRepo.setBlockSizePx(sizePx)
        }
    }

    fun setShowBlockGrid(show: Boolean) {
        viewModelScope.launch {
            repository.prefsRepo.setShowBlockGrid(show)
        }
    }

    fun setHomeAnimationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.prefsRepo.setHomeAnimationEnabled(enabled)
        }
    }

    fun setOverlayAnimationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.prefsRepo.setOverlayAnimationEnabled(enabled)
        }
    }

    fun refreshOverlayPermission(autoStartIfPending: Boolean = false) {
        val app = getApplication<Application>()
        val granted = Settings.canDrawOverlays(app)
        _uiState.update { it.copy(hasOverlayPermission = granted) }
        if (granted && autoStartIfPending) {
            viewModelScope.launch {
                repository.prefsRepo.setOverlayEnabled(true)
                SchematicOverlayService.start(app)
            }
        } else if (!granted && _uiState.value.preferences.overlayEnabled) {
            viewModelScope.launch {
                repository.prefsRepo.setOverlayEnabled(false)
                SchematicOverlayService.stop(app)
            }
        }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            repository.prefsRepo.setOverlayEnabled(enabled)
            if (enabled && Settings.canDrawOverlays(app)) {
                SchematicOverlayService.start(app)
            } else {
                SchematicOverlayService.stop(app)
            }
        }
    }

    fun toggleOverlayRunning() {
        val app = getApplication<Application>()
        if (!Settings.canDrawOverlays(app)) return
        if (_uiState.value.isOverlayRunning) {
            SchematicOverlayService.stop(app)
        } else {
            SchematicOverlayService.start(app)
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearRenderCache()
            lastMeshKey = null
            refreshCacheSize()
            _uiState.update { it.copy(statusMessage = "Rendered layer cache cleared") }
            val active = _uiState.value.activeSchematic
            if (active != null) {
                buildMeshInternal(active, _uiState.value.isLayerByLayerMode, _uiState.value.currentLayer)
            }
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val size = repository.getCacheSizeBytes()
            _uiState.update { it.copy(cacheSizeBytes = size) }
        }
    }

    fun dismissMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
