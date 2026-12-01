package com.example.minecraft.schematic

import com.example.minecraft.nbt.NbtReader
import com.example.minecraft.nbt.NbtTag
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max

enum class SchematicFormat(val extension: String, val displayLabel: String) {
    MCSTRUCTURE("mcstructure", ".mcstructure"),
    LITEMATIC("litematic", ".litematic"),
    SCHEM("schem", ".schem"),
    SCHEMATIC("schematic", ".schematic"),
    NBT("nbt", ".nbt");

    companion object {
        fun fromFileName(fileName: String): SchematicFormat? {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { it.extension == ext }
        }
    }
}

data class ParsedSchematicMetadata(
    val format: SchematicFormat,
    val width: Int,
    val height: Int,
    val length: Int,
    val nonAirBlocks: Int
)

object SchematicParser {

    fun parseAndStore(
        inputStream: InputStream,
        fileName: String,
        outputFile: File,
        onProgress: (Float, String) -> Unit
    ): ParsedSchematicMetadata {
        val format = SchematicFormat.fromFileName(fileName)
            ?: throw IOException("Unsupported file format. Supported: .litematic, .schem, .schematic, .nbt, .mcstructure")

        onProgress(0.15f, "Reading NBT structure…")
        val doc = NbtReader.read(
            inputStream = inputStream,
            preferLittleEndian = (format == SchematicFormat.MCSTRUCTURE)
        )
        onProgress(0.45f, "Decoding blocks…")

        return when (format) {
            SchematicFormat.MCSTRUCTURE -> parseMcStructure(doc.root, outputFile, onProgress)
            SchematicFormat.NBT -> parseStructureNbt(doc.root, outputFile, onProgress)
            SchematicFormat.SCHEM -> parseSpongeSchem(doc.root, outputFile, onProgress)
            SchematicFormat.SCHEMATIC -> parseClassicSchematic(doc.root, outputFile, onProgress)
            SchematicFormat.LITEMATIC -> parseLitematic(doc.root, outputFile, onProgress)
        }
    }

    private fun isAir(blockId: String): Boolean {
        val base = blockId.substringBefore('[').lowercase()
        return base == "minecraft:air" ||
            base == "minecraft:cave_air" ||
            base == "minecraft:void_air" ||
            base == "minecraft:structure_void" ||
            base == "air"
    }

    private fun normalizeBlockName(rawName: String, states: NbtTag.CompoundTag? = null): String {
        val clean = if (':' in rawName) rawName.lowercase() else "minecraft:${rawName.lowercase()}"
        if (states == null || states.entries.isEmpty()) return clean
        val props = states.entries.entries
            .sortedBy { it.key }
            .joinToString(",") { (k, v) ->
                val valueStr = when (v) {
                    is NbtTag.StringTag -> v.value
                    is NbtTag.IntTag -> v.value.toString()
                    is NbtTag.ByteTag -> if (v.value.toInt() == 1) "true" else if (v.value.toInt() == 0) "false" else v.value.toString()
                    is NbtTag.ShortTag -> v.value.toString()
                    else -> ""
                }
                "$k=$valueStr"
            }
        return if (props.isBlank()) clean else "$clean[$props]"
    }

