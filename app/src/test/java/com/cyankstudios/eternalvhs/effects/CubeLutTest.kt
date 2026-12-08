package com.cyankstudios.eternalvhs.effects

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CubeLutTest {
    @Test
    fun parsesAndInterpolatesIdentityCube() {
        val file = File.createTempFile("identity", ".cube")
        try {
            file.writeText(buildString {
                appendLine("TITLE \"Identity\"")
                appendLine("LUT_3D_SIZE 2")
                for (b in 0..1) for (g in 0..1) for (r in 0..1) {
                    appendLine("$r $g $b")
                }
            })
            val lut = CubeLut.parse(file)
            assertEquals("Identity", lut.title)
            assertArrayEquals(floatArrayOf(0.25f, 0.5f, 0.75f), lut.apply(0.25f, 0.5f, 0.75f), 0.0001f)
        } finally {
            file.delete()
        }
    }
    @Test
    fun createsGlAtlasWithBlueSlicesAndRedAcrossEachSlice() {
        val file = File.createTempFile("atlas", ".cube")
        try {
            file.writeText(buildString {
                appendLine("LUT_3D_SIZE 2")
                for (b in 0..1) for (g in 0..1) for (r in 0..1) {
                    appendLine("$r $g $b")
                }
            })
            val atlas = CubeLut.parse(file).toGlAtlas()
            for (g in 0..1) for (b in 0..1) for (r in 0..1) {
                val pixel = atlas[g * 4 + b * 2 + r]
                assertEquals(255, (pixel ushr 24) and 0xFF)
                assertEquals(r * 255, (pixel ushr 16) and 0xFF)
                assertEquals(g * 255, (pixel ushr 8) and 0xFF)
                assertEquals(b * 255, pixel and 0xFF)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun domainReturnsIndependentArrays() {
        val file = File.createTempFile("domain-copy", ".cube")
        try {
            file.writeText(buildString {
                appendLine("LUT_3D_SIZE 2")
                appendLine("DOMAIN_MIN 0.1 0.2 0.3")
                appendLine("DOMAIN_MAX 0.9 0.8 0.7")
                repeat(8) { appendLine("0 0 0") }
            })
            val lut = CubeLut.parse(file)
            val domain = lut.domain()
            domain.first[0] = -100f
            domain.second[0] = 100f
            val fresh = lut.domain()
            assertEquals(0.1f, fresh.first[0], 0.0001f)
            assertEquals(0.9f, fresh.second[0], 0.0001f)
        } finally {
            file.delete()
        }
    }

    @Test
    fun honorsNonDefaultDomainRange() {
        val file = File.createTempFile("domain", ".cube")
        try {
            file.writeText(buildString {
                appendLine("LUT_3D_SIZE 2")
                appendLine("DOMAIN_MIN 0.2 0.2 0.2")
                appendLine("DOMAIN_MAX 0.8 0.8 0.8")
                for (b in 0..1) for (g in 0..1) for (r in 0..1) appendLine("$r $g $b")
            })
            val lut = CubeLut.parse(file)
            assertArrayEquals(floatArrayOf(0f, 0.5f, 1f), lut.apply(0.2f, 0.5f, 0.8f), 0.0001f)
        } finally {
            file.delete()
        }
    }

    @Test
    fun readsRedFastestRowsWithoutSwappingChannels() {
        val file = File.createTempFile("order", ".cube")
        try {
            // Second row is input red = 1; it must not be read as input blue = 1.
            file.writeText("LUT_3D_SIZE 2\n0 0 0\n0 1 0\n" + "0 0 0\n".repeat(6))
            val lut = CubeLut.parse(file)
            assertArrayEquals(floatArrayOf(0f, 1f, 0f), lut.apply(1f, 0f, 0f), 0.0001f)
            assertArrayEquals(floatArrayOf(0f, 0f, 0f), lut.apply(0f, 0f, 1f), 0.0001f)
            assertEquals(0xFF00FF00.toInt(), lut.toArgbCube()[1][0][0])
            assertEquals(0xFF00FF00.toInt(), lut.toGlAtlas()[1])
        } finally {
            file.delete()
        }
    }
}
