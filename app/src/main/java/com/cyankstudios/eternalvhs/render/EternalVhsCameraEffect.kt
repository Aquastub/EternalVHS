package com.cyankstudios.eternalvhs.render

import androidx.camera.core.CameraEffect
import com.cyankstudios.eternalvhs.effects.EffectStack
import java.util.concurrent.Executor
import androidx.core.util.Consumer

/** Routes one GPU effect processor to preview, recording and still-image outputs. */
class EternalVhsCameraEffect(
    executor: Executor,
    val processor: GlVhsSurfaceProcessor,
    errorListener: Consumer<Throwable>,
) : CameraEffect(
    PREVIEW or VIDEO_CAPTURE or IMAGE_CAPTURE,
    executor,
    processor,
    errorListener,
) {
    fun setStack(stack: EffectStack) = processor.setEffectStack(stack)
}