    private fun parseMcStructure(
        root: NbtTag.CompoundTag,
        outputFile: File,
        onProgress: (Float, String) -> Unit
    ): ParsedSchematicMetadata {
        val sizeList = root.list("size")?.elements ?: throw IOException("Missing 'size' in .mcstructure")
        if (sizeList.size < 3) throw IOException("Invalid 'size' in .mcstructure")
        val width = (sizeList[0] as? NbtTag.IntTag)?.value ?: throw IOException("Invalid width")
        val height = (sizeList[1] as? NbtTag.IntTag)?.value ?: throw IOException("Invalid height")
        val length = (sizeList[2] as? NbtTag.IntTag)?.value ?: throw IOException("Invalid length")
        validateDimensions(width, height, length)

        val structure = root.compound("structure") ?: throw IOException("Missing 'structure' compound")
        val blockIndicesOuter = structure.list("block_indices")?.elements
            ?: throw IOException("Missing 'block_indices'")
        val primaryLayer = (blockIndicesOuter.firstOrNull() as? NbtTag.ListTag)?.elements
            ?: throw IOException("Missing primary block_indices layer")

        val paletteCompound = structure.compound("palette")
            ?.compound("default")
            ?.list("block_palette")
            ?.elements
            ?: emptyList()

        val palette = ArrayList<String>(paletteCompound.size + 1)
        palette.add("minecraft:air") // index 0 = air
        for (entry in paletteCompound) {
            val comp = entry as? NbtTag.CompoundTag
            val name = comp?.string("name") ?: "minecraft:stone"
            val states = comp?.compound("states")
            palette.add(normalizeBlockName(name, states))
        }

        val writer = GmxBinaryStore.Writer(outputFile, width, height, length, palette)
        var nonAir = 0
        try {
            val rowSlice = IntArray(width * length)
            for (y in 0 until height) {
                for (z in 0 until length) {
                    for (x in 0 until width) {
                        val srcIdx = (x * height + y) * length + z
                        val rawIdx = if (srcIdx < primaryLayer.size) {
                            (primaryLayer[srcIdx] as? NbtTag.IntTag)?.value ?: -1
                        } else -1
                        val mappedIdx = if (rawIdx >= 0 && rawIdx + 1 < palette.size) rawIdx + 1 else 0
                        if (mappedIdx != 0 && !isAir(palette[mappedIdx])) {
                            nonAir++
                        } else {
                            // Ensure pure air maps to 0
                        }
                        rowSlice[z * width + x] = if (mappedIdx != 0 && !isAir(palette[mappedIdx])) mappedIdx else 0
                    }
                }
                writer.writeLayer(rowSlice)
                onProgress(0.5f + 0.45f * ((y + 1).toFloat() / height), "Writing layer ${y + 1} / $height…")
            }
        } finally {
            writer.close()
        }

        return ParsedSchematicMetadata(SchematicFormat.MCSTRUCTURE, width, height, length, nonAir)
    }

    private fun parseStructureNbt(
        root: NbtTag.CompoundTag,
        outputFile: File,
        onProgress: (Float, String) -> Unit
    ): ParsedSchematicMetadata {
        val sizeList = root.list("size")?.elements ?: throw IOException("Missing 'size' in .nbt")
        if (sizeList.size < 3) throw IOException("Invalid 'size' in .nbt")
        val width = (sizeList[0] as? NbtTag.IntTag)?.value ?: 1
        val height = (sizeList[1] as? NbtTag.IntTag)?.value ?: 1
        val length = (sizeList[2] as? NbtTag.IntTag)?.value ?: 1
        validateDimensions(width, height, length)

        val rawPalette = root.list("palette")?.elements
            ?: (root.list("palettes")?.elements?.firstOrNull() as? NbtTag.ListTag)?.elements
            ?: emptyList()

        val palette = ArrayList<String>(rawPalette.size + 1)
        palette.add("minecraft:air")
        for (entry in rawPalette) {
            val comp = entry as? NbtTag.CompoundTag
            val name = comp?.string("Name") ?: comp?.string("name") ?: "minecraft:stone"
            val props = comp?.compound("Properties") ?: comp?.compound("states")
            palette.add(normalizeBlockName(name, props))
        }

        val blocks = root.list("blocks")?.elements ?: emptyList()
        // Group blocks by Y layer to avoid allocating full 3D grid if huge
        val blocksByY = Array<MutableList<Pair<Int, Int>>>(height) { mutableListOf() }
        var nonAir = 0
        for (item in blocks) {
            val comp = item as? NbtTag.CompoundTag ?: continue
            val pos = comp.list("pos")?.elements ?: continue
            if (pos.size < 3) continue
            val x = (pos[0] as? NbtTag.IntTag)?.value ?: continue
            val y = (pos[1] as? NbtTag.IntTag)?.value ?: continue
            val z = (pos[2] as? NbtTag.IntTag)?.value ?: continue
            val state = comp.int("state") ?: 0
            if (x in 0 until width && y in 0 until height && z in 0 until length) {
                val mapped = if (state >= 0 && state + 1 < palette.size) state + 1 else 0
                if (mapped != 0 && !isAir(palette[mapped])) {
                    blocksByY[y].add((z * width + x) to mapped)
                    nonAir++
                }
            }
        }

        val writer = GmxBinaryStore.Writer(outputFile, width, height, length, palette)
        try {
            val slice = IntArray(width * length)
            for (y in 0 until height) {
                slice.fill(0)
                for ((xz, stateIdx) in blocksByY[y]) {
                    slice[xz] = stateIdx
                }
                writer.writeLayer(slice)
                onProgress(0.5f + 0.45f * ((y + 1).toFloat() / height), "Writing layer ${y + 1} / $height…")
            }
        } finally {
            writer.close()
        }

        return ParsedSchematicMetadata(SchematicFormat.NBT, width, height, length, nonAir)
    }

