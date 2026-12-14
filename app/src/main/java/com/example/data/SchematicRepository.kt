package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.db.SchematicDao
import com.example.data.db.SchematicEntity
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.minecraft.render.LayerRenderer
import com.example.minecraft.render.VoxelMeshBuilder
import com.example.minecraft.render.VoxelMeshData
import com.example.minecraft.schematic.SchematicParser
import com.example.minecraft.textures.TexturePackManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class SchematicRepository(
    private val context: Context,
    private val dao: SchematicDao,
    val prefsRepo: UserPreferencesRepository,
    val texturePackManager: TexturePackManager,
    val layerRenderer: LayerRenderer
) {
    private val schematicsDir: File = File(context.filesDir, "schematics").apply { mkdirs() }

    val librarySchematics: Flow<List<SchematicEntity>> = dao.observeAll()
    val preferences: Flow<UserPreferences> = prefsRepo.preferencesFlow

    suspend fun importSchematic(
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): SchematicEntity = withContext(Dispatchers.IO) {
        val displayName = resolveFileName(uri) ?: "schematic_${System.currentTimeMillis()}.mcstructure"
        val id = UUID.randomUUID().toString()
        val binaryFileName = "$id.gmxbin"
        val outputFile = File(schematicsDir, binaryFileName)

        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Cannot open selected file")
            val meta = stream.use { input ->
                SchematicParser.parseAndStore(input, displayName, outputFile, onProgress)
            }

            val entity = SchematicEntity(
                id = id,
                fileName = displayName,
                format = meta.format.displayLabel,
                width = meta.width,
                height = meta.height,
                length = meta.length,
                nonAirBlocks = meta.nonAirBlocks,
                importedAt = System.currentTimeMillis(),
                binaryFileName = binaryFileName,
                lastLayer = 0
            )
            dao.insert(entity)
            prefsRepo.setActiveSchematic(entity.id, 0)
            entity
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            throw e
        }
    }

    suspend fun importTexturePack(
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): Pair<String, Int> = withContext(Dispatchers.IO) {
        val packName = resolveFileName(uri) ?: "Custom Texture Pack"
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open selected texture pack")
        val count = stream.use { input ->
            texturePackManager.importTexturePack(input, onProgress)
        }
        val version = System.currentTimeMillis()
        prefsRepo.setTexturePackInfo(packName, count, version)
        layerRenderer.clearAllCache()
        packName to count
    }

    suspend fun getSchematicById(id: String): SchematicEntity? = withContext(Dispatchers.IO) {
        dao.getById(id)
    }

    suspend fun renderLayerForSchematic(
        schematic: SchematicEntity,
        layerIndex: Int,
        prefs: UserPreferences? = null
    ): Bitmap = withContext(Dispatchers.IO) {
        val activePrefs = prefs ?: prefsRepo.preferencesFlow.first()
        val binaryFile = File(schematicsDir, schematic.binaryFileName)
        if (!binaryFile.exists()) {
            throw IllegalStateException("Schematic data file missing from device storage")
        }
        layerRenderer.renderLayer(
            schematicId = schematic.id,
            binaryFile = binaryFile,
            layerIndex = layerIndex,
            desiredTilePx = activePrefs.blockSizePx,
            showGrid = activePrefs.showBlockGrid,
            texturePackVersion = activePrefs.texturePackVersion
        )
    }

    suspend fun build3DMeshForSchematic(
        schematic: SchematicEntity,
        singleLayerOnly: Boolean,
        layerIndex: Int
    ): VoxelMeshData = withContext(Dispatchers.Default) {
        val binaryFile = File(schematicsDir, schematic.binaryFileName)
        if (!binaryFile.exists()) {
            throw IllegalStateException("Schematic data file missing from device storage")
        }
        VoxelMeshBuilder.buildMesh(
            binaryFile = binaryFile,
            texturePackManager = texturePackManager,
            singleLayerOnly = singleLayerOnly,
            layerIndex = layerIndex
        )
    }

    suspend fun saveActiveLayer(schematicId: String, layer: Int) {
        withContext(Dispatchers.IO) {
            dao.updateLastLayer(schematicId, layer)
            prefsRepo.setActiveLayer(layer)
        }
    }

    suspend fun selectActiveSchematic(schematic: SchematicEntity) {
        withContext(Dispatchers.IO) {
            val layer = schematic.lastLayer.coerceIn(0, (schematic.height - 1).coerceAtLeast(0))
            prefsRepo.setActiveSchematic(schematic.id, layer)
        }
    }

    suspend fun deleteSchematic(schematic: SchematicEntity) {
        withContext(Dispatchers.IO) {
            dao.deleteById(schematic.id)
            val file = File(schematicsDir, schematic.binaryFileName)
            if (file.exists()) file.delete()
            layerRenderer.deleteCacheForSchematic(schematic.id)
            val prefs = prefsRepo.preferencesFlow.first()
            if (prefs.activeSchematicId == schematic.id) {
                prefsRepo.setActiveSchematic(null, 0)
            }
        }
    }

    suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        layerRenderer.getCacheSizeBytes()
    }

    suspend fun clearRenderCache() = withContext(Dispatchers.IO) {
        layerRenderer.clearAllCache()
    }

    private fun resolveFileName(uri: Uri): String? {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx)
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
