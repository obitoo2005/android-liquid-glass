package io.liquidglass.core.gles

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLUtils
import io.liquidglass.core.GlassGroupShape
import io.liquidglass.core.LiquidGlassDiagnostics
import io.liquidglass.core.LiquidGlassGlslBackend
import io.liquidglass.core.LiquidGlassMath
import io.liquidglass.core.LiquidGlassStyle
import io.liquidglass.core.ShaderCompileStatus
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Core OpenGL ES 3.0 / 2.0 optical renderer supporting:
 * - Dynamic backdrop texture upload (`GL_TEXTURE_2D`)
 * - Two-pass separable Gaussian blur via reusable offscreen FBOs (half-res for silky speed)
 * - Real-time SDF meniscus refraction, magnification, and chromatic dispersion
 * - Dual-lobe Fresnel specular lighting, vibrancy, tint, and dark mode adaptation
 * - Touch-responsive pointer glow
 * - Arbitrary SDF texture sampling (`uUseSdfTexture`)
 * - Organic smooth-minimum (`smin`) merged groups up to 8 shapes + fluid shape morphing
 *
 * Must be called exclusively on the owning GL thread.
 */
class LiquidGlassGlesRenderer(private val isEs30: Boolean) {

    private var singleProgram: Int = 0
    private var groupProgram: Int = 0
    private var blurProgram: Int = 0

    private var quadBuffer: FloatBuffer? = null
    private var dummySdfTexId: Int = 0

    // Reusable offscreen FBO pair for separable Gaussian blur
    private val blurFbo = IntArray(2)
    private val blurTex = IntArray(2)
    private var blurFboW: Int = 0
    private var blurFboH: Int = 0
    private var cachedBlurBackdropTexId: Int = 0
    private var cachedBlurBucket: Int = -1

    // Cached uniform locations
    private var sPosLoc = 0
    private var sBackdropLoc = 0
    private var sSdfTexLoc = 0
    private var sBackdropSizeLoc = 0
    private var sSurfaceOffsetLoc = 0
    private var sSizeLoc = 0
    private var sCornerRadiiLoc = 0
    private var sUseSdfLoc = 0
    private var sSdfRangeLoc = 0
    private var sBevelWidthLoc = 0
    private var sRefractionLoc = 0
    private var sChromaticLoc = 0
    private var sRimProfileLoc = 0
    private var sSpecularLoc = 0
    private var sThicknessLoc = 0
    private var sLightDirLoc = 0
    private var sTintLoc = 0
    private var sVibrancyLoc = 0
    private var sBrightnessLoc = 0
    private var sContrastLoc = 0
    private var sDarkModeLoc = 0
    private var sTouchPosLoc = 0
    private var sTouchIntensityLoc = 0
    private var sOpacityLoc = 0

    private var gPosLoc = 0
    private var gBackdropLoc = 0
    private var gSdfTexLoc = 0
    private var gBackdropSizeLoc = 0
    private var gSurfaceOffsetLoc = 0
    private var gGroupSizeLoc = 0
    private var gUseSdfLoc = 0
    private var gSdfRangeLoc = 0
    private var gShapeCountLoc = 0
    private var gMergeRadiusLoc = 0
    private var gBevelWidthLoc = 0
    private var gRefractionLoc = 0
    private var gChromaticLoc = 0
    private var gSpecularLoc = 0
    private var gLightDirLoc = 0
    private var gTintLoc = 0
    private var gVibrancyLoc = 0
    private var gDarkModeLoc = 0
    private val gShapesLoc = IntArray(8)
    private var gRadiiALoc = 0
    private var gRadiiBLoc = 0

    private var bPosLoc = 0
    private var bSourceLoc = 0
    private var bDirectionLoc = 0
    private var bRadiusLoc = 0

    var isCompiled: Boolean = false
        private set

