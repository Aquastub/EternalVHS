package com.cyankstudios.eternalvhs.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectPresetTest {
    @Test
    fun presetIdsAreUniqueAndStable() {
        val ids = EffectPresets.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains("home-vhs"))
        assertTrue(ids.contains("bad-cable"))
    }

    @Test
    fun presetsAreNotIdentityStacks() {
        assertTrue(EffectPresets.all.isNotEmpty())
        EffectPresets.all.forEach { preset ->
            assertFalse("${preset.title} should change the image", preset.stack.isIdentity)
        }
    }

    @Test
    fun presetShaderInputsAreFinite() {
        EffectPresets.all.forEach { preset ->
            val stack = preset.stack
            val values = listOf(
                stack.color.saturation, stack.color.contrast, stack.color.brightness,
                stack.color.warmth, stack.color.tint,
                stack.tape.verticalJitter, stack.tape.horizontalWobble, stack.tape.trackingBandStrength,
                stack.signal.chromaBleed, stack.signal.chromaDelayPixels, stack.signal.chromaNoise,
                stack.signal.lumaNoise, stack.signal.dotCrawl, stack.signal.scanlineStrength,
                stack.signal.interlaceBlend, stack.film.grain, stack.film.halation,
                stack.film.vignette, stack.film.gateWeave, stack.film.lightLeak, stack.film.dust,
                stack.lens.barrelDistortion, stack.lens.edgeSoftness, stack.lens.chromaticAberration,
                stack.temporal.blockDisplacement, stack.temporal.frameEcho, stack.temporal.frameBlend,
                stack.temporal.colorTrail,
            )
            assertTrue("${preset.title} has non-finite values", values.all { it.isFinite() })
        }
    }
}
