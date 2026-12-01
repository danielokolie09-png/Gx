package com.example.minecraft.nbt

sealed class NbtTag {
    data object End : NbtTag()
    data class ByteTag(val value: Byte) : NbtTag()
    data class ShortTag(val value: Short) : NbtTag()
    data class IntTag(val value: Int) : NbtTag()
    data class LongTag(val value: Long) : NbtTag()
    data class FloatTag(val value: Float) : NbtTag()
    data class DoubleTag(val value: Double) : NbtTag()
    data class ByteArrayTag(val value: ByteArray) : NbtTag()
    data class StringTag(val value: String) : NbtTag()
    data class ListTag(val elementType: Int, val elements: List<NbtTag>) : NbtTag()
    data class CompoundTag(val entries: Map<String, NbtTag>) : NbtTag() {
        operator fun get(key: String): NbtTag? = entries[key]
        fun compound(key: String): CompoundTag? = entries[key] as? CompoundTag
        fun list(key: String): ListTag? = entries[key] as? ListTag
        fun string(key: String): String? = (entries[key] as? StringTag)?.value
        fun int(key: String): Int? = when (val t = entries[key]) {
            is IntTag -> t.value
            is ShortTag -> t.value.toInt()
            is ByteTag -> t.value.toInt()
            else -> null
        }
        fun short(key: String): Short? = (entries[key] as? ShortTag)?.value
        fun byteArray(key: String): ByteArray? = (entries[key] as? ByteArrayTag)?.value
        fun intArray(key: String): IntArray? = (entries[key] as? IntArrayTag)?.value
        fun longArray(key: String): LongArray? = (entries[key] as? LongArrayTag)?.value
    }
    data class IntArrayTag(val value: IntArray) : NbtTag()
    data class LongArrayTag(val value: LongArray) : NbtTag()
}
