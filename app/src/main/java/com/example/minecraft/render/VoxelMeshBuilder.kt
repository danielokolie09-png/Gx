package com.example.minecraft.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.example.minecraft.schematic.GmxBinaryStore
import com.example.minecraft.textures.BlockFace
import com.example.minecraft.textures.TexturePackManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.ceil
import kotlin.math.sqrt

data class MeshChunk(
    val vertexBuffer: FloatBuffer,
    val indexBuffer: ShortBuffer,
    val indexCount: Int
)

data class VoxelMeshData(
    val chunks: List<MeshChunk>,
    val atlasBitmap: Bitmap,
    val width: Int,
    val height: Int,
    val length: Int,
    val renderedBlocks: Int,
    val quadCount: Int,
    val singleLayerOnly: Boolean,
    val layerIndex: Int,
    val wasTruncated: Boolean = false
)

object VoxelMeshBuilder {

    // 8 floats per vertex: x, y, z, u, v, localU, localV, shade
    const val FLOATS_PER_VERTEX = 8
    const val MAX_QUADS_PER_CHUNK = 16000 // 16000 * 4 = 64000 vertices <= 65535 (unsigned short safe)
    private const val MAX_TOTAL_QUADS = 240_000
    private const val ATLAS_TILE_PX = 16

    private data class PaletteFaceKey(val paletteIdx: Int, val face: BlockFace)

