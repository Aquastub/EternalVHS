package com.cyankstudios.eternalvhs.effects

/**
 * Independent, renderer-neutral effect model for EternalVHS.
 * Values are normalized unless a property explicitly represents a count or time.
 * This model is deliberately not a port of Tapee's obfuscated filter descriptor.
 */
data class EffectStack(
    val color: ColorResponse = ColorResponse(),
    val tape: TapeTransport = TapeTransport(),
    val signal: AnalogSignal = AnalogSignal(),
    val film: FilmResponse = FilmResponse(),
    val lens: LensResponse = LensResponse(),
    val temporal: TemporalResponse = TemporalResponse(),
) {
    val isIdentity: Boolean
        get() = color == ColorResponse() && tape == TapeTransport() &&
            signal == AnalogSignal() && film == FilmResponse() &&
            lens == LensResponse() && temporal == TemporalResponse()
}

/** Applies the user's scanline toggle the same way in every mode. */
fun EffectStack.withScanlines(enabled: Boolean): EffectStack = copy(
    signal = signal.copy(scanlineStrength = if (enabled) maxOf(signal.scanlineStrength, 0.22f) else 0f),
)

data class ColorResponse(
    val saturation: Float = 1f,
    val contrast: Float = 1f,
    val brightness: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
)

data class TapeTransport(
    val verticalJitter: Float = 0f,
    val horizontalWobble: Float = 0f,
    val trackingBandStrength: Float = 0f,
    val trackingBandCount: Int = 0,
    val headSwitchNoise: Float = 0f,
    val frameSlip: Float = 0f,
    val dropout: Float = 0f,
)

data class AnalogSignal(
    val chromaBleed: Float = 0f,
    val chromaDelayPixels: Float = 0f,
    val chromaNoise: Float = 0f,
    val lumaNoise: Float = 0f,
    val dotCrawl: Float = 0f,
    val scanlineStrength: Float = 0f,
    val interlaceBlend: Float = 0f,
)

data class FilmResponse(
    val grain: Float = 0f,
    val halation: Float = 0f,
    val vignette: Float = 0f,
    val gateWeave: Float = 0f,
    val lightLeak: Float = 0f,
    val dust: Float = 0f,
)

data class LensResponse(
    val barrelDistortion: Float = 0f,
    val edgeSoftness: Float = 0f,
    val chromaticAberration: Float = 0f,
)

data class TemporalResponse(
    val frameEcho: Float = 0f,
    val frameBlend: Float = 0f,
    val blockDisplacement: Float = 0f,
    val colorTrail: Float = 0f,
)

data class EffectPreset(
    val id: String,
    val title: String,
    val family: String,
    val description: String,
    val stack: EffectStack,
)

