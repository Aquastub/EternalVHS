package com.cyankstudios.eternalvhs.effects

import java.io.File
import kotlin.math.floor

/** Small .cube 3D LUT reader for still-image processing. Rows are red-fastest, per the .cube format. */
class CubeLut private constructor(
    val size: Int,
    private val values: FloatArray,
    val title: String,
    private val domainMin: FloatArray,
    private val domainMax: FloatArray,
) {
    /** [r][g][b] cube over the 0..1 input range, with DOMAIN_MIN/MAX baked in. */
    fun toArgbCube(): Array<Array<IntArray>> = Array(size) { r ->
        Array(size) { g ->
            IntArray(size) { b ->
                val max = (size - 1).toFloat()
                val mapped = apply(r / max, g / max, b / max)
                val red = (mapped[0].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val green = (mapped[1].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val blue = (mapped[2].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }
    }

    /** GLES2-compatible 2D atlas: blue slices laid out horizontally, red across X, green down Y. */
    fun toGlAtlas(): IntArray {
        val atlas = IntArray(size * size * size)
        for (green in 0 until size) for (blue in 0 until size) for (red in 0 until size) {
            val source = ((blue * size + green) * size + red) * 3
            val r = (values[source].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val g = (values[source + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val b = (values[source + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val atlasIndex = green * size * size + blue * size + red
            atlas[atlasIndex] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return atlas
    }

    fun domain(): Pair<FloatArray, FloatArray> = domainMin.copyOf() to domainMax.copyOf()

    fun apply(r: Float, g: Float, b: Float): FloatArray {
        fun normalize(value: Float, channel: Int): Float {
            val range = domainMax[channel] - domainMin[channel]
            return if (range == 0f) 0f else ((value - domainMin[channel]) / range).coerceIn(0f, 1f)
        }
        val x = normalize(r, 0) * (size - 1)
        val y = normalize(g, 1) * (size - 1)
        val z = normalize(b, 2) * (size - 1)
        val x0 = floor(x).toInt(); val y0 = floor(y).toInt(); val z0 = floor(z).toInt()
        val x1 = (x0 + 1).coerceAtMost(size - 1)
        val y1 = (y0 + 1).coerceAtMost(size - 1)
        val z1 = (z0 + 1).coerceAtMost(size - 1)
        val fx = x - x0; val fy = y - y0; val fz = z - z0
        val c000 = color(x0, y0, z0); val c100 = color(x1, y0, z0)
        val c010 = color(x0, y1, z0); val c110 = color(x1, y1, z0)
        val c001 = color(x0, y0, z1); val c101 = color(x1, y0, z1)
        val c011 = color(x0, y1, z1); val c111 = color(x1, y1, z1)
        return FloatArray(3) { channel ->
            val c00 = mix(c000[channel], c100[channel], fx)
            val c10 = mix(c010[channel], c110[channel], fx)
            val c01 = mix(c001[channel], c101[channel], fx)
            val c11 = mix(c011[channel], c111[channel], fx)
            mix(mix(c00, c10, fy), mix(c01, c11, fy), fz)
        }
    }

    private fun color(x: Int, y: Int, z: Int): FloatArray {
        val index = ((z * size + y) * size + x) * 3
        return floatArrayOf(values[index], values[index + 1], values[index + 2])
    }

    companion object {
        fun parse(file: File): CubeLut {
            var title = file.nameWithoutExtension
            var size: Int? = null
            val domainMin = floatArrayOf(0f, 0f, 0f)
            val domainMax = floatArrayOf(1f, 1f, 1f)
            val rows = ArrayList<FloatArray>()
            file.forEachLine { raw ->
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty()) return@forEachLine
                val parts = line.split(Regex("\\s+"))
                when (parts[0].uppercase()) {
                    "TITLE" -> title = line.removePrefix(parts[0]).trim().trim('"')
                    "LUT_3D_SIZE" -> size = parts.getOrNull(1)?.toIntOrNull()
                    "DOMAIN_MIN", "DOMAIN_MAX" -> {
                        require(parts.size >= 4) { "${parts[0]} needs three channel values" }
                        val target = if (parts[0].uppercase() == "DOMAIN_MIN") domainMin else domainMax
                        for (channel in 0..2) target[channel] = parts[channel + 1].toFloatOrNull()
                            ?: throw IllegalArgumentException("Invalid ${parts[0]} value")
                    }
                    else -> if (parts.size >= 3) {
                        val triple = parts.take(3).mapNotNull { it.toFloatOrNull() }
                        if (triple.size == 3) rows += triple.toFloatArray()
                    }
                }
            }
            val dimension = requireNotNull(size) { "Missing LUT_3D_SIZE" }
            require(dimension in 2..64) { "LUT size must be between 2 and 64" }
            require(rows.size == dimension * dimension * dimension) {
                "Expected ${dimension * dimension * dimension} color rows, found ${rows.size}"
            }
            for (channel in 0..2) require(domainMax[channel] > domainMin[channel]) { "DOMAIN_MAX must exceed DOMAIN_MIN" }
            return CubeLut(dimension, rows.flatMap { it.asIterable() }.toFloatArray(), title, domainMin, domainMax)
        }

        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    }
}
