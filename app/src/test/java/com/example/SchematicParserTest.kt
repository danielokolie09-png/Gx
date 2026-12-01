package com.example

import com.example.minecraft.schematic.GmxBinaryStore
import com.example.minecraft.schematic.SchematicFormat
import com.example.minecraft.schematic.SchematicParser
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream

class SchematicParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseMcStructure_decodesLayersAccurately() {
        // 2x2x2 Bedrock .mcstructure (little-endian uncompressed NBT)
        val nbt = buildLittleEndianNbt {
            writeTagHeader(10, "")
            // size: List<Int> [2, 2, 2]
            writeTagHeader(9, "size")
            writeByte(3)
            writeIntLE(3)
            writeIntLE(2); writeIntLE(2); writeIntLE(2)

            // structure compound
            writeTagHeader(10, "structure")
            // block_indices: List of 1 List of 8 Ints
            writeTagHeader(9, "block_indices")
            writeByte(9)
            writeIntLE(1)
            writeByte(3)
            writeIntLE(8)
            // Order: (x * height + y) * length + z
            // Put stone (0) at (0,0,0), planks (1) at (1,1,1), rest -1 (air)
            for (x in 0 until 2) {
                for (y in 0 until 2) {
                    for (z in 0 until 2) {
                        val v = when {
                            x == 0 && y == 0 && z == 0 -> 0
                            x == 1 && y == 1 && z == 1 -> 1
                            else -> -1
                        }
                        writeIntLE(v)
                    }
                }
            }

            // palette -> default -> block_palette
            writeTagHeader(10, "palette")
            writeTagHeader(10, "default")
            writeTagHeader(9, "block_palette")
            writeByte(10)
            writeIntLE(2)
            // entry 0: minecraft:stone
            writeTagHeader(8, "name"); writeStringLE("minecraft:stone"); writeByte(0)
            // entry 1: minecraft:oak_planks
            writeTagHeader(8, "name"); writeStringLE("minecraft:oak_planks"); writeByte(0)
            writeByte(0) // default
            writeByte(0) // palette
            writeByte(0) // structure
            writeByte(0) // root
        }

        val outFile = tempFolder.newFile("test.gmxbin")
        val meta = SchematicParser.parseAndStore(
            ByteArrayInputStream(nbt),
            "house.mcstructure",
            outFile
        ) { _, _ -> }

        assertEquals(SchematicFormat.MCSTRUCTURE, meta.format)
        assertEquals(2, meta.width)
        assertEquals(2, meta.height)
        assertEquals(2, meta.length)
        assertEquals(2, meta.nonAirBlocks)

        val header = GmxBinaryStore.readHeader(outFile)
        val layer0 = GmxBinaryStore.readLayer(outFile, header, 0)
        val layer1 = GmxBinaryStore.readLayer(outFile, header, 1)

