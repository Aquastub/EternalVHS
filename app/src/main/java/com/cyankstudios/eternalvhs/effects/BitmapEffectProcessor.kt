package com.cyankstudios.eternalvhs.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** CPU still-image renderer. Caps working dimensions to keep memory use reasonable on phones. */
object BitmapEffectProcessor {
    fun render(
        source: Bitmap,
        stack: EffectStack,
        lut: CubeLut? = null,
        stamp: String? = null,
        watermark: Boolean = true,
        maxDimension: Int = 2048,
    ): Bitmap {
        val scale = min(1f, maxDimension.toFloat() / max(source.width, source.height).toFloat())
        val width = max(1, (source.width * scale).toInt())
        val height = max(1, (source.height * scale).toInt())
        val input = if (width != source.width || height != source.height)
            Bitmap.createScaledBitmap(source, width, height, true) else source
        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        val output = IntArray(pixels.size)
        val c = stack.color
        val signal = stack.signal
        val film = stack.film
        val tape = stack.tape
        for (y in 0 until height) {
            val rowShift = (kotlin.math.sin(y * 0.07).toFloat() * tape.horizontalWobble * 2.5f).toInt()
            for (x in 0 until width) {
                val sx = (x + rowShift).coerceIn(0, width - 1)
                val sourceIndex = y * width + sx
                val color = pixels[sourceIndex]
                var r = Color.red(color) / 255f
                var g = Color.green(color) / 255f
                var b = Color.blue(color) / 255f
                if (signal.chromaBleed > 0f) {
                    val neighbor = pixels[y * width + (sx - max(1, signal.chromaDelayPixels.toInt())).coerceAtLeast(0)]
                    val nr = Color.red(neighbor) / 255f
                    val nb = Color.blue(neighbor) / 255f
                    r = mix(r, nr, signal.chromaBleed * 0.28f)
                    b = mix(b, nb, signal.chromaBleed * 0.28f)
                }
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                r = mix(luma, r, c.saturation)
                g = mix(luma, g, c.saturation)
                b = mix(luma, b, c.saturation)
                r = (r - 0.5f) * c.contrast + 0.5f + c.brightness + c.warmth * 0.12f
                g = (g - 0.5f) * c.contrast + 0.5f + c.tint * 0.18f
                b = (b - 0.5f) * c.contrast + 0.5f - c.warmth * 0.10f - c.tint * 0.12f
                if (lut != null) {
                    val mapped = lut.apply(r, g, b)
                    r = mapped[0]; g = mapped[1]; b = mapped[2]
                }
                val scan = if (signal.scanlineStrength > 0f && y % 2 == 0) 1f - signal.scanlineStrength * 0.16f else 1f
                val noise = (noiseAt(x, y) - 0.5f) * (signal.lumaNoise + signal.chromaNoise + film.grain) * 0.22f
                val centerX = (x - width * 0.5f) / (width * 0.5f)
                val centerY = (y - height * 0.5f) / (height * 0.5f)
                val vignette = 1f - film.vignette * min(0.75f, (centerX * centerX + centerY * centerY) * 0.30f)
                val tracking = if (tape.trackingBandStrength > 0f && y % max(32, height / 8) < 2) 1f - tape.trackingBandStrength * 0.45f else 1f
                r = (r + noise) * scan * vignette * tracking
                g = (g + noise) * scan * vignette * tracking
                b = (b + noise) * scan * vignette * tracking
                val peak = max(r, max(g, b))
                r += max(0f, peak - 0.78f) * film.halation * 0.30f
                g += max(0f, peak - 0.78f) * film.halation * 0.13f
                b += max(0f, peak - 0.78f) * film.halation * 0.04f
                val dust = if (film.dust > 0f && noiseAt(x / 2, y / 2) > 0.997f) film.dust * 0.55f else 0f
                val leak = max(0f, 1f - sqrt(((x.toFloat() / width - 0.08f) * 1.1f).let { it * it } + ((y.toFloat() / height - 0.88f) * 1.3f).let { it * it }) * 1.8f) * film.lightLeak
                r += dust + leak * 0.24f; g += dust + leak * 0.10f; b += dust + leak * 0.025f
                output[y * width + x] = Color.rgb(channel(r), channel(g), channel(b))
            }
        }
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(output, 0, width, 0, 0, width, height)
        if (input !== source) input.recycle()
        if (stamp.isNullOrBlank() && !watermark) return result
        val canvas = Canvas(result)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = max(16f, width * 0.022f)
            typeface = Typeface.create("monospace", Typeface.BOLD)
            setShadowLayer(3f, 1f, 1f, Color.BLACK)
        }
        val margin = max(18f, width * 0.035f)
        stamp?.let { canvas.drawText(it, margin, result.height - margin, textPaint) }
        if (watermark) {
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.alpha = 210
            canvas.drawText("ETERNALVHS", result.width - margin, result.height - margin, textPaint)
        }
        return result
    }

    private fun channel(value: Float) = (value.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    private fun mix(a: Float, b: Float, amount: Float) = a + (b - a) * amount.coerceIn(0f, 1f)
    private fun noiseAt(x: Int, y: Int): Float {
        val n = kotlin.math.sin(x * 12.9898 + y * 78.233) * 43758.5453
        return (n - kotlin.math.floor(n)).toFloat()
    }
}
