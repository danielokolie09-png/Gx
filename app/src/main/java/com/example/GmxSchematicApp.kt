package com.example

import android.app.Application
import com.example.data.SchematicRepository
import com.example.data.db.AppDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.minecraft.render.LayerRenderer
import com.example.minecraft.textures.TexturePackManager

class GmxSchematicApp : Application() {

    lateinit var repository: SchematicRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val database = AppDatabase.getInstance(this)
        val prefsRepo = UserPreferencesRepository(this)
        val texturePackManager = TexturePackManager(this)
        val layerRenderer = LayerRenderer(this, texturePackManager)
        repository = SchematicRepository(
            context = this,
            dao = database.schematicDao(),
            prefsRepo = prefsRepo,
            texturePackManager = texturePackManager,
            layerRenderer = layerRenderer
        )
    }
}