    fun buildMesh(
        binaryFile: File,
        texturePackManager: TexturePackManager,
        singleLayerOnly: Boolean,
        layerIndex: Int
    ): VoxelMeshData {
        val header = GmxBinaryStore.readHeader(binaryFile)
        val w = header.width
        val h = header.height
        val l = header.length
        val clampedY = layerIndex.coerceIn(0, (h - 1).coerceAtLeast(0))

        // Opaque lookup per palette entry (glass/water/leaves allow blocks behind them to remain visible)
        val isOpaque = BooleanArray(header.palette.size) { idx ->
            if (idx == 0) false else !isTranslucentOrCutout(header.palette[idx])
        }

        // UV tile lookup (paletteIdx * 3 + face.ordinal) -> tile slot index in atlas
        val paletteFaceSlots = IntArray(header.palette.size * 3) { -1 }
        val uniqueFaces = ArrayList<PaletteFaceKey>()

        fun getTileSlot(paletteIdx: Int, face: BlockFace): Int {
            val lookupIdx = paletteIdx * 3 + face.ordinal
            val existing = paletteFaceSlots[lookupIdx]
            if (existing >= 0) return existing
            val slot = uniqueFaces.size
            uniqueFaces.add(PaletteFaceKey(paletteIdx, face))
            paletteFaceSlots[lookupIdx] = slot
            return slot
        }

        // First pass: emit quads into temporary dynamic chunk arrays
        // Using simple primitive float/short collectors per chunk
        val chunks = ArrayList<TempChunk>()
        var currentChunk = TempChunk()
        chunks.add(currentChunk)

        var totalQuads = 0
        var renderedBlocks = 0
        var wasTruncated = false

        val halfW = w * 0.5f
        val halfL = l * 0.5f
        val baseY = if (singleLayerOnly) -0.5f else -(h * 0.5f)

        // Helper to emit one quad (stored with tileSlot in u0 slot temporarily, patched after atlas size is known!)
        fun emitQuad(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            tileSlot: Int,
            shade: Float
        ): Boolean {
            if (totalQuads >= MAX_TOTAL_QUADS) {
                wasTruncated = true
                return false
            }
            if (currentChunk.quadCount >= MAX_QUADS_PER_CHUNK) {
                currentChunk = TempChunk()
                chunks.add(currentChunk)
            }
            currentChunk.addQuad(
                x0, y0, z0,
                x1, y1, z1,
                x2, y2, z2,
                x3, y3, z3,
                tileSlot,
                shade
            )
            totalQuads++
            return true
        }

        if (singleLayerOnly) {
            val slice = GmxBinaryStore.readLayer(binaryFile, header, clampedY)
            for (z in 0 until l) {
                val rowBase = z * w
                val z0 = z - halfL
                val z1 = z0 + 1f
                for (x in 0 until w) {
                    val pIdx = slice[rowBase + x]
                    if (pIdx <= 0 || pIdx >= header.palette.size) continue
                    renderedBlocks++

                    val x0 = x - halfW
                    val x1 = x0 + 1f
                    val y0 = baseY
                    val y1 = baseY + 1f

                    // TOP (+Y) — always visible in single layer mode
                    if (!emitQuad(
                            x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0,
                            getTileSlot(pIdx, BlockFace.TOP), 1.0f
                        )
                    ) break

                    // BOTTOM (-Y) — visible when looking from below
                    if (!emitQuad(
                            x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1,
                            getTileSlot(pIdx, BlockFace.BOTTOM), 0.62f
                        )
                    ) break

                    // NORTH (-Z)
                    val northSolid = z > 0 && isOpaque[slice[(z - 1) * w + x].coerceIn(0, isOpaque.lastIndex)]
                    if (!northSolid) {
                        if (!emitQuad(
                                x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0,
                                getTileSlot(pIdx, BlockFace.SIDE), 0.86f
                            )
                        ) break
                    }

                    // SOUTH (+Z)
                    val southSolid = z + 1 < l && isOpaque[slice[(z + 1) * w + x].coerceIn(0, isOpaque.lastIndex)]
                    if (!southSolid) {
                        if (!emitQuad(
                                x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1,
                                getTileSlot(pIdx, BlockFace.SIDE), 0.86f
                            )
                        ) break
                    }

                    // WEST (-X)
                    val westSolid = x > 0 && isOpaque[slice[rowBase + x - 1].coerceIn(0, isOpaque.lastIndex)]
                    if (!westSolid) {
                        if (!emitQuad(
                                x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0,
                                getTileSlot(pIdx, BlockFace.SIDE), 0.76f
                            )
                        ) break
                    }

                    // EAST (+X)
                    val eastSolid = x + 1 < w && isOpaque[slice[rowBase + x + 1].coerceIn(0, isOpaque.lastIndex)]
                    if (!eastSolid) {
                        if (!emitQuad(
                                x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1,
                                getTileSlot(pIdx, BlockFace.SIDE), 0.76f
                            )
                        ) break
                    }
                }
                if (wasTruncated) break
            }
        } else {
            // Full 3D mode: 3-layer sliding window to avoid allocating entire 3D array in RAM
            var prevSlice: IntArray? = null
            var currSlice: IntArray? = if (h > 0) GmxBinaryStore.readLayer(binaryFile, header, 0) else null
            var nextSlice: IntArray? = if (h > 1) GmxBinaryStore.readLayer(binaryFile, header, 1) else null

            for (y in 0 until h) {
                val slice = currSlice ?: break
                val y0 = baseY + y
                val y1 = y0 + 1f

                for (z in 0 until l) {
                    val rowBase = z * w
                    val z0 = z - halfL
                    val z1 = z0 + 1f
                    for (x in 0 until w) {
                        val pIdx = slice[rowBase + x]
                        if (pIdx <= 0 || pIdx >= header.palette.size) continue
                        renderedBlocks++

                        val x0 = x - halfW
                        val x1 = x0 + 1f

                        val topSolid = nextSlice != null && isOpaque[nextSlice[rowBase + x].coerceIn(0, isOpaque.lastIndex)]
                        if (!topSolid) {
                            if (!emitQuad(
                                    x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0,
                                    getTileSlot(pIdx, BlockFace.TOP), 1.0f
                                )
                            ) break
                        }

                        val botSolid = prevSlice != null && isOpaque[prevSlice[rowBase + x].coerceIn(0, isOpaque.lastIndex)]
                        if (!botSolid) {
                            if (!emitQuad(
                                    x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1,
                                    getTileSlot(pIdx, BlockFace.BOTTOM), 0.62f
                                )
                            ) break
                        }

                        val northSolid = z > 0 && isOpaque[slice[(z - 1) * w + x].coerceIn(0, isOpaque.lastIndex)]
                        if (!northSolid) {
                            if (!emitQuad(
                                    x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0,
                                    getTileSlot(pIdx, BlockFace.SIDE), 0.86f
                                )
                            ) break
                        }

                        val southSolid = z + 1 < l && isOpaque[slice[(z + 1) * w + x].coerceIn(0, isOpaque.lastIndex)]
                        if (!southSolid) {
                            if (!emitQuad(
                                    x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1,
                                    getTileSlot(pIdx, BlockFace.SIDE), 0.86f
                                )
                            ) break
                        }

                        val westSolid = x > 0 && isOpaque[slice[rowBase + x - 1].coerceIn(0, isOpaque.lastIndex)]
                        if (!westSolid) {
                            if (!emitQuad(
                                    x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0,
                                    getTileSlot(pIdx, BlockFace.SIDE), 0.76f
                                )
                            ) break
                        }

                        val eastSolid = x + 1 < w && isOpaque[slice[rowBase + x + 1].coerceIn(0, isOpaque.lastIndex)]
                        if (!eastSolid) {
                            if (!emitQuad(
                                    x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1,
                                    getTileSlot(pIdx, BlockFace.SIDE), 0.76f
                                )
                            ) break
                        }
                    }
                    if (wasTruncated) break
                }
                if (wasTruncated) break

                prevSlice = currSlice
                currSlice = nextSlice
                nextSlice = if (y + 2 < h) GmxBinaryStore.readLayer(binaryFile, header, y + 2) else null
            }
        }

        // Build packed texture atlas
        val tileCount = maxOf(1, uniqueFaces.size)
        val gridCols = ceil(sqrt(tileCount.toDouble())).toInt().coerceAtLeast(1)
        val gridRows = ceil(tileCount.toDouble() / gridCols).toInt().coerceAtLeast(1)
        val atlasWidth = gridCols * ATLAS_TILE_PX
        val atlasHeight = gridRows * ATLAS_TILE_PX
        val atlasBitmap = Bitmap.createBitmap(atlasWidth, atlasHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(atlasBitmap)
        val paint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }
        val srcRect = Rect(0, 0, ATLAS_TILE_PX, ATLAS_TILE_PX)
        val dstRect = Rect()

        for (slot in uniqueFaces.indices) {
            val key = uniqueFaces[slot]
            val blockState = header.palette.getOrElse(key.paletteIdx) { "minecraft:stone" }
            val tileBmp = texturePackManager.getBlockFaceBitmap(blockState, key.face, ATLAS_TILE_PX)
            val col = slot % gridCols
            val row = slot / gridCols
            dstRect.set(
                col * ATLAS_TILE_PX,
                row * ATLAS_TILE_PX,
                (col + 1) * ATLAS_TILE_PX,
                (row + 1) * ATLAS_TILE_PX
            )
            canvas.drawBitmap(tileBmp, srcRect, dstRect, paint)
        }

        // Convert TempChunks into direct native FloatBuffers & ShortBuffers with resolved atlas UVs
        val meshChunks = chunks.filter { it.quadCount > 0 }.map { temp ->
            temp.toMeshChunk(gridCols, gridRows, atlasWidth, atlasHeight)
        }

        return VoxelMeshData(
            chunks = meshChunks,
            atlasBitmap = atlasBitmap,
            width = w,
            height = h,
            length = l,
            renderedBlocks = renderedBlocks,
            quadCount = totalQuads,
            singleLayerOnly = singleLayerOnly,
            layerIndex = clampedY,
            wasTruncated = wasTruncated
        )
    }

