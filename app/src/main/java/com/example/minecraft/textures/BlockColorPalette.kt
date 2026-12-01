package com.example.minecraft.textures

import android.graphics.Color
import kotlin.math.abs

object BlockColorPalette {

    private val dyeColors = mapOf(
        "white" to Color.rgb(234, 236, 237),
        "orange" to Color.rgb(240, 118, 19),
        "magenta" to Color.rgb(189, 68, 179),
        "light_blue" to Color.rgb(58, 175, 217),
        "yellow" to Color.rgb(248, 198, 39),
        "lime" to Color.rgb(112, 185, 25),
        "pink" to Color.rgb(237, 141, 172),
        "gray" to Color.rgb(62, 68, 71),
        "light_gray" to Color.rgb(142, 142, 134),
        "silver" to Color.rgb(142, 142, 134),
        "cyan" to Color.rgb(21, 137, 145),
        "purple" to Color.rgb(121, 42, 172),
        "blue" to Color.rgb(53, 57, 157),
        "brown" to Color.rgb(114, 71, 40),
        "green" to Color.rgb(84, 109, 27),
        "red" to Color.rgb(161, 39, 34),
        "black" to Color.rgb(24, 24, 29)
    )

    private val woodColors = mapOf(
        "oak" to Color.rgb(162, 130, 78),
        "spruce" to Color.rgb(114, 84, 48),
        "birch" to Color.rgb(196, 179, 123),
        "jungle" to Color.rgb(160, 115, 80),
        "acacia" to Color.rgb(168, 90, 50),
        "dark_oak" to Color.rgb(66, 43, 20),
        "mangrove" to Color.rgb(117, 54, 48),
        "cherry" to Color.rgb(226, 178, 172),
        "bamboo" to Color.rgb(193, 173, 80),
        "crimson" to Color.rgb(101, 48, 70),
        "warped" to Color.rgb(43, 104, 99)
    )

    fun colorForBlock(blockState: String): Int {
        val baseName = blockState.substringBefore('[').removePrefix("minecraft:").lowercase()
        val props = parseProps(blockState)

        // Check color property (Bedrock wool/concrete/stained_glass/terracotta)
        val colorProp = props["color"]
        if (colorProp != null && dyeColors.containsKey(colorProp)) {
            val baseColor = dyeColors.getValue(colorProp)
            return if ("glass" in baseName) {
                Color.argb(175, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            } else {
                baseColor
            }
        }

        // Check dye prefix in Java block names (e.g. light_blue_concrete)
        for ((dye, rgb) in dyeColors) {
            if (baseName.startsWith("${dye}_")) {
                return if ("glass" in baseName) {
                    Color.argb(175, Color.red(rgb), Color.green(rgb), Color.blue(rgb))
                } else {
                    rgb
                }
            }
        }

        // Check wood type property or prefix
        val woodProp = props["wood_type"] ?: props["old_log_type"] ?: props["new_log_type"]
        if (woodProp != null && woodColors.containsKey(woodProp)) {
            return woodColors.getValue(woodProp)
        }
        for ((wood, rgb) in woodColors) {
            if (baseName.startsWith("${wood}_") && "leaves" !in baseName) {
                return rgb
            }
        }

        return when {
            "water" in baseName -> Color.argb(185, 45, 115, 220)
            "lava" in baseName -> Color.rgb(235, 92, 20)
            "grass_block" in baseName || baseName == "grass" -> Color.rgb(112, 168, 66)
            "leaves" in baseName || "azalea" in baseName -> Color.argb(225, 76, 134, 48)
            "moss" in baseName -> Color.rgb(92, 128, 56)
            "dirt" in baseName || "mud" in baseName -> Color.rgb(134, 96, 67)
            "sandstone" in baseName -> Color.rgb(218, 207, 160)
            "red_sand" in baseName -> Color.rgb(186, 102, 44)
            "sand" in baseName -> Color.rgb(219, 211, 160)
            "gravel" in baseName -> Color.rgb(131, 127, 126)
            "granite" in baseName -> Color.rgb(154, 107, 89)
            "diorite" in baseName -> Color.rgb(188, 188, 190)
            "andesite" in baseName -> Color.rgb(136, 136, 138)
            "deepslate" in baseName || "basalt" in baseName -> Color.rgb(74, 74, 80)
            "blackstone" in baseName -> Color.rgb(44, 40, 46)
            "obsidian" in baseName -> Color.rgb(28, 18, 44)
            "bedrock" in baseName -> Color.rgb(68, 68, 68)
            "cobblestone" in baseName -> Color.rgb(122, 122, 122)
            "stone_brick" in baseName -> Color.rgb(126, 126, 128)
            "stone" in baseName -> Color.rgb(136, 136, 136)
            "brick" in baseName -> Color.rgb(152, 92, 74)
            "terracotta" in baseName -> Color.rgb(152, 94, 68)
            "quartz" in baseName -> Color.rgb(235, 229, 220)
            "prismarine" in baseName -> Color.rgb(99, 162, 152)
            "sea_lantern" in baseName -> Color.rgb(172, 212, 202)
            "glowstone" in baseName || "shroomlight" in baseName -> Color.rgb(244, 194, 92)
            "gold" in baseName -> Color.rgb(246, 208, 61)
            "iron" in baseName -> Color.rgb(216, 216, 216)
            "diamond" in baseName -> Color.rgb(98, 237, 228)
            "emerald" in baseName -> Color.rgb(42, 203, 87)
            "lapis" in baseName -> Color.rgb(38, 84, 168)
            "redstone" in baseName -> Color.rgb(198, 42, 34)
            "copper" in baseName -> Color.rgb(192, 107, 79)
            "amethyst" in baseName -> Color.rgb(133, 94, 178)
            "coal" in baseName -> Color.rgb(36, 36, 36)
            "netherrack" in baseName -> Color.rgb(111, 54, 52)
            "nether_brick" in baseName -> Color.rgb(48, 24, 29)
            "end_stone" in baseName -> Color.rgb(219, 223, 158)
            "purpur" in baseName -> Color.rgb(168, 121, 168)
            "glass" in baseName -> Color.argb(145, 200, 232, 244)
            "ice" in baseName -> Color.argb(200, 145, 185, 245)
            "snow" in baseName -> Color.rgb(245, 250, 250)
            "torch" in baseName || "lantern" in baseName -> Color.rgb(255, 212, 85)
            "chest" in baseName || "barrel" in baseName -> Color.rgb(148, 108, 52)
            else -> {
                // Deterministic muted architectural tone from block name
                val hash = abs(baseName.hashCode())
                val r = 80 + (hash % 120)
                val g = 80 + ((hash / 13) % 120)
                val b = 80 + ((hash / 29) % 120)
                Color.rgb(r, g, b)
            }
        }
    }

    fun parseProps(blockState: String): Map<String, String> {
        val bracketIdx = blockState.indexOf('[')
        if (bracketIdx < 0) return emptyMap()
        val endIdx = blockState.lastIndexOf(']')
        if (endIdx <= bracketIdx) return emptyMap()
        val inner = blockState.substring(bracketIdx + 1, endIdx)
        val map = HashMap<String, String>()
        for (part in inner.split(',')) {
            val eq = part.indexOf('=')
            if (eq > 0) {
                map[part.substring(0, eq).trim().lowercase()] = part.substring(eq + 1).trim().lowercase()
            }
        }
        return map
    }
}
