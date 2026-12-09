package com.cyankstudios.eternalvhs.render

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.cyankstudios.eternalvhs.effects.EffectStack

/** Runs the camera's VHS shader on imported video, for both preview and export. */
@OptIn(UnstableApi::class)
class VhsVideoEffect(private val stack: EffectStack) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(stack, useHdr)

    private class Program(private val stack: EffectStack, useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val program = GlProgram(VERTEX, FRAGMENT)
        private val locations = HashMap<String, Int>()
        private var width = 0
        private var height = 0
        private var history = 0
        private var historyValid = false
        private var programId = 0

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            width = inputWidth
            height = inputHeight
            if (history != 0) GlUtil.deleteTexture(history)
            history = GlUtil.createTexture(width, height, false)
            historyValid = false
            return Size(width, height)
        }

        private fun location(name: String) = locations.getOrPut(name) { GLES20.glGetUniformLocation(programId, name) }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
            program.use()
            val current = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_CURRENT_PROGRAM, current, 0)
            programId = current[0]
            attribute("aPosition", GlUtil.getNormalizedCoordinateBounds())
            attribute("aTexCoord", GlUtil.getTextureCoordinateBounds())
            bind(0, inputTexId, "uTexture")
            bind(1, history, "uHistory")
            bind(2, 0, "uLut")
            bind(3, 0, "uOverlay")
            GLES20.glUniform1f(location("uOverlayEnabled"), 0f)
            // The LUT is applied by Media3 after this pass.
            GLES20.glUniform1f(location("uLutSize"), 0f)
            VhsShader.setUniforms(::location, stack, width, height, ((presentationTimeUs / 1_000_000.0) % 3600.0).toFloat())
            GLES20.glUniform1f(location("uHistoryValid"), if (historyValid) 1f else 0f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, history)
            GLES20.glCopyTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height)
            historyValid = true
            GlUtil.checkGlError()
            } catch (failure: GlUtil.GlException) {
                throw VideoFrameProcessingException(failure, presentationTimeUs)
            }
        }

        private fun attribute(name: String, values: FloatArray) {
            val index = GLES20.glGetAttribLocation(programId, name)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            GLES20.glEnableVertexAttribArray(index)
            GLES20.glVertexAttribPointer(index, 4, GLES20.GL_FLOAT, false, 0, GlUtil.createBuffer(values))
        }

        private fun bind(unit: Int, texture: Int, name: String) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            GLES20.glUniform1i(location(name), unit)
        }

        override fun flush() {
            historyValid = false
            super.flush()
        }

        override fun release() {
            super.release()
            if (history != 0) GlUtil.deleteTexture(history)
            program.delete()
        }
    }

    private companion object {
        const val VERTEX = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord.xy;
            }
        """
        val FRAGMENT = VhsShader.FRAGMENT_SHADER
            .replace("#extension GL_OES_EGL_image_external : require", "")
            .replace("samplerExternalOES", "sampler2D")
    }
}