/** Original EternalVHS profiles: independent parameter compositions, not copied source presets. */
object EffectPresets {
    val all: List<EffectPreset> = listOf(
        EffectPreset(
            id = "home-vhs",
            title = "Home VHS",
            family = "VHS",
            description = "Soft color, modest chroma bleed and gentle tape instability.",
            stack = EffectStack(
                color = ColorResponse(saturation = 0.88f, contrast = 0.96f, warmth = 0.08f),
                tape = TapeTransport(verticalJitter = 0.08f, horizontalWobble = 0.10f, trackingBandStrength = 0.12f, headSwitchNoise = 0.25f),
                signal = AnalogSignal(chromaBleed = 0.22f, chromaDelayPixels = 1.2f, lumaNoise = 0.08f, scanlineStrength = 0.10f),
            ),
        ),
        EffectPreset(
            id = "worn-generation",
            title = "Worn Generation",
            family = "VHS",
            description = "A softer, noisier copy with unstable tracking.",
            stack = EffectStack(
                color = ColorResponse(saturation = 0.72f, contrast = 0.90f),
                tape = TapeTransport(verticalJitter = 0.22f, horizontalWobble = 0.18f, trackingBandStrength = 0.30f, trackingBandCount = 2, frameSlip = 0.08f, headSwitchNoise = 0.55f, dropout = 0.30f),
                signal = AnalogSignal(chromaBleed = 0.34f, chromaNoise = 0.16f, lumaNoise = 0.18f, dotCrawl = 0.12f),
            ),
        ),
        EffectPreset(
            id = "composite-tv",
            title = "Composite TV",
            family = "CRT / Composite",
            description = "Composite color separation with visible scan structure.",
            stack = EffectStack(
                color = ColorResponse(saturation = 1.05f, contrast = 1.08f),
                signal = AnalogSignal(chromaBleed = 0.28f, chromaDelayPixels = 1.8f, scanlineStrength = 0.34f, dotCrawl = 0.20f),
            ),
        ),
        EffectPreset(
            id = "super-8",
            title = "Super 8",
            family = "Film",
            description = "Warm film response with grain, gate weave and light leaks.",
            stack = EffectStack(
                color = ColorResponse(saturation = 0.92f, contrast = 1.04f, warmth = 0.16f),
                film = FilmResponse(grain = 0.22f, halation = 0.12f, vignette = 0.12f, gateWeave = 0.08f, lightLeak = 0.10f),
            ),
        ),
        EffectPreset(
            id = "camcorder-8mm",
            title = "8mm Camcorder",
            family = "Camcorder",
            description = "Compact-camcorder color with mild edge softness and tape noise.",
            stack = EffectStack(
                color = ColorResponse(saturation = 0.90f, contrast = 1.02f, warmth = 0.04f),
                tape = TapeTransport(verticalJitter = 0.06f, horizontalWobble = 0.06f),
                signal = AnalogSignal(chromaBleed = 0.12f, lumaNoise = 0.10f),
                lens = LensResponse(edgeSoftness = 0.12f),
            ),
        ),
        EffectPreset(
            id = "minidv",
            title = "MiniDV",
            family = "Digital Video",
            description = "Sharper digital-video response with subtle block artifacts.",
            stack = EffectStack(
                color = ColorResponse(saturation = 1.02f, contrast = 1.06f),
                signal = AnalogSignal(interlaceBlend = 0.18f),
                temporal = TemporalResponse(blockDisplacement = 0.10f),
            ),
        ),
        EffectPreset(
            id = "night-vision",
            title = "Night Vision",
            family = "Night",
            description = "Monochrome green response with sensor grain and vignette.",
            stack = EffectStack(
                color = ColorResponse(saturation = 0f, contrast = 1.25f, tint = 0.48f),
                signal = AnalogSignal(lumaNoise = 0.22f, scanlineStrength = 0.12f),
                film = FilmResponse(grain = 0.18f, vignette = 0.22f),
            ),
        ),
        EffectPreset(
            id = "rgb-split",
            title = "RGB Split",
            family = "Glitch",
            description = "Color-channel separation with a restrained one-frame persistence trail.",
            stack = EffectStack(
                color = ColorResponse(saturation = 1.18f, contrast = 1.04f),
                lens = LensResponse(chromaticAberration = 0.20f),
                temporal = TemporalResponse(frameEcho = 0.10f, colorTrail = 0.12f),
            ),
        ),
        EffectPreset(
            id = "tape-echo",
            title = "Tape Echo",
            family = "Temporal",
            description = "A one-frame analog persistence trail with subtle channel residue.",
            stack = EffectStack(
                color = ColorResponse(saturation = 0.92f, contrast = 0.98f),
                tape = TapeTransport(horizontalWobble = 0.06f),
                signal = AnalogSignal(chromaBleed = 0.16f, scanlineStrength = 0.08f),
                temporal = TemporalResponse(frameEcho = 0.32f, colorTrail = 0.24f),
            ),
        ),
        EffectPreset(
            id = "bad-cable",
            title = "Bad Cable",
            family = "Glitch",
            description = "Unstable chroma, horizontal displacement and signal breakup.",
            stack = EffectStack(
                color = ColorResponse(saturation = 1.12f, contrast = 1.08f),
                tape = TapeTransport(verticalJitter = 0.12f, horizontalWobble = 0.14f, trackingBandStrength = 0.16f, dropout = 0.45f),
                signal = AnalogSignal(chromaBleed = 0.40f, chromaNoise = 0.24f, dotCrawl = 0.24f),
                temporal = TemporalResponse(blockDisplacement = 0.16f),
            ),
        ),
    )

    fun byId(id: String?): EffectPreset = all.firstOrNull { it.id == id } ?: all.first()
}