    private fun parseSpongeSchem(
        rootTag: NbtTag.CompoundTag,
        outputFile: File,
        onProgress: (Float, String) -> Unit
    ): ParsedSchematicMetadata {
        val root = rootTag.compound("Schematic") ?: rootTag
        val width = (root.short("Width")?.toInt() ?: root.int("Width"))
            ?: throw IOException("Missing 'Width' in .schem")
        val height = (root.short("Height")?.toInt() ?: root.int("Height"))
            ?: throw IOException("Missing 'Height' in .schem")
        val length = (root.short("Length")?.toInt() ?: root.int("Length"))
            ?: throw IOException("Missing 'Length' in .schem")
        validateDimensions(width, height, length)

        val blocksComp = root.compound("Blocks")
        val paletteComp = blocksComp?.compound("Palette") ?: root.compound("Palette")
            ?: throw IOException("Missing 'Palette' in .schem")
        val blockData = blocksComp?.byteArray("Data") ?: root.byteArray("BlockData")
            ?: throw IOException("Missing 'BlockData' in .schem")

        var maxId = 0
        for (v in paletteComp.entries.values) {
            val id = (v as? NbtTag.IntTag)?.value ?: 0
            if (id > maxId) maxId = id
        }
        val palette = MutableList(maxId + 1) { "minecraft:air" }
        for ((name, tag) in paletteComp.entries) {
            val id = (tag as? NbtTag.IntTag)?.value ?: continue
            if (id in palette.indices) {
                palette[id] = normalizeBlockName(name)
            }
        }

        val writer = GmxBinaryStore.Writer(outputFile, width, height, length, palette)
        var nonAir = 0
        var byteIdx = 0
        try {
            val slice = IntArray(width * length)
            for (y in 0 until height) {
                for (i in 0 until width * length) {
                    var value = 0
                    var shift = 0
                    while (byteIdx < blockData.size) {
                        val b = blockData[byteIdx++].toInt() and 0xFF
                        value = value or ((b and 0x7F) shl shift)
                        if ((b and 0x80) == 0) break
                        shift += 7
                    }
                    val mapped = if (value in palette.indices && !isAir(palette[value])) {
                        nonAir++
                        value
                    } else 0
                    slice[i] = mapped
                }
                writer.writeLayer(slice)
                onProgress(0.5f + 0.45f * ((y + 1).toFloat() / height), "Writing layer ${y + 1} / $height…")
            }
        } finally {
            writer.close()
        }

        return ParsedSchematicMetadata(SchematicFormat.SCHEM, width, height, length, nonAir)
    }

