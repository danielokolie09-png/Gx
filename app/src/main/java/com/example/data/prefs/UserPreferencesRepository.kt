package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "gmx_settings")

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.WHITE,
    val blockSizePx: Int = 16,
    val showBlockGrid: Boolean = true,
    val overlayEnabled: Boolean = false,
    val homeAnimationEnabled: Boolean = true,
    val overlayAnimationEnabled: Boolean = true,
    val texturePackName: String? = null,
    val texturePackCount: Int = 0,
    val texturePackVersion: Long = 0L,
    val activeSchematicId: String? = null,
    val activeLayer: Int = 0
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val APP_THEME = stringPreferencesKey("app_theme")
        val BLOCK_SIZE_PX = intPreferencesKey("block_size_px")
        val SHOW_BLOCK_GRID = booleanPreferencesKey("show_block_grid")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val HOME_ANIMATION_ENABLED = booleanPreferencesKey("home_animation_enabled")
        val OVERLAY_ANIMATION_ENABLED = booleanPreferencesKey("overlay_animation_enabled")
        val TEXTURE_PACK_NAME = stringPreferencesKey("texture_pack_name")
        val TEXTURE_PACK_COUNT = intPreferencesKey("texture_pack_count")
        val TEXTURE_PACK_VERSION = longPreferencesKey("texture_pack_version")
        val ACTIVE_SCHEMATIC_ID = stringPreferencesKey("active_schematic_id")
        val ACTIVE_LAYER = intPreferencesKey("active_layer")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            themeMode = AppThemeMode.fromKey(prefs[Keys.APP_THEME]),
            blockSizePx = (prefs[Keys.BLOCK_SIZE_PX] ?: 16).coerceIn(8, 32),
            showBlockGrid = prefs[Keys.SHOW_BLOCK_GRID] ?: true,
            overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: false,
            homeAnimationEnabled = prefs[Keys.HOME_ANIMATION_ENABLED] ?: true,
            overlayAnimationEnabled = prefs[Keys.OVERLAY_ANIMATION_ENABLED] ?: true,
            texturePackName = prefs[Keys.TEXTURE_PACK_NAME],
            texturePackCount = prefs[Keys.TEXTURE_PACK_COUNT] ?: 0,
            texturePackVersion = prefs[Keys.TEXTURE_PACK_VERSION] ?: 0L,
            activeSchematicId = prefs[Keys.ACTIVE_SCHEMATIC_ID],
            activeLayer = prefs[Keys.ACTIVE_LAYER] ?: 0
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.APP_THEME] = mode.key }
    }

    suspend fun setBlockSizePx(sizePx: Int) {
        context.dataStore.edit { it[Keys.BLOCK_SIZE_PX] = sizePx.coerceIn(8, 32) }
    }

    suspend fun setShowBlockGrid(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_BLOCK_GRID] = show }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun setHomeAnimationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HOME_ANIMATION_ENABLED] = enabled }
    }

    suspend fun setOverlayAnimationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OVERLAY_ANIMATION_ENABLED] = enabled }
    }

    suspend fun setTexturePackInfo(name: String?, count: Int, version: Long) {
        context.dataStore.edit { prefs ->
            if (name == null) {
                prefs.remove(Keys.TEXTURE_PACK_NAME)
            } else {
                prefs[Keys.TEXTURE_PACK_NAME] = name
            }
            prefs[Keys.TEXTURE_PACK_COUNT] = count
            prefs[Keys.TEXTURE_PACK_VERSION] = version
        }
    }

    suspend fun setActiveSchematic(schematicId: String?, layer: Int) {
        context.dataStore.edit { prefs ->
            if (schematicId == null) {
                prefs.remove(Keys.ACTIVE_SCHEMATIC_ID)
            } else {
                prefs[Keys.ACTIVE_SCHEMATIC_ID] = schematicId
            }
            prefs[Keys.ACTIVE_LAYER] = layer
        }
    }

    suspend fun setActiveLayer(layer: Int) {
        context.dataStore.edit { it[Keys.ACTIVE_LAYER] = layer }
    }
}