        // (0,0,0) in layer0 -> index 0
        assertEquals("minecraft:stone", header.palette[layer0[0]])
        // (1,1,1) in layer1 -> z*width + x = 1*2 + 1 = 3
        assertEquals("minecraft:oak_planks", header.palette[layer1[3]])
    }

    @Test
    fun parseSpongeSchem_decodesVarInts() {
        val raw = buildBigEndianNbt {
            writeTagHeaderBE(10, "Schematic")
            writeTagHeaderBE(2, "Width"); writeShortBE(2)
            writeTagHeaderBE(2, "Height"); writeShortBE(2)
            writeTagHeaderBE(2, "Length"); writeShortBE(1)
            writeTagHeaderBE(10, "Palette")
            writeTagHeaderBE(3, "minecraft:air"); writeIntBE(0)
            writeTagHeaderBE(3, "minecraft:cobblestone"); writeIntBE(1)
            writeByte(0)
            writeTagHeaderBE(7, "BlockData")
            writeIntBE(4)
            // y=0: [1, 0], y=1: [0, 1]
            write(byteArrayOf(1, 0, 0, 1))
            writeByte(0)
        }
        val gz = gzip(raw)
        val outFile = tempFolder.newFile("schem.gmxbin")
        val meta = SchematicParser.parseAndStore(
            ByteArrayInputStream(gz),
            "tower.schem",
            outFile
        ) { _, _ -> }

        assertEquals(SchematicFormat.SCHEM, meta.format)
        assertEquals(2, meta.nonAirBlocks)
        val header = GmxBinaryStore.readHeader(outFile)
        val y0 = GmxBinaryStore.readLayer(outFile, header, 0)
        val y1 = GmxBinaryStore.readLayer(outFile, header, 1)
        assertEquals("minecraft:cobblestone", header.palette[y0[0]])
        assertEquals("minecraft:air", header.palette[y0[1]])
        assertEquals("minecraft:cobblestone", header.palette[y1[1]])
    }

    @Test
    fun parseClassicSchematic_decodesLegacyBlocks() {
        val raw = buildBigEndianNbt {
            writeTagHeaderBE(10, "Schematic")
            writeTagHeaderBE(2, "Width"); writeShortBE(2)
            writeTagHeaderBE(2, "Height"); writeShortBE(1)
            writeTagHeaderBE(2, "Length"); writeShortBE(1)
            writeTagHeaderBE(7, "Blocks"); writeIntBE(2); write(byteArrayOf(35, 5))
            writeTagHeaderBE(7, "Data"); writeIntBE(2); write(byteArrayOf(14, 1))
            writeByte(0)
        }
        val outFile = tempFolder.newFile("legacy.gmxbin")
        val meta = SchematicParser.parseAndStore(
            ByteArrayInputStream(gzip(raw)),
            "old.schematic",
            outFile
        ) { _, _ -> }

        assertEquals(SchematicFormat.SCHEMATIC, meta.format)
        val header = GmxBinaryStore.readHeader(outFile)
        val y0 = GmxBinaryStore.readLayer(outFile, header, 0)
        assertEquals("minecraft:red_wool", header.palette[y0[0]])
        assertEquals("minecraft:spruce_planks", header.palette[y0[1]])
    }

    @Test
    fun parseLitematic_decodesBitPackedLongs() {
        val raw = buildBigEndianNbt {
            writeTagHeaderBE(10, "")
            writeTagHeaderBE(10, "Regions")
            writeTagHeaderBE(10, "Main")
            writeTagHeaderBE(10, "Position")
            writeTagHeaderBE(3, "x"); writeIntBE(0)
            writeTagHeaderBE(3, "y"); writeIntBE(0)
            writeTagHeaderBE(3, "z"); writeIntBE(0)
            writeByte(0)
            writeTagHeaderBE(10, "Size")
            writeTagHeaderBE(3, "x"); writeIntBE(2)
            writeTagHeaderBE(3, "y"); writeIntBE(2)
            writeTagHeaderBE(3, "z"); writeIntBE(1)
            writeByte(0)
            writeTagHeaderBE(9, "BlockStatePalette")
            writeByte(10); writeIntBE(2)
            writeTagHeaderBE(8, "Name"); writeStringBE("minecraft:air"); writeByte(0)
            writeTagHeaderBE(8, "Name"); writeStringBE("minecraft:diamond_block"); writeByte(0)
            // bitsPerEntry = 2, 4 blocks: idx 0=1, idx 1=0, idx 2=0, idx 3=1 -> 0b11_00_00_01 = 0b01000001 = 65L
            writeTagHeaderBE(12, "BlockStates")
            writeIntBE(1)
            writeLongBE(0b01000001L)
            writeByte(0) // Main
            writeByte(0) // Regions
            writeByte(0) // root
        }
        val outFile = tempFolder.newFile("litematic.gmxbin")
        val meta = SchematicParser.parseAndStore(
            ByteArrayInputStream(gzip(raw)),
            "base.litematic",
            outFile
        ) { _, _ -> }

        assertEquals(SchematicFormat.LITEMATIC, meta.format)
        assertEquals(2, meta.nonAirBlocks)
        val header = GmxBinaryStore.readHeader(outFile)
        val y0 = GmxBinaryStore.readLayer(outFile, header, 0)
        val y1 = GmxBinaryStore.readLayer(outFile, header, 1)
        assertEquals("minecraft:diamond_block", header.palette[y0[0]])
        assertEquals("minecraft:diamond_block", header.palette[y1[1]])
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(bytes) }
        return baos.toByteArray()
    }

    private fun buildLittleEndianNbt(block: LeWriter.() -> Unit): ByteArray {
        val baos = ByteArrayOutputStream()
        LeWriter(baos).apply(block)
        return baos.toByteArray()
    }

    private fun buildBigEndianNbt(block: DataOutputStream.() -> Unit): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).apply(block)
        return baos.toByteArray()
    }

    private class LeWriter(private val baos: ByteArrayOutputStream) {
        fun writeByte(v: Int) = baos.write(v)
        fun writeIntLE(v: Int) {
            baos.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        }
        fun writeStringLE(s: String) {
            val bytes = s.toByteArray(Charsets.UTF_8)
            baos.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(bytes.size.toShort()).array())
            baos.write(bytes)
        }
        fun writeTagHeader(type: Int, name: String) {
            writeByte(type)
            writeStringLE(name)
        }
    }

    private fun DataOutputStream.writeTagHeaderBE(type: Int, name: String) {
        writeByte(type)
        writeStringBE(name)
    }

    private fun DataOutputStream.writeStringBE(s: String) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        writeShort(bytes.size)
        write(bytes)
    }

    private fun DataOutputStream.writeShortBE(v: Int) = writeShort(v)
    private fun DataOutputStream.writeIntBE(v: Int) = writeInt(v)
    private fun DataOutputStream.writeLongBE(v: Long) = writeLong(v)
}
