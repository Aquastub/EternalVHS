package com.cyankstudios.eternalvhs.effects

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.OverlayEffect
import com.cyankstudios.eternalvhs.render.VhsVideoEffect

/** Media3 video-editor effects. Camera and imported-video renderers share the same preset model. */
@OptIn(UnstableApi::class)
object VideoVhsEffects {
    fun build(
        stack: EffectStack,
        dateStamp: Boolean,
        watermark: Boolean,
        lutEffect: Effect? = null,
    ): List<Effect> {
        val effects = ArrayList<Effect>()
        effects += VhsVideoEffect(stack)
        if (lutEffect != null) effects += lutEffect
        val overlay = object : CanvasOverlay(true) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 28f
                typeface = Typeface.create("monospace", Typeface.BOLD)
                setShadowLayer(4f, 2f, 2f, Color.BLACK)
            }
            override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
                val width = canvas.width.toFloat()
                val height = canvas.height.toFloat()
                val densityScale = width / 1280f
                paint.textSize = maxOf(16f, 28f * densityScale)
                val margin = maxOf(18f, 28f * densityScale)
                if (dateStamp) {
                    val stamp = java.text.SimpleDateFormat("yyyy:MM:dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                    paint.textAlign = Paint.Align.LEFT
                    canvas.drawText(stamp, margin, height - margin, paint)
                }
                if (watermark) {
                    paint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("ETERNALVHS", width - margin, height - margin, paint)
                }
            }
        }
        if (dateStamp || watermark) {
            effects += OverlayEffect(listOf(overlay))
        }
        return effects
    }
}
