package com.example.minecraft.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.LruCache
import com.example.minecraft.schematic.GmxBinaryStore
import com.example.minecraft.textures.TexturePackManager
import java.io.File
import java.io.FileOutputStream

class LayerRenderer(
    private val context: Context,
    private val texturePackManager: TexturePackManager
) {

    private val cacheRoot = File(context.cacheDir, "rendered_layers")
    private val memoryCache = object : LruCache<String, Bitmap>(6) {}

    private val gridPaint = Paint().apply {
        color = Color.argb(90, 20, 35, 25)
        strokeWidth = 1f
        style = Paint.Style.STROKE
        isAntiAlias = false
    }

    private val blockPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
    }

    fun renderLayer(
        schematicId: String,
        binaryFile: File,
        layerIndex: Int,
        desiredTilePx: Int,
        showGrid: Boolean,
        texturePackVersion: Long
    ): Bitmap {
        val header = GmxBinaryStore.readHeader(binaryFile)
        val clampedY = layerIndex.coerceIn(0, header.height - 1)
        val maxDim = maxOf(header.width, header.length).coerceAtLeast(1)
        // Guard against OOM / GPU texture limit on low-end phones for giant schematics
        val effectiveTilePx = minOf(desiredTilePx, maxOf(4, 2048 / maxDim))

        val cacheKey = "${schematicId}_y${clampedY}_s${effectiveTilePx}_g${if (showGrid) 1 else 0}_v${texturePackVersion}"
        memoryCache.get(cacheKey)?.let { if (!it.isRecycled) return it }

        val schematicCacheDir = File(cacheRoot, schematicId)
        val diskCacheFile = File(schematicCacheDir, "$cacheKey.png")
        if (diskCacheFile.exists()) {
            val cached = BitmapFactory.decodeFile(diskCacheFile.absolutePath)
            if (cached != null) {
                memoryCache.put(cacheKey, cached)
                return cached
            }
        }

        val indices = GmxBinaryStore.readLayer(binaryFile, header, clampedY)
        val imgWidth = header.width * effectiveTilePx
        val imgHeight = header.length * effectiveTilePx

        val bitmap = Bitmap.createBitmap(imgWidth, imgHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        for (z in 0 until header.length) {
            val rowBase = z * header.width
            val py = (z * effectiveTilePx).toFloat()
            for (x in 0 until header.width) {
                val paletteIdx = indices[rowBase + x]
                if (paletteIdx > 0 && paletteIdx < header.palette.size) {
                    val blockState = header.palette[paletteIdx]
                    val tileBmp = texturePackManager.getBlockBitmap(blockState, effectiveTilePx)
                    canvas.drawBitmap(tileBmp, (x * effectiveTilePx).toFloat(), py, blockPaint)
                }
            }
        }

        if (showGrid && effectiveTilePx >= 6) {
            for (x in 0..header.width) {
                val fx = (x * effectiveTilePx).toFloat().coerceAtMost(imgWidth - 0.5f)
                canvas.drawLine(fx, 0f, fx, imgHeight.toFloat(), gridPaint)
            }
            for (z in 0..header.length) {
                val fy = (z * effectiveTilePx).toFloat().coerceAtMost(imgHeight - 0.5f)
                canvas.drawLine(0f, fy, imgWidth.toFloat(), fy, gridPaint)
            }
        }

        try {
            schematicCacheDir.mkdirs()
            FileOutputStream(diskCacheFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
        } catch (_: Exception) {
            // Non-fatal if cache write fails
        }

        memoryCache.put(cacheKey, bitmap)
        return bitmap
    }

    fun deleteCacheForSchematic(schematicId: String) {
        val dir = File(cacheRoot, schematicId)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        memoryCache.evictAll()
    }

    fun clearAllCache() {
        if (cacheRoot.exists()) {
            cacheRoot.deleteRecursively()
        }
        memoryCache.evictAll()
    }

    fun getCacheSizeBytes(): Long {
        if (!cacheRoot.exists()) return 0L
        return cacheRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
