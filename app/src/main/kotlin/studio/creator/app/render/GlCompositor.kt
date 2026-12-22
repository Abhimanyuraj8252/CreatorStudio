package studio.creator.app.render

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import studio.creator.core.model.Canvas
import studio.creator.core.model.ClipKind
import studio.creator.core.model.FrameGeometry
import studio.creator.core.model.FrameLayer
import studio.creator.core.model.ResolvedLook
import studio.creator.core.model.UvRect
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

class GlRenderException(message: String) : Exception(message)

/**
 * One OpenGL ES 3 context that composites [FrameLayer]s. Use it from one thread only.
 * Create it with [init] and free it with [release]. The same code renders the GPU preview
 * (into a frame buffer) and export frames (into the encoder input surface).
 */
class GlCompositor {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var windowTarget: Surface? = null
    private var windowWidth = 0
    private var windowHeight = 0
    private var fbo = 0
    private var fboTexture = 0
    private var fboWidth = 0
    private var fboHeight = 0
    private var program = 0
    private var uTexture = -1
    private var uAlpha = -1
    private var uMode = -1
    private var uColor = -1
    private var uBrightness = -1
    private var uContrast = -1
    private var uSaturation = -1
    private var uGain = -1
    private var texture = 0
    private val positionBuffer: FloatBuffer =
        floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texCoordBuffer: FloatBuffer = floatBuffer(FloatArray(8))

