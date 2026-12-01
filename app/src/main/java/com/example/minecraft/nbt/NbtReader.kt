package com.example.minecraft.nbt

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

object NbtReader {

    data class NbtDocument(
        val rootName: String,
        val root: NbtTag.CompoundTag,
        val littleEndian: Boolean
    )

    fun read(inputStream: InputStream, preferLittleEndian: Boolean = false): NbtDocument {
        val rawBytes = decompressIfNeeded(inputStream)
        if (rawBytes.isEmpty()) {
            throw IOException("Empty schematic file")
        }

        val (startOffset, littleEndian) = detectHeaderAndEndianness(rawBytes, preferLittleEndian)
        val cursor = ByteCursor(rawBytes, startOffset, littleEndian)

        val rootType = cursor.readUnsignedByte()
        if (rootType != 10) {
            throw IOException("Invalid NBT root tag type: $rootType")
        }
        val rootName = cursor.readString()
        val root = readCompound(cursor)
        return NbtDocument(rootName = rootName, root = root, littleEndian = littleEndian)
    }

    private fun decompressIfNeeded(input: InputStream): ByteArray {
        val buffered = BufferedInputStream(input, 16 * 1024)
        buffered.mark(4)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()

        val stream: InputStream = when {
            b0 == 0x1F && b1 == 0x8B -> GZIPInputStream(buffered, 16 * 1024)
            b0 == 0x78 && (b1 == 0x9C || b1 == 0x01 || b1 == 0xDA || b1 == 0x5E) ->
                InflaterInputStream(buffered)
            else -> buffered
        }

        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun detectHeaderAndEndianness(bytes: ByteArray, preferLittleEndian: Boolean): Pair<Int, Boolean> {
        var offset = 0
        var hasBedrockHeader = false
        if (bytes.size >= 12 && bytes[0] != 0x0A.toByte() && bytes[8] == 0x0A.toByte()) {
            offset = 8
            hasBedrockHeader = true
        }
        if (offset >= bytes.size || bytes[offset] != 0x0A.toByte()) {
            throw IOException("File does not start with an NBT Compound tag")
        }
        if (hasBedrockHeader) {
            return offset to true
        }
        if (offset + 3 >= bytes.size) {
            return offset to preferLittleEndian
        }

        val lenA = bytes[offset + 1].toInt() and 0xFF
        val lenB = bytes[offset + 2].toInt() and 0xFF

        val endian = when {
            lenA == 0 && lenB > 0 -> false // Big-Endian root name length
            lenA > 0 && lenB == 0 -> true  // Little-Endian root name length
            lenA == 0 && lenB == 0 -> {
                // Empty root name: inspect first child tag's name length
                val childPos = offset + 3
                if (childPos + 3 < bytes.size) {
                    val childType = bytes[childPos].toInt() and 0xFF
                    if (childType == 0) {
                        preferLittleEndian
                    } else {
                        val cA = bytes[childPos + 1].toInt() and 0xFF
                        val cB = bytes[childPos + 2].toInt() and 0xFF
                        when {
                            cA == 0 && cB > 0 -> false
                            cA > 0 && cB == 0 -> true
                            else -> preferLittleEndian
                        }
                    }
                } else {
                    preferLittleEndian
                }
            }
            else -> preferLittleEndian
        }
        return offset to endian
    }

    private fun readTagPayload(type: Int, cursor: ByteCursor): NbtTag {
        return when (type) {
            0 -> NbtTag.End
            1 -> NbtTag.ByteTag(cursor.readByte())
            2 -> NbtTag.ShortTag(cursor.readShort())
            3 -> NbtTag.IntTag(cursor.readInt())
            4 -> NbtTag.LongTag(cursor.readLong())
            5 -> NbtTag.FloatTag(cursor.readFloat())
            6 -> NbtTag.DoubleTag(cursor.readDouble())
            7 -> {
                val len = cursor.readInt()
                NbtTag.ByteArrayTag(cursor.readBytes(len))
            }
            8 -> NbtTag.StringTag(cursor.readString())
            9 -> {
                val elemType = cursor.readUnsignedByte()
                val count = cursor.readInt()
                if (count < 0 || count > 64_000_000) {
                    throw IOException("Invalid NBT list length: $count")
                }
                val items = ArrayList<NbtTag>(minOf(count, 1024))
                for (i in 0 until count) {
                    items.add(readTagPayload(elemType, cursor))
                }
                NbtTag.ListTag(elemType, items)
            }
            10 -> readCompound(cursor)
            11 -> {
                val len = cursor.readInt()
                NbtTag.IntArrayTag(cursor.readIntArray(len))
            }
            12 -> {
                val len = cursor.readInt()
                NbtTag.LongArrayTag(cursor.readLongArray(len))
            }
            else -> throw IOException("Unknown NBT tag type: $type")
        }
    }

    private fun readCompound(cursor: ByteCursor): NbtTag.CompoundTag {
        val map = LinkedHashMap<String, NbtTag>()
        while (true) {
            val type = cursor.readUnsignedByte()
            if (type == 0) break
            val name = cursor.readString()
            map[name] = readTagPayload(type, cursor)
        }
        return NbtTag.CompoundTag(map)
    }

    private class ByteCursor(
        private val data: ByteArray,
        private var pos: Int,
        private val littleEndian: Boolean
    ) {
        private val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN

        private fun require(count: Int) {
            if (count < 0 || pos + count > data.size) {
                throw EOFException("Unexpected end of NBT data at $pos (need $count, size ${data.size})")
            }
        }

        fun readByte(): Byte {
            require(1)
            return data[pos++]
        }

        fun readUnsignedByte(): Int = readByte().toInt() and 0xFF

        fun readShort(): Short {
            require(2)
            val v = ByteBuffer.wrap(data, pos, 2).order(order).short
            pos += 2
            return v
        }

        fun readUnsignedShort(): Int = readShort().toInt() and 0xFFFF

        fun readInt(): Int {
            require(4)
            val v = ByteBuffer.wrap(data, pos, 4).order(order).int
            pos += 4
            return v
        }

        fun readLong(): Long {
            require(8)
            val v = ByteBuffer.wrap(data, pos, 8).order(order).long
            pos += 8
            return v
        }

        fun readFloat(): Float {
            require(4)
            val v = ByteBuffer.wrap(data, pos, 4).order(order).float
            pos += 4
            return v
        }

        fun readDouble(): Double {
            require(8)
            val v = ByteBuffer.wrap(data, pos, 8).order(order).double
            pos += 8
            return v
        }

        fun readBytes(len: Int): ByteArray {
            if (len < 0) throw IOException("Negative byte array length: $len")
            require(len)
            val out = data.copyOfRange(pos, pos + len)
            pos += len
            return out
        }

        fun readIntArray(len: Int): IntArray {
            if (len < 0) throw IOException("Negative int array length: $len")
            require(len * 4)
            val buf = ByteBuffer.wrap(data, pos, len * 4).order(order)
            val out = IntArray(len)
            for (i in 0 until len) out[i] = buf.int
            pos += len * 4
            return out
        }

        fun readLongArray(len: Int): LongArray {
            if (len < 0) throw IOException("Negative long array length: $len")
            require(len * 8)
            val buf = ByteBuffer.wrap(data, pos, len * 8).order(order)
            val out = LongArray(len)
            for (i in 0 until len) out[i] = buf.long
            pos += len * 8
            return out
        }

        fun readString(): String {
            val len = readUnsignedShort()
            if (len == 0) return ""
            require(len)
            val s = String(data, pos, len, StandardCharsets.UTF_8)
            pos += len
            return s
        }
    }
}
