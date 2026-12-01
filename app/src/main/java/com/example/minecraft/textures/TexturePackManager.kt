package com.example.minecraft.textures

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.util.LruCache
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

class TexturePackManager(private val context: Context) {

    private val packRootDir: File = File(context.filesDir, "texture_pack")
    private val texturesDir: File = File(packRootDir, "textures")
    private val indexFile: File = File(packRootDir, "texture_index.json")

    // Normalized key -> relative path inside texturesDir
    @Volatile
    private var textureIndex: Map<String, String> = emptyMap()

    // terrain_texture.json key -> relative texture path
    @Volatile
    private var terrainTextureMap: Map<String, String> = emptyMap()

    // blocks.json block -> texture key
    @Volatile
    private var blocksJsonMap: Map<String, String> = emptyMap()

    private val scaledBitmapCache = object : LruCache<String, Bitmap>(256) {}
    private val solidColorCache = HashMap<Int, Bitmap>()

    init {
        loadSavedIndex()
    }

    @Synchronized
    fun loadSavedIndex() {
        if (!indexFile.exists()) {
            textureIndex = emptyMap()
            terrainTextureMap = emptyMap()
            blocksJsonMap = emptyMap()
            return
        }
        try {
            val json = JSONObject(indexFile.readText())
            val filesObj = json.optJSONObject("files") ?: JSONObject()
            val filesMap = HashMap<String, String>(filesObj.length())
            val fileKeys = filesObj.keys()
            while (fileKeys.hasNext()) {
                val k = fileKeys.next()
                filesMap[k] = filesObj.getString(k)
            }

            val terrainObj = json.optJSONObject("terrain") ?: JSONObject()
            val terrainMap = HashMap<String, String>(terrainObj.length())
            val tKeys = terrainObj.keys()
            while (tKeys.hasNext()) {
                val k = tKeys.next()
                terrainMap[k] = terrainObj.getString(k)
            }

            val blocksObj = json.optJSONObject("blocks") ?: JSONObject()
            val bMap = HashMap<String, String>(blocksObj.length())
            val bKeys = blocksObj.keys()
            while (bKeys.hasNext()) {
                val k = bKeys.next()
                bMap[k] = blocksObj.getString(k)
            }

            textureIndex = filesMap
            terrainTextureMap = terrainMap
            blocksJsonMap = bMap
        } catch (_: Exception) {
            textureIndex = emptyMap()
        }
    }