    fun initialize(): Boolean {
        if (isCompiled) return true
        LiquidGlassDiagnostics.updateGlesStatus(ShaderCompileStatus.COMPILING)
        return try {
            val vertSrc = if (isEs30) LiquidGlassGlslBackend.VERTEX_SHADER_ES30 else LiquidGlassGlslBackend.VERTEX_SHADER_ES20
            val singleFrag = if (isEs30) LiquidGlassGlslBackend.FRAGMENT_SHADER_ES30 else LiquidGlassGlslBackend.FRAGMENT_SHADER_ES20
            val groupFrag = if (isEs30) LiquidGlassGlslBackend.GROUP_FRAGMENT_SHADER_ES30 else LiquidGlassGlslBackend.GROUP_FRAGMENT_SHADER_ES20
            val blurFrag = if (isEs30) LiquidGlassGlslBackend.BLUR_FRAGMENT_SHADER_ES30 else LiquidGlassGlslBackend.BLUR_FRAGMENT_SHADER_ES20

            singleProgram = buildProgram(vertSrc, singleFrag, "single")
            groupProgram = buildProgram(vertSrc, groupFrag, "group")
            blurProgram = buildProgram(vertSrc, blurFrag, "blur")

            if (singleProgram == 0 || groupProgram == 0 || blurProgram == 0) {
                LiquidGlassDiagnostics.updateGlesStatus(ShaderCompileStatus.FAILED)
                release()
                return false
            }

            val quadCoords = floatArrayOf(
                -1f, -1f,
                1f, -1f,
                -1f, 1f,
                1f, 1f,
            )
            quadBuffer = ByteBuffer.allocateDirect(quadCoords.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(quadCoords)
                    position(0)
                }

            cacheUniformLocations()
            createDummySdfTexture()

            isCompiled = true
            LiquidGlassDiagnostics.updateGlesStatus(ShaderCompileStatus.COMPILED)
            true
        } catch (t: Throwable) {
            LiquidGlassDiagnostics.updateGlesStatus(ShaderCompileStatus.FAILED)
            LiquidGlassDiagnostics.recordError("GLES", "Renderer initialization exception", t)
            release()
            false
        }
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String, label: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc, "$label-vert")
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc, "$label-frag")
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val program = GLES20.glCreateProgram()
        if (program == 0) {
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            LiquidGlassDiagnostics.recordError("GLES", "glCreateProgram failed for $label")
            return 0
        }
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glBindAttribLocation(program, 0, "aPos")
        GLES20.glLinkProgram(program)

        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            LiquidGlassDiagnostics.recordError("GLES", "Link failed ($label): $log")
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun compileShader(type: Int, src: String, label: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) {
            LiquidGlassDiagnostics.recordError("GLES", "glCreateShader failed for $label")
            return 0
        }
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            LiquidGlassDiagnostics.recordError("GLES", "Compile failed ($label): $log")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun cacheUniformLocations() {
        sPosLoc = GLES20.glGetAttribLocation(singleProgram, "aPos")
        sBackdropLoc = GLES20.glGetUniformLocation(singleProgram, "uBackdrop")
        sSdfTexLoc = GLES20.glGetUniformLocation(singleProgram, "uSdfTexture")
        sBackdropSizeLoc = GLES20.glGetUniformLocation(singleProgram, "uBackdropSize")
        sSurfaceOffsetLoc = GLES20.glGetUniformLocation(singleProgram, "uSurfaceOffset")
        sSizeLoc = GLES20.glGetUniformLocation(singleProgram, "uSize")
        sCornerRadiiLoc = GLES20.glGetUniformLocation(singleProgram, "uCornerRadii")
        sUseSdfLoc = GLES20.glGetUniformLocation(singleProgram, "uUseSdfTexture")
        sSdfRangeLoc = GLES20.glGetUniformLocation(singleProgram, "uSdfRange")
        sBevelWidthLoc = GLES20.glGetUniformLocation(singleProgram, "uBevelWidth")
        sRefractionLoc = GLES20.glGetUniformLocation(singleProgram, "uRefractionAmount")
        sChromaticLoc = GLES20.glGetUniformLocation(singleProgram, "uChromaticAberration")
        sRimProfileLoc = GLES20.glGetUniformLocation(singleProgram, "uRimProfile")
        sSpecularLoc = GLES20.glGetUniformLocation(singleProgram, "uSpecularIntensity")
        sThicknessLoc = GLES20.glGetUniformLocation(singleProgram, "uGlassThickness")
        sLightDirLoc = GLES20.glGetUniformLocation(singleProgram, "uLightDir")
        sTintLoc = GLES20.glGetUniformLocation(singleProgram, "uTintColor")
        sVibrancyLoc = GLES20.glGetUniformLocation(singleProgram, "uVibrancy")
        sBrightnessLoc = GLES20.glGetUniformLocation(singleProgram, "uBrightness")
        sContrastLoc = GLES20.glGetUniformLocation(singleProgram, "uContrast")
        sDarkModeLoc = GLES20.glGetUniformLocation(singleProgram, "uDarkMode")
        sTouchPosLoc = GLES20.glGetUniformLocation(singleProgram, "uTouchPos")
        sTouchIntensityLoc = GLES20.glGetUniformLocation(singleProgram, "uTouchIntensity")
        sOpacityLoc = GLES20.glGetUniformLocation(singleProgram, "uOpacity")

        gPosLoc = GLES20.glGetAttribLocation(groupProgram, "aPos")
        gBackdropLoc = GLES20.glGetUniformLocation(groupProgram, "uBackdrop")
        gSdfTexLoc = GLES20.glGetUniformLocation(groupProgram, "uSdfTexture")
        gBackdropSizeLoc = GLES20.glGetUniformLocation(groupProgram, "uBackdropSize")
        gSurfaceOffsetLoc = GLES20.glGetUniformLocation(groupProgram, "uSurfaceOffset")
        gGroupSizeLoc = GLES20.glGetUniformLocation(groupProgram, "uGroupSize")
        gUseSdfLoc = GLES20.glGetUniformLocation(groupProgram, "uUseSdfTexture")
        gSdfRangeLoc = GLES20.glGetUniformLocation(groupProgram, "uSdfRange")
        gShapeCountLoc = GLES20.glGetUniformLocation(groupProgram, "uShapeCount")
        gMergeRadiusLoc = GLES20.glGetUniformLocation(groupProgram, "uMergeRadius")
        gBevelWidthLoc = GLES20.glGetUniformLocation(groupProgram, "uBevelWidth")
        gRefractionLoc = GLES20.glGetUniformLocation(groupProgram, "uRefractionAmount")
        gChromaticLoc = GLES20.glGetUniformLocation(groupProgram, "uChromaticAberration")
        gSpecularLoc = GLES20.glGetUniformLocation(groupProgram, "uSpecularIntensity")
        gLightDirLoc = GLES20.glGetUniformLocation(groupProgram, "uLightDir")
        gTintLoc = GLES20.glGetUniformLocation(groupProgram, "uTintColor")
        gVibrancyLoc = GLES20.glGetUniformLocation(groupProgram, "uVibrancy")
        gDarkModeLoc = GLES20.glGetUniformLocation(groupProgram, "uDarkMode")
        for (i in 0 until 8) {
            gShapesLoc[i] = GLES20.glGetUniformLocation(groupProgram, "uShapes$i")
        }
        gRadiiALoc = GLES20.glGetUniformLocation(groupProgram, "uRadiiA")
        gRadiiBLoc = GLES20.glGetUniformLocation(groupProgram, "uRadiiB")

        bPosLoc = GLES20.glGetAttribLocation(blurProgram, "aPos")
        bSourceLoc = GLES20.glGetUniformLocation(blurProgram, "uSource")
        bDirectionLoc = GLES20.glGetUniformLocation(blurProgram, "uDirection")
        bRadiusLoc = GLES20.glGetUniformLocation(blurProgram, "uBlurRadius")
    }

    private fun createDummySdfTexture() {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        dummySdfTexId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, dummySdfTexId)
        configureLinearClampTexture()
        val pixel = ByteBuffer.allocateDirect(4).apply {
            put(128.toByte())
            put(128.toByte())
            put(0.toByte())
            put(255.toByte())
            position(0)
        }
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixel,
        )
    }

    fun uploadTexture(existingTexId: Int, bitmap: Bitmap): Int {
        val safeBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return existingTexId
        } else {
            bitmap
        }
        val shouldRecycleCopy = safeBmp !== bitmap
        val texId = if (existingTexId != 0) existingTexId else {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            ids[0]
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        configureLinearClampTexture()
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, safeBmp, 0)
        if (shouldRecycleCopy) {
            safeBmp.recycle()
        }
        // Invalidate cached blur FBO whenever source backdrop texture updates
        if (texId == cachedBlurBackdropTexId) {
            cachedBlurBucket = -1
        }
        return texId
    }

    fun invalidateBlurCache() {
        cachedBlurBucket = -1
    }

    fun deleteTexture(texId: Int) {
        if (texId != 0) {
            val ids = intArrayOf(texId)
            GLES20.glDeleteTextures(1, ids, 0)
            if (texId == cachedBlurBackdropTexId) {
                cachedBlurBackdropTexId = 0
                cachedBlurBucket = -1
            }
        }
    }

    private fun ensureBlurFbos(srcWidth: Int, srcHeight: Int): Boolean {
        val maxDim = maxOf(srcWidth, srcHeight).coerceAtLeast(1)
        val scale = if (maxDim > 512) 512f / maxDim else 0.5f
        val targetW = (srcWidth * scale).toInt().coerceIn(8, 512)
        val targetH = (srcHeight * scale).toInt().coerceIn(8, 512)

        if (blurFbo[0] != 0 && blurFboW == targetW && blurFboH == targetH) {
            return true
        }
        releaseBlurFbos()

        GLES20.glGenFramebuffers(2, blurFbo, 0)
        GLES20.glGenTextures(2, blurTex, 0)
        for (i in 0 until 2) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, blurTex[i])
            configureLinearClampTexture()
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
                targetW, targetH, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null,
            )
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, blurFbo[i])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, blurTex[i], 0,
            )
            val fbStatus = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
            if (fbStatus != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                LiquidGlassDiagnostics.recordError("GLES", "Blur FBO incomplete: 0x${fbStatus.toString(16)}")
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                releaseBlurFbos()
                return false
            }
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        blurFboW = targetW
        blurFboH = targetH
        cachedBlurBucket = -1
        return true
    }

    private fun prepareBackdropTexture(backdropTexId: Int, backdropW: Int, backdropH: Int, blurRadiusPx: Float): Int {
        if (blurRadiusPx <= 0.5f || backdropTexId == 0) {
            return backdropTexId
        }
        if (!ensureBlurFbos(backdropW, backdropH)) {
            return backdropTexId
        }
        val bucket = (blurRadiusPx / 2f).toInt().coerceIn(0, 64)
        if (cachedBlurBackdropTexId == backdropTexId && cachedBlurBucket == bucket) {
            return blurTex[1]
        }

        val qb = quadBuffer ?: return backdropTexId
        val effRadius = (blurRadiusPx * (blurFboW.toFloat() / backdropW.coerceAtLeast(1))).coerceAtLeast(0.5f)
        val passes = if (blurRadiusPx > 14f) 2 else 1

        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(blurProgram)
        GLES20.glViewport(0, 0, blurFboW, blurFboH)

        GLES20.glEnableVertexAttribArray(bPosLoc)
        GLES20.glVertexAttribPointer(bPosLoc, 2, GLES20.GL_FLOAT, false, 0, qb)
        GLES20.glUniform1i(bSourceLoc, 0)
        GLES20.glUniform1f(bRadiusLoc, effRadius)

        var currentSrc = backdropTexId
        repeat(passes) {
            // Horizontal pass -> blurFbo[0]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, blurFbo[0])
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, currentSrc)
            GLES20.glUniform2f(bDirectionLoc, 1f / blurFboW.toFloat(), 0f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            // Vertical pass -> blurFbo[1]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, blurFbo[1])
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, blurTex[0])
            GLES20.glUniform2f(bDirectionLoc, 0f, 1f / blurFboH.toFloat())
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            currentSrc = blurTex[1]
        }

        GLES20.glDisableVertexAttribArray(bPosLoc)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        cachedBlurBackdropTexId = backdropTexId
        cachedBlurBucket = bucket
        return blurTex[1]
    }

    fun drawSingleSurface(
        viewportW: Int,
        viewportH: Int,
        backdropTexId: Int,
        backdropW: Int,
        backdropH: Int,
        surfaceOffsetX: Float,
        surfaceOffsetY: Float,
        style: LiquidGlassStyle,
        density: Float,
        cornerRadiiPx: FloatArray,
        sdfTexId: Int = 0,
        sdfRangePx: Float = 32f,
        touchX: Float = -1000f,
        touchY: Float = -1000f,
        touchIntensity: Float = 0f,
        isDarkTheme: Boolean = false,
    ) {
        if (!isCompiled || backdropTexId == 0 || viewportW <= 0 || viewportH <= 0) return
        val qb = quadBuffer ?: return

        val blurPx = (style.blurRadiusDp * density).coerceAtLeast(0f)
        val sampledTexId = prepareBackdropTexture(backdropTexId, backdropW, backdropH, blurPx)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewportW, viewportH)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(singleProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sampledTexId)
        GLES20.glUniform1i(sBackdropLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (sdfTexId != 0) sdfTexId else dummySdfTexId)
        GLES20.glUniform1i(sSdfTexLoc, 1)

        val (lx, ly) = LiquidGlassMath.lightDirectionVector(style.lightAngleDegrees)
        val tint = style.tintColor
        val darkFlag = if (style.isDark ?: isDarkTheme) 1.0f else 0.0f

        GLES20.glUniform2f(sBackdropSizeLoc, backdropW.toFloat().coerceAtLeast(1f), backdropH.toFloat().coerceAtLeast(1f))
        GLES20.glUniform2f(sSurfaceOffsetLoc, surfaceOffsetX, surfaceOffsetY)
        GLES20.glUniform2f(sSizeLoc, viewportW.toFloat(), viewportH.toFloat())
        GLES20.glUniform4f(
            sCornerRadiiLoc,
            cornerRadiiPx.getOrElse(0) { 0f },
            cornerRadiiPx.getOrElse(1) { 0f },
            cornerRadiiPx.getOrElse(2) { 0f },
            cornerRadiiPx.getOrElse(3) { 0f },
        )
        GLES20.glUniform1f(sUseSdfLoc, if (sdfTexId != 0) 1f else 0f)
        GLES20.glUniform1f(sSdfRangeLoc, sdfRangePx.coerceAtLeast(2f))
        GLES20.glUniform1f(sBevelWidthLoc, (style.bevelWidthDp * density).coerceAtLeast(1f))
        GLES20.glUniform1f(sRefractionLoc, style.refractionAmountDp * density)
        GLES20.glUniform1f(sChromaticLoc, style.chromaticAberration.coerceIn(0f, 1f))
        GLES20.glUniform1f(sRimProfileLoc, style.rimProfile.shaderIndex)
        GLES20.glUniform1f(sSpecularLoc, style.specularIntensity.coerceAtLeast(0f))
        GLES20.glUniform1f(sThicknessLoc, style.glassThickness.coerceIn(0.2f, 2.5f))
        GLES20.glUniform2f(sLightDirLoc, lx, ly)
        GLES20.glUniform4f(
            sTintLoc,
            Color.red(tint) / 255f,
            Color.green(tint) / 255f,
            Color.blue(tint) / 255f,
            Color.alpha(tint) / 255f,
        )
        GLES20.glUniform1f(sVibrancyLoc, style.vibrancy)
        GLES20.glUniform1f(sBrightnessLoc, style.brightness)
        GLES20.glUniform1f(sContrastLoc, style.contrast)
        GLES20.glUniform1f(sDarkModeLoc, darkFlag)
        GLES20.glUniform2f(sTouchPosLoc, touchX, touchY)
        GLES20.glUniform1f(sTouchIntensityLoc, touchIntensity.coerceIn(0f, 1f))
        GLES20.glUniform1f(sOpacityLoc, style.opacity.coerceIn(0f, 1f))

        GLES20.glEnableVertexAttribArray(sPosLoc)
        GLES20.glVertexAttribPointer(sPosLoc, 2, GLES20.GL_FLOAT, false, 0, qb)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(sPosLoc)
    }

    fun drawGroupSurface(
        viewportW: Int,
        viewportH: Int,
        backdropTexId: Int,
        backdropW: Int,
        backdropH: Int,
        surfaceOffsetX: Float,
        surfaceOffsetY: Float,
        style: LiquidGlassStyle,
        shapes: List<GlassGroupShape>,
        mergeRadiusPx: Float,
        density: Float,
        sdfTexId: Int = 0,
        sdfRangePx: Float = 32f,
        isDarkTheme: Boolean = false,
    ) {
        if (!isCompiled || backdropTexId == 0 || viewportW <= 0 || viewportH <= 0) return
        val qb = quadBuffer ?: return

        val blurPx = (style.blurRadiusDp * density).coerceAtLeast(0f)
        val sampledTexId = prepareBackdropTexture(backdropTexId, backdropW, backdropH, blurPx)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewportW, viewportH)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(groupProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sampledTexId)
        GLES20.glUniform1i(gBackdropLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (sdfTexId != 0) sdfTexId else dummySdfTexId)
        GLES20.glUniform1i(gSdfTexLoc, 1)

        val count = shapes.size.coerceAtMost(8)
        val (lx, ly) = LiquidGlassMath.lightDirectionVector(style.lightAngleDegrees)
        val tint = style.tintColor
        val darkFlag = if (style.isDark ?: isDarkTheme) 1.0f else 0.0f

        GLES20.glUniform2f(gBackdropSizeLoc, backdropW.toFloat().coerceAtLeast(1f), backdropH.toFloat().coerceAtLeast(1f))
        GLES20.glUniform2f(gSurfaceOffsetLoc, surfaceOffsetX, surfaceOffsetY)
        GLES20.glUniform2f(gGroupSizeLoc, viewportW.toFloat(), viewportH.toFloat())
        GLES20.glUniform1f(gUseSdfLoc, if (sdfTexId != 0) 1f else 0f)
        GLES20.glUniform1f(gSdfRangeLoc, sdfRangePx.coerceAtLeast(2f))
        GLES20.glUniform1i(gShapeCountLoc, count)
        GLES20.glUniform1f(gMergeRadiusLoc, mergeRadiusPx.coerceAtLeast(0f))
        GLES20.glUniform1f(gBevelWidthLoc, (style.bevelWidthDp * density).coerceAtLeast(1f))
        GLES20.glUniform1f(gRefractionLoc, style.refractionAmountDp * density)
        GLES20.glUniform1f(gChromaticLoc, style.chromaticAberration.coerceIn(0f, 1f))
        GLES20.glUniform1f(gSpecularLoc, style.specularIntensity.coerceAtLeast(0f))
        GLES20.glUniform2f(gLightDirLoc, lx, ly)
        GLES20.glUniform4f(
            gTintLoc,
            Color.red(tint) / 255f,
            Color.green(tint) / 255f,
            Color.blue(tint) / 255f,
            Color.alpha(tint) / 255f,
        )
        GLES20.glUniform1f(gVibrancyLoc, style.vibrancy)
        GLES20.glUniform1f(gDarkModeLoc, darkFlag)

        var r0 = 0f; var r1 = 0f; var r2 = 0f; var r3 = 0f
        var r4 = 0f; var r5 = 0f; var r6 = 0f; var r7 = 0f
        for (i in 0 until 8) {
            val s = shapes.getOrNull(i)
            GLES20.glUniform4f(
                gShapesLoc[i],
                s?.centerX ?: -10000f,
                s?.centerY ?: -10000f,
                s?.halfWidth ?: 0f,
                s?.halfHeight ?: 0f,
            )
            val rad = s?.cornerRadius ?: 0f
            when (i) {
                0 -> r0 = rad; 1 -> r1 = rad; 2 -> r2 = rad; 3 -> r3 = rad
                4 -> r4 = rad; 5 -> r5 = rad; 6 -> r6 = rad; 7 -> r7 = rad
            }
        }
        GLES20.glUniform4f(gRadiiALoc, r0, r1, r2, r3)
        GLES20.glUniform4f(gRadiiBLoc, r4, r5, r6, r7)

        GLES20.glEnableVertexAttribArray(gPosLoc)
        GLES20.glVertexAttribPointer(gPosLoc, 2, GLES20.GL_FLOAT, false, 0, qb)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(gPosLoc)
    }

    private fun configureLinearClampTexture() {
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun releaseBlurFbos() {
        if (blurFbo[0] != 0 || blurFbo[1] != 0) {
            GLES20.glDeleteFramebuffers(2, blurFbo, 0)
            blurFbo[0] = 0; blurFbo[1] = 0
        }
        if (blurTex[0] != 0 || blurTex[1] != 0) {
            GLES20.glDeleteTextures(2, blurTex, 0)
            blurTex[0] = 0; blurTex[1] = 0
        }
        blurFboW = 0
        blurFboH = 0
        cachedBlurBucket = -1
    }

    fun release() {
        releaseBlurFbos()
        if (dummySdfTexId != 0) {
            deleteTexture(dummySdfTexId)
            dummySdfTexId = 0
        }
        if (singleProgram != 0) {
            GLES20.glDeleteProgram(singleProgram)
            singleProgram = 0
        }
        if (groupProgram != 0) {
            GLES20.glDeleteProgram(groupProgram)
            groupProgram = 0
        }
        if (blurProgram != 0) {
            GLES20.glDeleteProgram(blurProgram)
            blurProgram = 0
        }
        isCompiled = false
    }
}