    fun init() {
        if (display != EGL14.EGL_NO_DISPLAY) return
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) throw GlRenderException("No EGL display.")
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            display = EGL14.EGL_NO_DISPLAY
            throw GlRenderException("EGL could not start.")
        }
        try {
            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT or EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, count, 0) || count[0] <= 0) {
                throw GlRenderException("No OpenGL ES 3 display configuration.")
            }
            config = configs[0]
            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) throw GlRenderException("Could not create the OpenGL ES 3 context.")
            pbuffer = EGL14.eglCreatePbufferSurface(
                display,
                config,
                intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
                0,
            )
            if (pbuffer == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context)) {
                throw GlRenderException("Could not make the OpenGL context current.")
            }
            setupProgram()
        } catch (e: Exception) {
            release()
            throw e
        }
    }

    /** Renders one frame into [target] and swaps it. [presentationTimeNanos] sets the frame time for Surface input. */
    fun renderToSurface(
        target: Surface,
        width: Int,
        height: Int,
        canvas: Canvas,
        layers: List<FrameLayer>,
        presentationTimeNanos: Long? = null,
        bitmapFor: (FrameLayer) -> Bitmap?,
    ) {
        if (width <= 0 || height <= 0) throw GlRenderException("Invalid output size.")
        if (display == EGL14.EGL_NO_DISPLAY) throw GlRenderException("The OpenGL context is not started.")
        if (windowTarget !== target || windowWidth != width || windowHeight != height) {
            val created = EGL14.eglCreateWindowSurface(display, config, target, intArrayOf(EGL14.EGL_NONE), 0)
            if (created == EGL14.EGL_NO_SURFACE) throw GlRenderException("Could not create the encoder surface.")
            if (!EGL14.eglMakeCurrent(display, created, created, context)) {
                EGL14.eglDestroySurface(display, created)
                throw GlRenderException("Could not make the encoder surface current.")
            }
            releaseWindowSurface()
            windowSurface = created
            windowTarget = target
            windowWidth = width
            windowHeight = height
        }
        drawLayers(width, height, canvas, layers, bitmapFor)
        if (presentationTimeNanos != null) EGLExt.eglPresentationTimeANDROID(display, windowSurface, presentationTimeNanos)
        if (!EGL14.eglSwapBuffers(display, windowSurface)) throw GlRenderException("Could not present the frame to the encoder.")
    }

    /** Renders one frame off-screen and returns it as a bitmap. */
    fun renderToBitmap(
        width: Int,
        height: Int,
        canvas: Canvas,
        layers: List<FrameLayer>,
        bitmapFor: (FrameLayer) -> Bitmap?,
    ): Bitmap {
        if (display == EGL14.EGL_NO_DISPLAY) throw GlRenderException("The OpenGL context is not started.")
        ensureFbo(width, height)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        try {
            drawLayers(width, height, canvas, layers, bitmapFor)
            GLES20.glFinish()
            return readPixels(width, height)
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        }
    }

    fun release() {
        releaseWindowSurface()
        if (display != EGL14.EGL_NO_DISPLAY) {
            if (context != EGL14.EGL_NO_CONTEXT) {
                runCatching {
                    if (fbo != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
                    if (fboTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(fboTexture), 0)
                    if (texture != 0) GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
                    if (program != 0) GLES20.glDeleteProgram(program)
                }
                runCatching { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) }
                if (pbuffer != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, pbuffer)
                EGL14.eglDestroyContext(display, context)
                EGL14.eglReleaseThread()
            }
            EGL14.eglTerminate(display)
        }
        fbo = 0
        fboTexture = 0
        texture = 0
        fboWidth = 0
        fboHeight = 0
        program = 0
        pbuffer = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        config = null
        display = EGL14.EGL_NO_DISPLAY
    }

    private fun releaseWindowSurface() {
        if (windowSurface != EGL14.EGL_NO_SURFACE && display != EGL14.EGL_NO_DISPLAY) {
            if (EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW) == windowSurface) {
                runCatching { EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context) }
            }
            EGL14.eglDestroySurface(display, windowSurface)
        }
        windowSurface = EGL14.EGL_NO_SURFACE
        windowTarget = null
        windowWidth = 0
        windowHeight = 0
    }

    private fun ensureFbo(width: Int, height: Int) {
        if (fbo != 0 && fboWidth == width && fboHeight == height) return
        if (fbo != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        if (fboTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(fboTexture), 0)
        fbo = 0
        fboTexture = 0
        val createdFbo = IntArray(1)
        GLES20.glGenFramebuffers(1, createdFbo, 0)
        fbo = createdFbo[0]
        val createdTexture = IntArray(1)
        GLES20.glGenTextures(1, createdTexture, 0)
        fboTexture = createdTexture[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexture)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, fboTexture, 0)
        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) throw GlRenderException("Could not create the preview frame buffer (status $status).")
        fboWidth = width
        fboHeight = height
    }

    private fun drawLayers(
        width: Int,
        height: Int,
        canvas: Canvas,
        layers: List<FrameLayer>,
        bitmapFor: (FrameLayer) -> Bitmap?,
    ) {
        GLES20.glViewport(0, 0, width, height)
        val bg = canvas.backgroundArgb
        GLES20.glClearColor(((bg shr 16) and 0xFF) / 255f, ((bg shr 8) and 0xFF) / 255f, (bg and 0xFF) / 255f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, positionBuffer)
        for (layer in layers) {
            if (layer.alpha <= 0f) continue
            when (layer.kind) {
                ClipKind.COLOR -> drawColor(layer.colorArgb, layer.alpha)
                ClipKind.AUDIO -> Unit
                ClipKind.TEXT -> {
                    val bitmap = runCatching { TextRasterizer.rasterize(layer.text.orEmpty(), width, height, layer.textStyle) }.getOrNull()
                    if (bitmap != null) {
                        drawBitmap(bitmap, layer.alpha, UvRect(0f, 0f, 1f, 1f))
                        bitmap.recycle()
                    }
                }
                ClipKind.VIDEO, ClipKind.IMAGE -> {
                    val bitmap = bitmapFor(layer)
                    if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                        drawBitmap(
                            bitmap,
                            layer.alpha,
                            FrameGeometry.centerCropUv(bitmap.width, bitmap.height, width, height),
                            layer.look,
                        )
                    } else {
                        drawColor(layer.colorArgb, layer.alpha * 0.3f)
                    }
                }
            }
        }
        GLES20.glDisableVertexAttribArray(0)
        GLES20.glUseProgram(0)
    }

    private fun drawBitmap(bitmap: Bitmap, alpha: Float, crop: UvRect, look: ResolvedLook = ResolvedLook.IDENTITY) {
        if (texture == 0) {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            texture = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glUniform1i(uTexture, 0)
        GLES20.glUniform1f(uAlpha, alpha)
        GLES20.glUniform1i(uMode, 0)
        applyLook(look)
        drawQuad(crop)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    private fun drawColor(argb: Long, alpha: Float) {
        GLES20.glUniform1f(uAlpha, alpha)
        GLES20.glUniform1i(uMode, 1)
        GLES20.glUniform4f(
            uColor,
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
            1f,
        )
        applyLook(ResolvedLook.IDENTITY)
        drawQuad(UvRect(0f, 0f, 1f, 1f))
    }

    private fun applyLook(look: ResolvedLook) {
        GLES20.glUniform1f(uBrightness, look.brightness)
        GLES20.glUniform1f(uContrast, look.contrast)
        GLES20.glUniform1f(uSaturation, look.saturation)
        GLES20.glUniform3f(uGain, look.gainRed, look.gainGreen, look.gainBlue)
    }

    private fun drawQuad(crop: UvRect) {
        // Texture row 0 is the top of the bitmap, so the top of the screen uses v0.
        texCoordBuffer.clear()
        texCoordBuffer.put(crop.u0).put(crop.v1)
        texCoordBuffer.put(crop.u1).put(crop.v1)
        texCoordBuffer.put(crop.u0).put(crop.v0)
        texCoordBuffer.put(crop.u1).put(crop.v0)
        texCoordBuffer.position(0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(1)
    }

    private fun readPixels(width: Int, height: Int): Bitmap {
        val buffer = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.LITTLE_ENDIAN)
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
        val pixels = IntArray(width * height)
        val row = IntArray(width)
        for (y in 0 until height) {
            // OpenGL rows start at the bottom; bitmaps start at the top.
            buffer.position((height - 1 - y) * width * 4)
            for (x in 0 until width) {
                val r = buffer.get().toInt() and 0xFF
                val g = buffer.get().toInt() and 0xFF
                val b = buffer.get().toInt() and 0xFF
                val a = buffer.get().toInt() and 0xFF
                row[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            System.arraycopy(row, 0, pixels, y * width, width)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun setupProgram() {
        val vertex = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        val created = GLES20.glCreateProgram()
        GLES20.glAttachShader(created, vertex)
        GLES20.glAttachShader(created, fragment)
        GLES20.glBindAttribLocation(created, 0, "aPosition")
        GLES20.glBindAttribLocation(created, 1, "aTexCoord")
        GLES20.glLinkProgram(created)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(created, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        if (linked[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(created)
            GLES20.glDeleteProgram(created)
            throw GlRenderException("Shader link failed: $log")
        }
        program = created
        uTexture = GLES20.glGetUniformLocation(program, "uTexture")
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha")
        uMode = GLES20.glGetUniformLocation(program, "uMode")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uBrightness = GLES20.glGetUniformLocation(program, "uBrightness")
        uContrast = GLES20.glGetUniformLocation(program, "uContrast")
        uSaturation = GLES20.glGetUniformLocation(program, "uSaturation")
        uGain = GLES20.glGetUniformLocation(program, "uGain")
        if (uTexture < 0 || uAlpha < 0 || uMode < 0 || uColor < 0 ||
            uBrightness < 0 || uContrast < 0 || uSaturation < 0 || uGain < 0
        ) {
            throw GlRenderException("Shader uniforms are missing.")
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw GlRenderException("Shader compile failed: $log")
        }
        return shader
    }

    private companion object {
        fun floatBuffer(values: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(values)
                position(0)
            }

        const val VERTEX_SHADER = """
            #version 300 es
            layout(location = 0) in vec2 aPosition;
            layout(location = 1) in vec2 aTexCoord;
            out vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
        """

        const val FRAGMENT_SHADER = """
            #version 300 es
            precision mediump float;
            uniform sampler2D uTexture;
            uniform float uAlpha;
            uniform int uMode;
            uniform vec4 uColor;
            uniform float uBrightness;
            uniform float uContrast;
            uniform float uSaturation;
            uniform vec3 uGain;
            in vec2 vTexCoord;
            out vec4 outColor;
            void main() {
                vec4 base = (uMode == 0) ? texture(uTexture, vTexCoord) : vec4(uColor.rgb, 1.0);
                vec3 c = base.rgb * uGain;
                c = (c - 0.5) * uContrast + 0.5 + uBrightness;
                float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
                c = mix(vec3(luma), c, uSaturation);
                outColor = vec4(clamp(c, 0.0, 1.0), base.a * uAlpha);
            }
        """
    }
}
