package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.minecraft.textures.TexturePackManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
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

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("GMX Schematic", appName)
    }

    @Test
    fun `import bedrock-samples style texture pack and resolve block bitmap`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = TexturePackManager(context)

        val pngBytes = ByteArrayOutputStream().apply {
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.rgb(120, 120, 120))
            bmp.compress(Bitmap.CompressFormat.PNG, 100, this)
        }.toByteArray()

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("bedrock-samples/resource_pack/textures/blocks/stone.png"))
                zos.write(pngBytes)
                zos.closeEntry()
            }
        }.toByteArray()

        val count = manager.importTexturePack(ByteArrayInputStream(zipBytes)) { _, _ -> }
        assertEquals(1, count)

        val resolved = manager.getBlockBitmap("minecraft:stone", 16)
        assertNotNull(resolved)
        assertEquals(16, resolved.width)
        assertEquals(16, resolved.height)

        // Unmatched block should still return a plain colored square without failing
        val fallback = manager.getBlockBitmap("minecraft:modded_unknown_block", 16)
        assertNotNull(fallback)
        assertEquals(16, fallback.width)
    }
}
