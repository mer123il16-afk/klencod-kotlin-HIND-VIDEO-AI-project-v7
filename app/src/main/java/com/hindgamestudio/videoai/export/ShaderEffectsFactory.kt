package com.hindgamestudio.videoai.export

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.Effect
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import com.hindgamestudio.videoai.model.EnhancementParams
import com.hindgamestudio.videoai.model.OutputDimensions
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

object ShaderEffectsFactory {

    fun buildEffects(
        params: EnhancementParams,
        dimensions: OutputDimensions
    ): List<Effect> {
        val effects = mutableListOf<Effect>()

        effects += Presentation.createForWidthAndHeight(
            dimensions.width,
            dimensions.height,
            Presentation.LAYOUT_SCALE_TO_FIT
        )

        val rgbScale = (1f + params.exposure * 0.25f + params.brightness * 0.35f)
            .coerceIn(0.1f, 3.0f)
        effects += RgbAdjustment.Builder()
            .setRedScale(rgbScale)
            .setGreenScale(rgbScale)
            .setBlueScale(rgbScale)
            .build()

        val hasCustomGrade =
            kotlin.math.abs(params.contrast - 1f) > 0.01f ||
                kotlin.math.abs(params.saturation - 1f) > 0.01f ||
                kotlin.math.abs(params.temperature) > 0.01f ||
                kotlin.math.abs(params.highlights) > 0.01f ||
                kotlin.math.abs(params.shadows) > 0.01f ||
                kotlin.math.abs(params.sharpness) > 0.01f ||
                kotlin.math.abs(params.colorCorrection) > 0.01f

        if (hasCustomGrade) {
            effects += ColorAndSharpnessGlEffect(params)
        }

        return effects
    }
}

private class ColorAndSharpnessGlEffect(
    private val params: EnhancementParams
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return ColorAndSharpnessShaderProgram(params)
    }
}

private class ColorAndSharpnessShaderProgram(
    private val params: EnhancementParams
) : GlShaderProgram {

    private var programId = 0
    private var inputListener: GlShaderProgram.InputListener = object : GlShaderProgram.InputListener {}
    private var outputListener: GlShaderProgram.OutputListener = object : GlShaderProgram.OutputListener {}
    private var errorListener: GlShaderProgram.ErrorListener = object : GlShaderProgram.ErrorListener {}

    private val vertexCoords: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val texCoords: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
            position(0)
        }

    private val vertexShader = """
        attribute vec2 aPos;
        attribute vec2 aTex;
        varying vec2 vTex;
        void main() {
            vTex = aTex;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    private val fragmentShader = """
        precision mediump float;
        varying vec2 vTex;
        uniform sampler2D uTex;
        uniform vec2 uTexelSize;
        uniform float uContrast;
        uniform float uSaturation;
        uniform float uTemperature;
        uniform float uHighlights;
        uniform float uShadows;
        uniform float uSharpness;
        uniform float uColorCorr;

        float luma(vec3 c) {
            return dot(c, vec3(0.299, 0.587, 0.114));
        }

        void main() {
            vec3 color = texture2D(uTex, vTex).rgb;

            if (uSharpness > 0.001) {
                vec3 n = texture2D(uTex, vTex + vec2(0.0, uTexelSize.y)).rgb;
                vec3 s = texture2D(uTex, vTex - vec2(0.0, uTexelSize.y)).rgb;
                vec3 e = texture2D(uTex, vTex + vec2(uTexelSize.x, 0.0)).rgb;
                vec3 w = texture2D(uTex, vTex - vec2(uTexelSize.x, 0.0)).rgb;
                vec3 blur = (n + s + e + w) * 0.25;
                color = mix(color, color + (color - blur) * 1.8, clamp(uSharpness, 0.0, 1.0));
            }

            float lum = luma(color);
            color *= 1.0 + uShadows * (1.0 - smoothstep(0.0, 0.45, lum)) * 0.4;
            color *= 1.0 + uHighlights * smoothstep(0.55, 1.0, lum) * 0.4;

            color = (color - 0.5) * uContrast + 0.5;
            color = mix(vec3(luma(color)), color, uSaturation);

            color.r += uTemperature * 0.12;
            color.b -= uTemperature * 0.12;

            color.r += uColorCorr * 0.06;
            color.g -= uColorCorr * 0.03;

            gl_FragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
        }
    """.trimIndent()

    init {
        programId = compileProgram(vertexShader, fragmentShader)
    }

    override fun setInputListener(inputListener: GlShaderProgram.InputListener) {
        this.inputListener = inputListener
    }

    override fun setOutputListener(outputListener: GlShaderProgram.OutputListener) {
        this.outputListener = outputListener
    }

    override fun setErrorListener(errorListener: GlShaderProgram.ErrorListener) {
        this.errorListener = errorListener
    }

    override fun queueInputFrame(
        inputTexture: androidx.media3.common.GlTextureInfo,
        presentationTimeUs: Long
    ) {
        GLES20.glUseProgram(programId)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        val posLoc = GLES20.glGetAttribLocation(programId, "aPos")
        val texLoc = GLES20.glGetAttribLocation(programId, "aTex")
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, vertexCoords)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoords)

        val texelW = if (inputTexture.width > 0) 1f / inputTexture.width else 0.001f
        val texelH = if (inputTexture.height > 0) 1f / inputTexture.height else 0.001f

        GLES20.glUniform2f(GLES20.glGetUniformLocation(programId, "uTexelSize"), texelW, texelH)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uContrast"), params.contrast)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uSaturation"), params.saturation)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uTemperature"), params.temperature)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uHighlights"), params.highlights)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uShadows"), params.shadows)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uSharpness"), params.sharpness)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uColorCorr"), params.colorCorrection)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTexture.texId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uTex"), 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        inputListener.onInputFrameProcessed(inputTexture)
        outputListener.onOutputFrameAvailable(inputTexture, presentationTimeUs)
    }

    override fun releaseOutputFrame(outputTexture: androidx.media3.common.GlTextureInfo) = Unit
    override fun signalEndOfCurrentInputStream() = outputListener.onCurrentOutputStreamEnded()
    override fun flush() = inputListener.onFlush()
    override fun release() {
        if (programId != 0) GLES20.glDeleteProgram(programId)
    }

    private fun compileProgram(vs: String, fs: String): Int {
        val v = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val f = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        return GLES20.glCreateProgram().also { p ->
            GLES20.glAttachShader(p, v)
            GLES20.glAttachShader(p, f)
            GLES20.glLinkProgram(p)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also { s ->
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val status = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                throw VideoFrameProcessingException(GLES20.glGetShaderInfoLog(s))
            }
        }
    }
}