    private fun isTranslucentOrCutout(blockState: String): Boolean {
        val b = blockState.substringBefore('[').lowercase()
        return "glass" in b ||
            "water" in b ||
            "leaves" in b ||
            "ice" in b ||
            "torch" in b ||
            "lantern" in b ||
            "door" in b ||
            "trapdoor" in b ||
            "fence" in b ||
            "slab" in b ||
            "stairs" in b ||
            "flower" in b ||
            "sapling" in b ||
            "pane" in b ||
            "carpet" in b ||
            "rail" in b
    }

    private class TempChunk {
        var vertices = FloatArray(1024 * FLOATS_PER_VERTEX)
        var tileSlots = IntArray(256)
        var quadCount = 0

        private fun ensureCapacity() {
            val neededVerts = (quadCount + 1) * 4 * FLOATS_PER_VERTEX
            if (neededVerts > vertices.size) {
                vertices = vertices.copyOf(vertices.size * 2)
            }
            if (quadCount + 1 > tileSlots.size) {
                tileSlots = tileSlots.copyOf(tileSlots.size * 2)
            }
        }

        fun addQuad(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            tileSlot: Int,
            shade: Float
        ) {
            ensureCapacity()
            tileSlots[quadCount] = tileSlot
            var i = quadCount * 4 * FLOATS_PER_VERTEX

            // v0: bottom-left (localU=0, localV=1)
            vertices[i++] = x0; vertices[i++] = y0; vertices[i++] = z0
            vertices[i++] = 0f; vertices[i++] = 1f
            vertices[i++] = 0f; vertices[i++] = 1f; vertices[i++] = shade

            // v1: bottom-right (localU=1, localV=1)
            vertices[i++] = x1; vertices[i++] = y1; vertices[i++] = z1
            vertices[i++] = 1f; vertices[i++] = 1f
            vertices[i++] = 1f; vertices[i++] = 1f; vertices[i++] = shade

            // v2: top-right (localU=1, localV=0)
            vertices[i++] = x2; vertices[i++] = y2; vertices[i++] = z2
            vertices[i++] = 1f; vertices[i++] = 0f
            vertices[i++] = 1f; vertices[i++] = 0f; vertices[i++] = shade

            // v3: top-left (localU=0, localV=0)
            vertices[i++] = x3; vertices[i++] = y3; vertices[i++] = z3
            vertices[i++] = 0f; vertices[i++] = 0f
            vertices[i++] = 0f; vertices[i++] = 0f; vertices[i++] = shade

            quadCount++
        }