    private fun parseClassicSchematic(
        root: NbtTag.CompoundTag,
        outputFile: File,
        onProgress: (Float, String) -> Unit
    ): ParsedSchematicMetadata {
        val width = (root.short("Width")?.toInt() ?: root.int("Width"))
            ?: throw IOException("Missing 'Width' in .schematic")
        val height = (root.short("Height")?.toInt() ?: root.int("Height"))
            ?: throw IOException("Missing 'Height' in .schematic")
        val length = (root.short("Length")?.toInt() ?: root.int("Length"))
            ?: throw IOException("Missing 'Length' in .schematic")
        validateDimensions(width, height, length)

        val blocks = root.byteArray("Blocks") ?: throw IOException("Missing 'Blocks' in .schematic")
        val data = root.byteArray("Data") ?: ByteArray(blocks.size)
        val addBlocks = root.byteArray("AddBlocks")

        val paletteList = mutableListOf("minecraft:air")
        val paletteMap = HashMap<String, Int>()
        paletteMap["minecraft:air"] = 0

        // First pass per layer? Even simpler: build palette on the fly? Wait: GmxBinaryStore writes palette before layers!
        // So do a fast pass to collect unique legacy (id, data) pairs -> ~50-200 items max.
        val total = width * height * length
        val uniqueStates = HashSet<Int>()
        for (idx in 0 until minOf(total, blocks.size)) {
            var blockId = blocks[idx].toInt() and 0xFF
            if (addBlocks != null && idx / 2 < addBlocks.size) {
                val nibble = if (idx % 2 == 0) {
                    addBlocks[idx / 2].toInt() and 0x0F
                } else {
                    (addBlocks[idx / 2].toInt() ushr 4) and 0x0F
                }
                blockId = blockId or (nibble shl 8)
            }
            val blockData = if (idx < data.size) data[idx].toInt() and 0x0F else 0
            if (blockId != 0) {
                uniqueStates.add((blockId shl 4) or blockData)
            }
        }
        val stateToIndex = HashMap<Int, Int>(uniqueStates.size)
        for (packed in uniqueStates) {
            val name = LegacyBlockMapping.resolve(packed ushr 4, packed and 0x0F)
            val idx = paletteMap.getOrPut(name) {
                paletteList.add(name)
                paletteList.lastIndex
            }
            stateToIndex[packed] = idx
        }

        val writer = GmxBinaryStore.Writer(outputFile, width, height, length, paletteList)
        var nonAir = 0
        try {
            val slice = IntArray(width * length)
            for (y in 0 until height) {
                val baseIdx = y * width * length
                for (i in 0 until width * length) {
                    val idx = baseIdx + i
                    if (idx < blocks.size) {
                        var blockId = blocks[idx].toInt() and 0xFF
                        if (addBlocks != null && idx / 2 < addBlocks.size) {
                            val nibble = if (idx % 2 == 0) {
                                addBlocks[idx / 2].toInt() and 0x0F
                            } else {
                                (addBlocks[idx / 2].toInt() ushr 4) and 0x0F
                            }
                            blockId = blockId or (nibble shl 8)
                        }
                        if (blockId == 0) {
                            slice[i] = 0
                        } else {
                            val blockData = if (idx < data.size) data[idx].toInt() and 0x0F else 0
                            val pIdx = stateToIndex[(blockId shl 4) or blockData] ?: 0
                            if (pIdx != 0) nonAir++
                            slice[i] = pIdx
                        }
                    } else {
                        slice[i] = 0
                    }
                }
                writer.writeLayer(slice)
                onProgress(0.5f + 0.45f * ((y + 1).toFloat() / height), "Writing layer ${y + 1} / $height…")
            }
        } finally {
            writer.close()
        }

        return ParsedSchematicMetadata(SchematicFormat.SCHEMATIC, width, height, length, nonAir)
    }

