package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.minecraft.render.VoxelMeshBuilder
import com.example.minecraft.schematic.GmxBinaryStore
import com.example.minecraft.textures.BlockFace
import com.example.minecraft.textures.TexturePackManager
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.GmxSchematicTheme
import com.example.viewmodel.MainUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("GMX Schematic", appName)
    }

    @Test
    fun `import bedrock-samples style texture pack and resolve face textures`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = TexturePackManager(context)

        val topPng = createPng(android.graphics.Color.rgb(90, 180, 70))
        val sidePng = createPng(android.graphics.Color.rgb(120, 95, 65))
        val bottomPng = createPng(android.graphics.Color.rgb(134, 96, 67))

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("bedrock-samples/resource_pack/textures/blocks/grass_carried.png"))
                zos.write(topPng); zos.closeEntry()
                zos.putNextEntry(ZipEntry("bedrock-samples/resource_pack/textures/blocks/grass_side_carried.png"))
                zos.write(sidePng); zos.closeEntry()
                zos.putNextEntry(ZipEntry("bedrock-samples/resource_pack/textures/blocks/dirt.png"))
                zos.write(bottomPng); zos.closeEntry()
            }
        }.toByteArray()

        val count = manager.importTexturePack(ByteArrayInputStream(zipBytes)) { _, _ -> }
        assertEquals(3, count)

        val top = manager.getBlockFaceBitmap("minecraft:grass_block", BlockFace.TOP, 16)
        val side = manager.getBlockFaceBitmap("minecraft:grass_block", BlockFace.SIDE, 16)
        val bottom = manager.getBlockFaceBitmap("minecraft:grass_block", BlockFace.BOTTOM, 16)

        assertEquals(android.graphics.Color.rgb(90, 180, 70), top.getPixel(8, 8))
        assertEquals(android.graphics.Color.rgb(120, 95, 65), side.getPixel(8, 8))
        assertEquals(android.graphics.Color.rgb(134, 96, 67), bottom.getPixel(8, 8))

        // Unmatched block returns colored square without failing
        val fallback = manager.getBlockFaceBitmap("minecraft:modded_unknown_block", BlockFace.TOP, 16)
        assertNotNull(fallback)
        assertEquals(16, fallback.width)
    }

    @Test
    fun `voxel mesh builder supports strict layer-by-layer and full 3D hidden-face culling`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = TexturePackManager(context)
        val binFile = tempFolder.newFile("build.gmxbin")

        // 2x2x1 structure:
        // Layer 0: [stone, stone]
        // Layer 1: [cobblestone, air]
        val palette = listOf("minecraft:air", "minecraft:stone", "minecraft:cobblestone")
        val writer = GmxBinaryStore.Writer(binFile, width = 2, height = 2, length = 1, palette = palette)
        writer.writeLayer(intArrayOf(1, 1))
        writer.writeLayer(intArrayOf(2, 0))
        writer.close()

        // Layer 0 only: 2 adjacent stones -> 2 blocks, shared inner face culled = 10 quads (6+6 - 2)
        val layer0Mesh = VoxelMeshBuilder.buildMesh(
            binaryFile = binFile,
            texturePackManager = manager,
            singleLayerOnly = true,
            layerIndex = 0
        )
        assertEquals(2, layer0Mesh.renderedBlocks)
        assertEquals(10, layer0Mesh.quadCount)
        assertTrue(layer0Mesh.singleLayerOnly)

        // Layer 1 only: 1 cobblestone block -> 6 quads, Layer 0 hidden
        val layer1Mesh = VoxelMeshBuilder.buildMesh(
            binaryFile = binFile,
            texturePackManager = manager,
            singleLayerOnly = true,
            layerIndex = 1
        )
        assertEquals(1, layer1Mesh.renderedBlocks)
        assertEquals(6, layer1Mesh.quadCount)

        // Full 3D: 3 solid blocks; shared X face between stones (2 quads) + shared Y face at (0,0)-(0,1) (2 quads) culled = 18 - 4 = 14 quads
        val fullMesh = VoxelMeshBuilder.buildMesh(
            binaryFile = binFile,
            texturePackManager = manager,
            singleLayerOnly = false,
            layerIndex = 0
        )
        assertEquals(3, fullMesh.renderedBlocks)
        assertEquals(14, fullMesh.quadCount)
        assertFalse(fullMesh.singleLayerOnly)
    }

    @Test
    fun `animation preferences default to true and persist independently`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = UserPreferencesRepository(context)

        val initial = repo.preferencesFlow.first()
        assertTrue(initial.homeAnimationEnabled)
        assertTrue(initial.overlayAnimationEnabled)

        repo.setHomeAnimationEnabled(false)
        val afterHomeOff = repo.preferencesFlow.first()
        assertFalse(afterHomeOff.homeAnimationEnabled)
        assertTrue(afterHomeOff.overlayAnimationEnabled)

        repo.setOverlayAnimationEnabled(false)
        val afterBothOff = repo.preferencesFlow.first()
        assertFalse(afterBothOff.homeAnimationEnabled)
        assertFalse(afterBothOff.overlayAnimationEnabled)

        // Reset defaults
        repo.setHomeAnimationEnabled(true)
        repo.setOverlayAnimationEnabled(true)
    }

    @Test
    fun `settings screen toggles both animation switches independently`() {
        var homeAnim = true
        var overlayAnim = true

        composeTestRule.setContent {
            GmxSchematicTheme {
                SettingsScreen(
                    uiState = MainUiState(
                        preferences = UserPreferences(
                            homeAnimationEnabled = homeAnim,
                            overlayAnimationEnabled = overlayAnim
                        )
                    ),
                    onImportTexturePackClick = {},
                    onOverlayToggleChanged = {},
                    onToggleOverlayNow = {},
                    onHomeAnimationChanged = { homeAnim = it },
                    onOverlayAnimationChanged = { overlayAnim = it },
                    onThemeSelected = {},
                    onBlockSizeChanged = {},
                    onShowGridChanged = {},
                    onClearCacheClick = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_animation_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("overlay_animation_switch").performScrollTo().assertIsOn()

        composeTestRule.onNodeWithTag("home_animation_switch").performClick()
        assertFalse(homeAnim)
        assertTrue(overlayAnim)
    }

    private fun createPng(color: Int): ByteArray {
        return ByteArrayOutputStream().apply {
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(color)
            bmp.compress(Bitmap.CompressFormat.PNG, 100, this)
        }.toByteArray()
    }
}
