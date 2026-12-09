package com.cyankstudios.eternalvhs.render

import android.graphics.SurfaceTexture
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.camera.core.SurfaceOutput
import androidx.camera.core.SurfaceProcessor
import androidx.camera.core.SurfaceRequest
import com.cyankstudios.eternalvhs.effects.EffectStack
import com.cyankstudios.eternalvhs.effects.CubeLut
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.core.util.Consumer

/**
 * CameraX GPU processor. One external camera texture is rendered into every active CameraX
 * output, so the same effect graph feeds the viewfinder, video encoder and still capture.
 * All EGL/GLES work is confined to one HandlerThread.
 */
class GlVhsSurfaceProcessor(
    initialStack: EffectStack = EffectStack(),
    private val errorListener: (Throwable) -> Unit = {},
) : SurfaceProcessor, AutoCloseable {
    private val thread = HandlerThread("EternalVHS-GL").apply { start() }
    private val handler = Handler(thread.looper)
    private val glExecutor = Executor { command -> handler.post(command) }
    private val stack = AtomicReference(initialStack)
    private data class InputStream(val texture: SurfaceTexture, val surface: Surface, val textureId: Int)
    private val inputs = ArrayList<InputStream>()
    private var activeInput: InputStream? = null
    private val outputs = LinkedHashMap<SurfaceOutput, EGLSurface>()
    private val vertexBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texCoordBuffer = floatBuffer(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
    private val uniformLocations = HashMap<String, Int>()
    private val attributeLocations = HashMap<String, Int>()

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var historyTexture = 0
    private var nextHistoryTexture = 0
    private var historyWidth = 0
    private var historyHeight = 0
    private var historyValid = false
    private var lutTexture = 0
    private var lutSize = 0
    private var lutDomainMin = floatArrayOf(0f, 0f, 0f)
    private var lutDomainMax = floatArrayOf(1f, 1f, 1f)
    private var overlayTexture = 0
    private var overlayDateStamp = false
    private var overlayWatermark = false
    private var overlayMinute = Long.MIN_VALUE
    private val overlayDateFormat = SimpleDateFormat("yyyy:MM:dd HH:mm", Locale.getDefault())
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 28f
        typeface = Typeface.create("monospace", Typeface.BOLD)
        setShadowLayer(4f, 2f, 2f, android.graphics.Color.BLACK)
    }
    private var closed = false
    private val transform = FloatArray(16)
    private val updatedTransform = FloatArray(16)

    fun setEffectStack(value: EffectStack) {
        stack.set(value)
        handler.post { historyValid = false }
    }

    /** Configures a transparent, screen-space overlay shared by preview, still and video outputs. */
    fun setOverlayOptions(dateStamp: Boolean, watermark: Boolean) {
        handler.post {
            if (closed) return@post
            overlayDateStamp = dateStamp
            overlayWatermark = watermark
            overlayMinute = Long.MIN_VALUE
        }
    }

    /** Uploads a user-provided .cube LUT as a GLES2-compatible 2D atlas. */
    fun setLut(value: CubeLut?) {
        handler.post {
            if (closed) return@post
            try {
                ensureGl()
                if (value == null) {
                    if (lutTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(lutTexture), 0)
                    lutTexture = 0
                    lutSize = 0
                    lutDomainMin = floatArrayOf(0f, 0f, 0f)
                    lutDomainMax = floatArrayOf(1f, 1f, 1f)
                    return@post
                }

                val size = value.size
                val atlasWidth = size.toLong() * size
                val maxTexture = IntArray(1)
                GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexture, 0)
                require(atlasWidth <= maxTexture[0].toLong()) {
                    "This device's maximum texture size (${maxTexture[0]} px) is too small for a ${size}³ LUT atlas"
                }

                // GLES expects byte-ordered RGBA. Android ARGB integers are BGRA in memory
                // on little-endian devices, so pack the channels explicitly.
                val pixels = value.toGlAtlas()
                val rgba = ByteBuffer.allocateDirect(pixels.size * 4).order(ByteOrder.nativeOrder())
                pixels.forEach { pixel ->
                    rgba.put(((pixel ushr 16) and 0xFF).toByte())
                    rgba.put(((pixel ushr 8) and 0xFF).toByte())
                    rgba.put((pixel and 0xFF).toByte())
                    rgba.put(((pixel ushr 24) and 0xFF).toByte())
                }
                rgba.position(0)

                for (i in 0 until 8) {
                    if (GLES20.glGetError() == GLES20.GL_NO_ERROR) break
                }
                val ids = IntArray(1)
                GLES20.glGenTextures(1, ids, 0)
                val candidateTexture = ids[0]
                check(candidateTexture != 0) { "Could not allocate the LUT texture" }
                try {
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, candidateTexture)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size * size, size, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba)
                    val glError = GLES20.glGetError()
                    check(glError == GLES20.GL_NO_ERROR) { "LUT texture upload failed (OpenGL error 0x${glError.toString(16)})" }

                    val domain = value.domain()
                    val previousTexture = lutTexture
                    lutTexture = candidateTexture
                    lutSize = size
                    lutDomainMin = domain.first
                    lutDomainMax = domain.second
                    if (previousTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(previousTexture), 0)
                } catch (failure: Throwable) {
                    GLES20.glDeleteTextures(1, intArrayOf(candidateTexture), 0)
                    throw failure
                }
            } catch (failure: Throwable) {
                errorListener(failure)
            }
        }
    }

    override fun onInputSurface(request: SurfaceRequest) {
        handler.post {
            if (closed) {
                request.willNotProvideSurface()
                return@post
            }
            try {
                ensureGl()
                val textureId = createExternalTexture()
                val texture = SurfaceTexture(textureId)
                texture.setDefaultBufferSize(request.resolution.width, request.resolution.height)
                val surface = Surface(texture)
                val input = InputStream(texture, surface, textureId)
                inputs.add(input)
                activeInput = input
                historyValid = false
                request.provideSurface(surface, glExecutor, Consumer {
                    handler.post {
                        inputs.remove(input)
                        if (activeInput === input) {
                            activeInput = inputs.lastOrNull()
                            historyValid = false
                        }
                        texture.setOnFrameAvailableListener(null)
                        texture.release()
                        surface.release()
                        GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
                    }
                })
                texture.setOnFrameAvailableListener({ source -> onFrame(source) }, handler)
            } catch (failure: Throwable) {
                request.willNotProvideSurface()
                errorListener(failure)
            }
        }
    }

    override fun onOutputSurface(surfaceOutput: SurfaceOutput) {
        handler.post {
            if (closed) {
                surfaceOutput.close()
                return@post
            }
            try {
                ensureGl()
                val surface = surfaceOutput.getSurface(glExecutor, Consumer {
                    handler.post {
                        val eglSurface = outputs.remove(surfaceOutput)
                        if (eglSurface != null && eglSurface != EGL14.EGL_NO_SURFACE) {
                            if (pbuffer != EGL14.EGL_NO_SURFACE) {
                                EGL14.eglMakeCurrent(eglDisplay, pbuffer, pbuffer, eglContext)
                            }
                            EGL14.eglDestroySurface(eglDisplay, eglSurface)
                        }
                        surfaceOutput.close()
                    }
                })
                val eglSurface = EGL14.eglCreateWindowSurface(
                    eglDisplay, checkNotNull(eglConfig), surface,
                    intArrayOf(EGL14.EGL_NONE), 0
                )
                check(eglSurface != EGL14.EGL_NO_SURFACE) { "Could not create CameraX output surface" }
                outputs[surfaceOutput] = eglSurface
            } catch (failure: Throwable) {
                errorListener(failure)
                surfaceOutput.close()
            }
        }
    }

    private fun onFrame(source: SurfaceTexture) {
        val input = inputs.firstOrNull { it.texture === source } ?: return
        if (closed) return
        try {
            source.updateTexImage()
            if (input !== activeInput) return
            source.getTransformMatrix(transform)
            val timestampNs = source.timestamp
            val activeStack = stack.get()
            val temporalEnabled = activeStack.temporal.frameEcho > 0f || activeStack.temporal.colorTrail > 0f
            val outputSnapshot = outputs.toList()
            if (overlayDateStamp || overlayWatermark) ensureOverlayTexture()
            val firstSize = if (temporalEnabled) outputSnapshot.firstOrNull()?.first?.size else null
            if (firstSize != null) ensureHistoryTextures(firstSize.width, firstSize.height)
            var historyCopied = false
            outputSnapshot.forEach { (output, eglSurface) ->
                if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return@forEach
                output.updateTransformMatrix(updatedTransform, transform)
                val size = output.size
                if (temporalEnabled && !historyCopied && (size.width != historyWidth || size.height != historyHeight)) {
                    ensureHistoryTextures(size.width, size.height)
                }
                GLES20.glViewport(0, 0, size.width, size.height)
                drawFrame(updatedTransform, size.width, size.height, timestampNs, activeStack, input.textureId, historyTexture, historyValid)
                if (temporalEnabled && !historyCopied && historyTexture != 0 && size.width == historyWidth && size.height == historyHeight) {
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, nextHistoryTexture)
                    GLES20.glCopyTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, 0, 0, size.width, size.height)
                    historyCopied = true
                }
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, timestampNs)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            }
            if (historyCopied) {
                val previous = historyTexture
                historyTexture = nextHistoryTexture
                nextHistoryTexture = previous
                historyValid = true
            }
            if (outputs.isEmpty() && pbuffer != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, pbuffer, pbuffer, eglContext)
            }
        } catch (failure: Throwable) {
            errorListener(failure)
        }
    }

    private fun ensureOverlayTexture() {
        val now = System.currentTimeMillis()
        val minute = if (overlayDateStamp) now / 60_000L else Long.MAX_VALUE
        if (overlayTexture != 0 && overlayMinute == minute) return

        val width = 1280
        val height = 720
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val margin = 28f
            overlayPaint.textSize = 28f
            if (overlayDateStamp) {
                overlayPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(overlayDateFormat.format(Date(now)), margin, height - margin, overlayPaint)
            }
            if (overlayWatermark) {
                overlayPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText("ETERNALVHS", width - margin, height - margin, overlayPaint)
            }

            if (overlayTexture == 0) {
                val ids = IntArray(1)
                GLES20.glGenTextures(1, ids, 0)
                overlayTexture = ids[0]
                check(overlayTexture != 0) { "Could not allocate the camera overlay texture" }
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexture)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            } else {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexture)
            }
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            val error = GLES20.glGetError()
            check(error == GLES20.GL_NO_ERROR) { "Camera overlay upload failed (OpenGL error 0x${error.toString(16)})" }
            overlayMinute = minute
        } finally {
            bitmap.recycle()
        }
    }

    private fun ensureHistoryTextures(width: Int, height: Int) {
        if (historyWidth == width && historyHeight == height && historyTexture != 0 && nextHistoryTexture != 0) return
        if (historyTexture != 0 || nextHistoryTexture != 0) {
            GLES20.glDeleteTextures(2, intArrayOf(historyTexture, nextHistoryTexture), 0)
        }
        val ids = IntArray(2)
        GLES20.glGenTextures(2, ids, 0)
        historyTexture = ids[0]
        nextHistoryTexture = ids[1]
        listOf(historyTexture, nextHistoryTexture).forEach { id ->
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        }
        historyWidth = width
        historyHeight = height
        historyValid = false
    }

    private fun ensureGl() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) return
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "No EGL display" }
        val versions = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, versions, 0, versions, 1)) { "EGL init failed" }
        check(EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API)) { "Could not bind the OpenGL ES API" }
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "No compatible EGL config"
        }
        eglConfig = configs[0]
        val contextAttributes = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        val config = checkNotNull(eglConfig)
        eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttributes, 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "Could not create GLES2 context" }
        pbuffer = EGL14.eglCreatePbufferSurface(eglDisplay, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(pbuffer != EGL14.EGL_NO_SURFACE) { "Could not create EGL pbuffer" }
        check(EGL14.eglMakeCurrent(eglDisplay, pbuffer, pbuffer, eglContext)) { "Could not make EGL context current" }

        program = createProgram(VERTEX_SHADER, VhsShader.FRAGMENT_SHADER)
    }

    private fun createExternalTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun drawFrame(matrix: FloatArray, width: Int, height: Int, timestampNs: Long, effect: EffectStack, inputTextureId: Int, historyTextureId: Int, hasHistory: Boolean) {
        GLES20.glUseProgram(program)
        val position = attribute("aPosition")
        val texCoord = attribute("aTexCoord")
        vertexBuffer.position(0)
        texCoordBuffer.position(0)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(texCoord)
        GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, inputTextureId)
        uniform1i("uTexture", 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, historyTextureId)
        uniform1i("uHistory", 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexture)
        uniform1i("uLut", 2)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexture)
        uniform1i("uOverlay", 3)
        uniform1f("uOverlayEnabled", if (overlayDateStamp || overlayWatermark) 1f else 0f)
        uniform1f("uLutSize", lutSize.toFloat())
        uniform3f("uLutDomainMin", lutDomainMin[0], lutDomainMin[1], lutDomainMin[2])
        uniform3f("uLutDomainMax", lutDomainMax[0], lutDomainMax[1], lutDomainMax[2])
        uniformMatrix4("uTexMatrix", matrix)
        VhsShader.setUniforms(::uniformLocation, effect, width, height, ((timestampNs / 1_000_000_000.0) % 3600.0).toFloat())
        uniform1f("uHistoryValid", if (hasHistory) 1f else 0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(texCoord)
    }

    private fun uniformLocation(name: String): Int = uniformLocations.getOrPut(name) { GLES20.glGetUniformLocation(program, name) }
    private fun attribute(name: String): Int = attributeLocations.getOrPut(name) { GLES20.glGetAttribLocation(program, name) }
    private fun uniform1i(name: String, value: Int) { GLES20.glUniform1i(uniformLocation(name), value) }
    private fun uniform1f(name: String, value: Float) { GLES20.glUniform1f(uniformLocation(name), value) }
    private fun uniform2f(name: String, x: Float, y: Float) { GLES20.glUniform2f(uniformLocation(name), x, y) }
    private fun uniform3f(name: String, x: Float, y: Float, z: Float) { GLES20.glUniform3f(uniformLocation(name), x, y, z) }
    private fun uniformMatrix4(name: String, value: FloatArray) { GLES20.glUniformMatrix4fv(uniformLocation(name), 1, false, value, 0) }

    private fun floatBuffer(values: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(values.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(values); position(0) }

    private fun createProgram(vertex: String, fragment: String): Int {
        val vertexId = compileShader(GLES20.GL_VERTEX_SHADER, vertex)
        val fragmentId = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment)
        val result = GLES20.glCreateProgram()
        GLES20.glAttachShader(result, vertexId)
        GLES20.glAttachShader(result, fragmentId)
        GLES20.glLinkProgram(result)
        val status = IntArray(1)
        GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { "Shader link failed: ${GLES20.glGetProgramInfoLog(result)}" }
        GLES20.glDeleteShader(vertexId)
        GLES20.glDeleteShader(fragmentId)
        return result
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}" }
        return shader
    }

    override fun close() {
        handler.post {
            closed = true
            if (eglDisplay != EGL14.EGL_NO_DISPLAY && pbuffer != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, pbuffer, pbuffer, eglContext)
            }
            outputs.toMap().forEach { (output, surface) ->
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, surface)
                output.close()
            }
            outputs.clear()
            inputs.toList().forEach { input ->
                input.texture.setOnFrameAvailableListener(null)
                input.texture.release()
                input.surface.release()
            }
            inputs.clear()
            activeInput = null
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, pbuffer, pbuffer, eglContext)
                if (program != 0) GLES20.glDeleteProgram(program)
                if (lutTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(lutTexture), 0)
                if (overlayTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(overlayTexture), 0)
                if (historyTexture != 0 || nextHistoryTexture != 0) {
                    GLES20.glDeleteTextures(2, intArrayOf(historyTexture, nextHistoryTexture), 0)
                }
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (pbuffer != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, pbuffer)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            thread.quitSafely()
        }
    }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """
    }
}
