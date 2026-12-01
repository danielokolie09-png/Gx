package com.example.minecraft.schematic

import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Compact layer-indexed binary schematic format (.gmxbin) so any single Y layer
 * can be read in O(width * length) via RandomAccessFile without loading the entire
 * 3D build into RAM.
 *
 * Layout:
 * - Magic: 4 bytes ("GMX1")
 * - width: Int, height: Int, length: Int
 * - paletteCount: Int
 * - palette strings: UTF-8 (Short length + bytes via DataOutputStream.writeUTF)
 * - headerSize: Long (stored at end? No, computed right after writing palette!)
 *   Instead: write 8-byte placeholder for layerDataOffset at byte 16, backfill it after palette!
 * - layers: height * (width * length) Int palette indices in row-major (z * width + x) order
 */
object GmxBinaryStore {

    private const val MAGIC = 0x474D5831 // "GMX1"

    data class SchematicHeader(
        val width: Int,
        val height: Int,
        val length: Int,
        val palette: List<String>,
        val layerDataOffset: Long
    )

    class Writer(
        private val file: File,
        private val width: Int,
        private val height: Int,
        private val length: Int,
        palette: List<String>
    ) {
        private val out = DataOutputStream(BufferedOutputStream(FileOutputStream(file), 32 * 1024))
        private val layerDataOffset: Long

        init {
            out.writeInt(MAGIC)
            out.writeInt(width)
            out.writeInt(height)
            out.writeInt(length)
            out.writeInt(palette.size)
            for (entry in palette) {
                out.writeUTF(entry)
            }
            out.flush()
            layerDataOffset = file.length()
        }

        fun writeLayer(layerIndices: IntArray) {
            val expected = width * length
            if (layerIndices.size != expected) {
                throw IllegalArgumentException("Expected $expected entries, got ${layerIndices.size}")
            }
            val bytes = ByteArray(expected * 4)
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            for (v in layerIndices) {
                buf.putInt(v)
            }
            out.write(bytes)
        }

        fun close() {
            out.flush()
            out.close()
        }
    }

    fun readHeader(file: File): SchematicHeader = readHeaderWithRaf(file)

    private fun readHeaderWithRaf(file: File): SchematicHeader {
        RandomAccessFile(file, "r").use { raf ->
            val magic = raf.readInt()
            if (magic != MAGIC) throw IOException("Corrupt GMX binary file")
            val width = raf.readInt()
            val height = raf.readInt()
            val length = raf.readInt()
            val paletteCount = raf.readInt()
            val palette = ArrayList<String>(paletteCount)
            for (i in 0 until paletteCount) {
                palette.add(raf.readUTF())
            }
            val offset = raf.filePointer
            return SchematicHeader(width, height, length, palette, offset)
        }
    }

    fun readLayer(file: File, header: SchematicHeader, y: Int): IntArray {
        val count = header.width * header.length
        val byteCount = count * 4
        val sliceOffset = header.layerDataOffset + y.toLong() * byteCount.toLong()
        val bytes = ByteArray(byteCount)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(sliceOffset)
            raf.readFully(bytes)
        }
        val out = IntArray(count)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        for (i in 0 until count) {
            out[i] = buf.int
        }
        return out
    }
}