    fun importTexturePack(
        inputStream: InputStream,
        onProgress: (Float, String) -> Unit
    ): Int {
        onProgress(0.05f, "Preparing storage…")
        if (packRootDir.exists()) {
            packRootDir.deleteRecursively()
        }
        texturesDir.mkdirs()

        val filesMap = HashMap<String, String>()
        var terrainJsonText: String? = null
        var blocksJsonText: String? = null
        var extractedCount = 0

        val buf = ByteArray(16 * 1024)
        ZipInputStream(BufferedInputStream(inputStream, 32 * 1024)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normalizedPath = entry.name.replace('\\', '/').lowercase()
                    when {
                        normalizedPath.endsWith("terrain_texture.json") -> {
                            terrainJsonText = zis.readBytes().toString(Charsets.UTF_8)
                        }
                        normalizedPath.endsWith("/blocks.json") || normalizedPath == "blocks.json" -> {
                            blocksJsonText = zis.readBytes().toString(Charsets.UTF_8)
                        }
                        normalizedPath.endsWith(".png") -> {
                            val relPath = extractRelativeTexturePath(normalizedPath)
                            if (relPath != null) {
                                val outFile = File(texturesDir, relPath)
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val r = zis.read(buf)
                                        if (r <= 0) break
                                        fos.write(buf, 0, r)
                                    }
                                }
                                val baseKey = relPath.substringAfterLast('/').removeSuffix(".png")
                                // Prefer blocks/ textures over items/ if duplicate baseKey
                                if (!filesMap.containsKey(baseKey) || relPath.startsWith("blocks/")) {
                                    filesMap[baseKey] = relPath
                                }
                                filesMap[relPath.removeSuffix(".png")] = relPath
                                extractedCount++
                                if (extractedCount % 40 == 0) {
                                    val approxProgress = (0.1f + (extractedCount.coerceAtMost(1200) / 1200f) * 0.75f)
                                    onProgress(approxProgress, "Extracted $extractedCount textures…")
                                }
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (extractedCount == 0) {
            throw IllegalArgumentException(
                "No PNG textures found. Select a Bedrock .mcpack/.zip containing a textures/ folder."
            )
        }

        onProgress(0.9f, "Indexing block textures…")
        val terrainMap = parseTerrainTextureJson(terrainJsonText)
        val bMap = parseBlocksJson(blocksJsonText)

        val rootJson = JSONObject().apply {
            put("files", JSONObject(filesMap as Map<*, *>))
            put("terrain", JSONObject(terrainMap as Map<*, *>))
            put("blocks", JSONObject(bMap as Map<*, *>))
        }
        indexFile.writeText(rootJson.toString())

        synchronized(this) {
            textureIndex = filesMap
            terrainTextureMap = terrainMap
            blocksJsonMap = bMap
            scaledBitmapCache.evictAll()
        }

        onProgress(1.0f, "Imported $extractedCount textures")
        return extractedCount
    }

    private fun extractRelativeTexturePath(zipPath: String): String? {
        // Support Mojang bedrock-samples (resource_pack/textures/blocks/...),
        // standard Bedrock packs (textures/blocks/...), and Java packs (assets/minecraft/textures/block/...)
        val bedrockIdx = zipPath.indexOf("textures/blocks/")
        if (bedrockIdx >= 0) {
            return zipPath.substring(bedrockIdx + "textures/".length)
        }
        val genericTexturesIdx = zipPath.indexOf("textures/")
        if (genericTexturesIdx >= 0) {
            val sub = zipPath.substring(genericTexturesIdx + "textures/".length)
            // Keep blocks and relevant environment/entity textures; skip ui/font noise to keep storage fast
            if (sub.startsWith("blocks/") || sub.startsWith("block/") || !sub.contains('/')) {
                return sub
            }
            return null
        }
        val javaBlockIdx = zipPath.indexOf("assets/minecraft/textures/block/")
        if (javaBlockIdx >= 0) {
            return "blocks/" + zipPath.substring(javaBlockIdx + "assets/minecraft/textures/block/".length)
        }
        return null
    }

    private fun parseTerrainTextureJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = HashMap<String, String>()
        try {
            val root = JSONObject(raw)
            val data = root.optJSONObject("texture_data") ?: return emptyMap()
            val keys = data.keys()
            while (keys.hasNext()) {
                val key = keys.next().lowercase()
                val entry = data.optJSONObject(key) ?: continue
                val texturesVal = entry.opt("textures") ?: continue
                val firstPath = when (texturesVal) {
                    is String -> texturesVal
                    is org.json.JSONArray -> {
                        val first = texturesVal.opt(0)
                        when (first) {
                            is String -> first
                            is JSONObject -> first.optString("path", "")
                            else -> ""
                        }
                    }
                    is JSONObject -> texturesVal.optString("path", "")
                    else -> ""
                }
                if (firstPath.isNotBlank()) {
                    val cleaned = firstPath.replace('\\', '/')
                        .lowercase()
                        .removePrefix("textures/")
                        .removeSuffix(".png")
                    result[key] = cleaned
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun parseBlocksJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = HashMap<String, String>()
        try {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val blockKey = keys.next().lowercase().removePrefix("minecraft:")
                if (blockKey == "format_version") continue
                val obj = root.optJSONObject(blockKey) ?: continue
                val textures = obj.opt("textures")
                val texName = when (textures) {
                    is String -> textures
                    is JSONObject -> textures.optString("up")
                        .ifBlank { textures.optString("side") }
                        .ifBlank { textures.optString("down") }
                    else -> ""
                }
                if (texName.isNotBlank()) {
                    result[blockKey] = texName.lowercase()
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun getBlockBitmap(blockState: String, tilePx: Int): Bitmap {
        val cacheKey = "${blockState}@$tilePx"
        scaledBitmapCache.get(cacheKey)?.let { return it }

        val resolvedPath = resolveTextureRelativePath(blockState)
        if (resolvedPath != null) {
            val file = File(texturesDir, resolvedPath)
            if (file.exists()) {
                val decoded = decodeAndScaleTexture(file, blockState, tilePx)
                if (decoded != null) {
                    scaledBitmapCache.put(cacheKey, decoded)
                    return decoded
                }
            }
        }

        // Fallback: plain colored square for unmatched blocks or when no texture pack is loaded
        val color = BlockColorPalette.colorForBlock(blockState)
        val fallback = getOrCreateSolidColorBitmap(color, tilePx)
        return fallback
    }

    private fun decodeAndScaleTexture(file: File, blockState: String, tilePx: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            // Animated strip textures in Minecraft are vertical (e.g. 16x512). Crop top square frame!
            val square = if (raw.height > raw.width && raw.width > 0) {
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.width).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
            val scaled = if (square.width != tilePx || square.height != tilePx) {
                Bitmap.createScaledBitmap(square, tilePx, tilePx, false).also {
                    if (it !== square) square.recycle()
                }
            } else {
                square
            }

            if (shouldTintFoliage(file.name, blockState, scaled)) {
                tintBitmap(scaled, Color.rgb(124, 189, 107)).also {
                    scaled.recycle()
                }
            } else {
                scaled
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun shouldTintFoliage(fileName: String, blockState: String, bmp: Bitmap): Boolean {
        val lower = fileName.lowercase()
        val isGrassOrLeaves = ("grass_top" in lower || "leaves" in lower || "foliage" in lower) &&
            "carried" !in lower
        if (!isGrassOrLeaves) return false
        // Only tint if texture is actually grayscale (like Mojang bedrock-samples grass_top.png)
        val px = bmp.getPixel(bmp.width / 2, bmp.height / 2)
        val r = Color.red(px)
        val g = Color.green(px)
        val b = Color.blue(px)
        return kotlin.math.abs(r - g) <= 6 && kotlin.math.abs(g - b) <= 6
    }

    private fun tintBitmap(src: Bitmap, tintColor: Int): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            colorFilter = LightingColorFilter(tintColor, 0)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun getOrCreateSolidColorBitmap(color: Int, tilePx: Int): Bitmap {
        val key = color xor (tilePx shl 16)
        synchronized(solidColorCache) {
            solidColorCache[key]?.let { return it }
            val bmp = Bitmap.createBitmap(tilePx, tilePx, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(color)
            if (solidColorCache.size > 256) solidColorCache.clear()
            solidColorCache[key] = bmp
            return bmp
        }
    }

    private fun resolveTextureRelativePath(blockState: String): String? {
        if (textureIndex.isEmpty()) return null

        val baseName = blockState.substringBefore('[').removePrefix("minecraft:").lowercase()
        val props = BlockColorPalette.parseProps(blockState)

        val candidates = LinkedHashSet<String>()

        // 1. Property-aware Bedrock/Java candidate names
        val color = props["color"]
        val wood = props["wood_type"] ?: props["old_log_type"] ?: props["new_log_type"]
        val stoneType = props["stone_type"]

        if (color != null) {
            when {
                "wool" in baseName -> {
                    candidates.add("wool_colored_$color")
                    candidates.add("${color}_wool")
                }
                "concrete_powder" in baseName -> {
                    candidates.add("concrete_powder_$color")
                    candidates.add("${color}_concrete_powder")
                }
                "concrete" in baseName -> {
                    candidates.add("concrete_$color")
                    candidates.add("${color}_concrete")
                }
                "stained_glass" in baseName -> {
                    candidates.add("glass_$color")
                    candidates.add("${color}_stained_glass")
                }
                "terracotta" in baseName || "stained_hardened_clay" in baseName -> {
                    candidates.add("hardened_clay_stained_$color")
                    candidates.add("${color}_terracotta")
                }
                "carpet" in baseName -> {
                    candidates.add("wool_colored_$color")
                    candidates.add("${color}_carpet")
                }
            }
        }

        if (wood != null) {
            when {
                "plank" in baseName -> {
                    candidates.add("planks_$wood")
                    candidates.add("${wood}_planks")
                }
                "log" in baseName -> {
                    candidates.add("log_${wood}_top")
                    candidates.add("${wood}_log_top")
                    candidates.add("log_$wood")
                    candidates.add("${wood}_log")
                }
                "leaves" in baseName -> {
                    candidates.add("leaves_$wood")
                    candidates.add("${wood}_leaves")
                }
            }
        }

        if (stoneType != null) {
            candidates.add("stone_$stoneType")
            candidates.add(stoneType)
        }

        // 2. Direct & top-face preferences for top-down layer view
        when (baseName) {
            "grass_block", "grass" -> {
                candidates.add("grass_carried")
                candidates.add("grass_top")
                candidates.add("grass_block_top")
            }
            "oak_planks" -> { candidates.add("planks_oak"); candidates.add("oak_planks") }
            "spruce_planks" -> { candidates.add("planks_spruce"); candidates.add("spruce_planks") }
            "birch_planks" -> { candidates.add("planks_birch"); candidates.add("birch_planks") }
            "jungle_planks" -> { candidates.add("planks_jungle"); candidates.add("jungle_planks") }
            "acacia_planks" -> { candidates.add("planks_acacia"); candidates.add("acacia_planks") }
            "dark_oak_planks" -> { candidates.add("planks_big_oak"); candidates.add("dark_oak_planks") }
            "bricks", "brick_block" -> { candidates.add("brick"); candidates.add("bricks") }
            "stone_bricks", "stonebrick" -> { candidates.add("stonebrick"); candidates.add("stone_bricks") }
            "mossy_stone_bricks" -> { candidates.add("stonebrick_mossy"); candidates.add("mossy_stone_bricks") }
            "cracked_stone_bricks" -> { candidates.add("stonebrick_cracked"); candidates.add("cracked_stone_bricks") }
            "quartz_block" -> { candidates.add("quartz_block_top"); candidates.add("quartz_block") }
            "crafting_table" -> { candidates.add("crafting_table_top"); candidates.add("crafting_table") }
            "furnace" -> { candidates.add("furnace_top"); candidates.add("furnace_front_off") }
            "tnt" -> { candidates.add("tnt_top"); candidates.add("tnt_side") }
            "bookshelf" -> { candidates.add("bookshelf"); candidates.add("planks_oak") }
            "sandstone" -> { candidates.add("sandstone_top"); candidates.add("sandstone_normal") }
            "red_sandstone" -> { candidates.add("red_sandstone_top"); candidates.add("red_sandstone_normal") }
            "water", "flowing_water" -> { candidates.add("water_still"); candidates.add("water_placeholder") }
            "lava", "flowing_lava" -> { candidates.add("lava_still"); candidates.add("lava_placeholder") }
            "terracotta", "hardened_clay" -> { candidates.add("hardened_clay"); candidates.add("terracotta") }
            "pumpkin" -> { candidates.add("pumpkin_top"); candidates.add("pumpkin_side") }
            "jack_o_lantern", "lit_pumpkin" -> { candidates.add("pumpkin_face_on"); candidates.add("pumpkin_top") }
            "melon", "melon_block" -> { candidates.add("melon_top"); candidates.add("melon_side") }
            "hay_block" -> { candidates.add("hay_block_top"); candidates.add("hay_block_side") }
            "bone_block" -> { candidates.add("bone_block_top"); candidates.add("bone_block_side") }
        }

        // Handle Java dye_wool -> wool_colored_dye, dye_concrete -> concrete_dye, etc.
        if (baseName.endsWith("_wool")) {
            val d = baseName.removeSuffix("_wool")
            candidates.add("wool_colored_$d")
        } else if (baseName.endsWith("_concrete")) {
            val d = baseName.removeSuffix("_concrete")
            candidates.add("concrete_$d")
        } else if (baseName.endsWith("_concrete_powder")) {
            val d = baseName.removeSuffix("_concrete_powder")
            candidates.add("concrete_powder_$d")
        } else if (baseName.endsWith("_stained_glass")) {
            val d = baseName.removeSuffix("_stained_glass")
            candidates.add("glass_$d")
        } else if (baseName.endsWith("_terracotta")) {
            val d = baseName.removeSuffix("_terracotta")
            candidates.add("hardened_clay_stained_$d")
        } else if (baseName.endsWith("_log")) {
            val w = baseName.removeSuffix("_log")
            val bedrockWood = if (w == "dark_oak") "big_oak" else w
            candidates.add("log_${bedrockWood}_top")
            candidates.add("${w}_log_top")
            candidates.add("log_$bedrockWood")
        } else if (baseName.endsWith("_leaves")) {
            val w = baseName.removeSuffix("_leaves")
            val bedrockWood = if (w == "dark_oak") "big_oak" else w
            candidates.add("leaves_${bedrockWood}_carried")
            candidates.add("leaves_$bedrockWood")
        } else if (baseName.endsWith("_stairs")) {
            val stem = baseName.removeSuffix("_stairs")
            candidates.add("${stem}_planks")
            candidates.add("planks_$stem")
            candidates.add(stem)
            candidates.add("${stem}s")
        } else if (baseName.endsWith("_slab")) {
            val stem = baseName.removeSuffix("_slab")
            candidates.add("${stem}_planks")
            candidates.add("planks_$stem")
            candidates.add(stem)
            candidates.add("${stem}s")
        }

        // 3. Consult blocks.json -> terrain_texture.json
        blocksJsonMap[baseName]?.let { texKey ->
            terrainTextureMap[texKey]?.let { candidates.add(it) }
            candidates.add(texKey)
        }
        terrainTextureMap[baseName]?.let { candidates.add(it) }

        // 4. Generic top / raw name fallbacks
        candidates.add("${baseName}_top")
        candidates.add(baseName)
        candidates.add("blocks/$baseName")

        for (candidate in candidates) {
            textureIndex[candidate]?.let { return it }
            val stripped = candidate.substringAfterLast('/')
            textureIndex[stripped]?.let { return it }
        }
        return null
    }
}