        fun toMeshChunk(
            gridCols: Int,
            gridRows: Int,
            atlasWidth: Int,
            atlasHeight: Int
        ): MeshChunk {
            val epsU = 0.25f / atlasWidth.toFloat()
            val epsV = 0.25f / atlasHeight.toFloat()
            val tileU = 1f / gridCols.toFloat()
            val tileV = 1f / gridRows.toFloat()

            for (q in 0 until quadCount) {
                val slot = tileSlots[q]
                val col = slot % gridCols
                val row = slot / gridCols
                val uMin = col * tileU + epsU
                val uMax = (col + 1) * tileU - epsU
                val vMin = row * tileV + epsV
                val vMax = (row + 1) * tileV - epsV

                val qBase = q * 4 * FLOATS_PER_VERTEX
                // v0 (0, 1)
                vertices[qBase + 3] = uMin; vertices[qBase + 4] = vMax
                // v1 (1, 1)
                vertices[qBase + FLOATS_PER_VERTEX + 3] = uMax; vertices[qBase + FLOATS_PER_VERTEX + 4] = vMax
                // v2 (1, 0)
                vertices[qBase + 2 * FLOATS_PER_VERTEX + 3] = uMax; vertices[qBase + 2 * FLOATS_PER_VERTEX + 4] = vMin
                // v3 (0, 0)
                vertices[qBase + 3 * FLOATS_PER_VERTEX + 3] = uMin; vertices[qBase + 3 * FLOATS_PER_VERTEX + 4] = vMin
            }

            val floatCount = quadCount * 4 * FLOATS_PER_VERTEX
            val vBuf = ByteBuffer
                .allocateDirect(floatCount * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            vBuf.put(vertices, 0, floatCount)
            vBuf.position(0)

            val indexCount = quadCount * 6
            val iBuf = ByteBuffer
                .allocateDirect(indexCount * 2)
                .order(ByteOrder.nativeOrder())
                .asShortBuffer()
            for (q in 0 until quadCount) {
                val vBase = (q * 4).toShort()
                iBuf.put(vBase)
                iBuf.put((vBase + 1).toShort())
                iBuf.put((vBase + 2).toShort())
                iBuf.put(vBase)
                iBuf.put((vBase + 2).toShort())
                iBuf.put((vBase + 3).toShort())
            }
            iBuf.position(0)

            return MeshChunk(vBuf, iBuf, indexCount)
        }
    }
}