    private fun parseLitematic(
        root: NbtTag.CompoundTag,
        outputFile: File,
        onProgress: (Float, String) -> Unit
    ): ParsedSchematicMetadata {
        val regionsComp = root.compound("Regions") ?: throw IOException("Missing 'Regions' in .litematic")
        if (regionsComp.entries.isEmpty()) throw IOException("No regions found in .litematic")

        data class RegionData(
            val minX: Int,
            val minY: Int,
            val minZ: Int,
            val sizeX: Int,
            val sizeY: Int,
            val sizeZ: Int,
            val paletteOffset: Int,
            val bitsPerEntry: Int,
            val blockStates: LongArray,
            val paletteSize: Int
        )

        val unifiedPalette = mutableListOf("minecraft:air")
        val paletteIndexMap = HashMap<String, Int>()
        paletteIndexMap["minecraft:air"] = 0

        val parsedRegions = mutableListOf<Pair<RegionData, IntArray>>()

        var globalMinX = Int.MAX_VALUE
        var globalMinY = Int.MAX_VALUE
        var globalMinZ = Int.MAX_VALUE
        var globalMaxX = Int.MIN_VALUE
        var globalMaxY = Int.MIN_VALUE
        var globalMaxZ = Int.MIN_VALUE

        for (entry in regionsComp.entries.values) {
            val reg = entry as? NbtTag.CompoundTag ?: continue
            val pos = reg.compound("Position") ?: continue
            val size = reg.compound("Size") ?: continue

            val px = pos.int("x") ?: 0
            val py = pos.int("y") ?: 0
            val pz = pos.int("z") ?: 0
            val sx = size.int("x") ?: 0
            val sy = size.int("y") ?: 0
            val sz = size.int("z") ?: 0
            if (sx == 0 || sy == 0 || sz == 0) continue

            val absX = abs(sx)
            val absY = abs(sy)
            val absZ = abs(sz)
            val minX = if (sx < 0) px + sx + 1 else px
            val minY = if (sy < 0) py + sy + 1 else py
            val minZ = if (sz < 0) pz + sz + 1 else pz

            globalMinX = minOf(globalMinX, minX)
            globalMinY = minOf(globalMinY, minY)
            globalMinZ = minOf(globalMinZ, minZ)
            globalMaxX = maxOf(globalMaxX, minX + absX)
            globalMaxY = maxOf(globalMaxY, minY + absY)
            globalMaxZ = maxOf(globalMaxZ, minZ + absZ)

            val rawPalette = reg.list("BlockStatePalette")?.elements ?: emptyList()
            val localToGlobal = IntArray(rawPalette.size)
            for (i in rawPalette.indices) {
                val pComp = rawPalette[i] as? NbtTag.CompoundTag
                val name = pComp?.string("Name") ?: "minecraft:air"
                val props = pComp?.compound("Properties")
                val normalized = normalizeBlockName(name, props)
                localToGlobal[i] = if (isAir(normalized)) {
                    0
                } else {
                    paletteIndexMap.getOrPut(normalized) {
                        unifiedPalette.add(normalized)
                        unifiedPalette.lastIndex
                    }
                }
            }

            val blockStates = reg.longArray("BlockStates") ?: LongArray(0)
            val bitsPerEntry = max(2, ceil(ln(max(2, rawPalette.size).toDouble()) / ln(2.0)).toInt())

            parsedRegions.add(
                RegionData(
                    minX = minX,
                    minY = minY,
                    minZ = minZ,
                    sizeX = absX,
                    sizeY = absY,
                    sizeZ = absZ,
                    paletteOffset = 0,
                    bitsPerEntry = bitsPerEntry,
                    blockStates = blockStates,
                    paletteSize = rawPalette.size
                ) to localToGlobal
            )
        }

        if (parsedRegions.isEmpty()) throw IOException("Empty .litematic regions")
        val width = globalMaxX - globalMinX
        val height = globalMaxY - globalMinY
        val length = globalMaxZ - globalMinZ
        validateDimensions(width, height, length)

        val writer = GmxBinaryStore.Writer(outputFile, width, height, length, unifiedPalette)
        var nonAir = 0
        try {
            val slice = IntArray(width * length)
            for (gy in 0 until height) {
                slice.fill(0)
                val worldY = globalMinY + gy
                for ((reg, localToGlobal) in parsedRegions) {
                    if (worldY < reg.minY || worldY >= reg.minY + reg.sizeY) continue
                    val ly = worldY - reg.minY
                    val mask = (1L shl reg.bitsPerEntry) - 1L
                    for (lz in 0 until reg.sizeZ) {
                        val gz = reg.minZ + lz - globalMinZ
                        for (lx in 0 until reg.sizeX) {
                            val gx = reg.minX + lx - globalMinX
                            val idx = ((ly.toLong() * reg.sizeZ + lz) * reg.sizeX + lx)
                            val startBit = idx * reg.bitsPerEntry
                            val longIndex = (startBit ushr 6).toInt()
                            val bitOffset = (startBit and 63L).toInt()
                            if (longIndex >= reg.blockStates.size) continue
                            var localState = (reg.blockStates[longIndex] ushr bitOffset) and mask
                            if (bitOffset + reg.bitsPerEntry > 64 && longIndex + 1 < reg.blockStates.size) {
                                val carryBits = 64 - bitOffset
                                localState = localState or ((reg.blockStates[longIndex + 1] shl carryBits) and mask)
                            }
                            val sInt = localState.toInt()
                            if (sInt in localToGlobal.indices) {
                                val gState = localToGlobal[sInt]
                                if (gState != 0) {
                                    slice[gz * width + gx] = gState
                                }
                            }
                        }
                    }
                }
                for (v in slice) {
                    if (v != 0) nonAir++
                }
                writer.writeLayer(slice)
                onProgress(0.5f + 0.45f * ((gy + 1).toFloat() / height), "Writing layer ${gy + 1} / $height…")
            }
        } finally {
            writer.close()
        }

        return ParsedSchematicMetadata(SchematicFormat.LITEMATIC, width, height, length, nonAir)
    }

    private fun validateDimensions(width: Int, height: Int, length: Int) {
        if (width <= 0 || height <= 0 || length <= 0) {
            throw IOException("Invalid schematic dimensions: ${width}x${height}x${length}")
        }
        if (width > 4096 || height > 2048 || length > 4096) {
            throw IOException("Schematic too large: ${width}x${height}x${length}")
        }
    }
}
