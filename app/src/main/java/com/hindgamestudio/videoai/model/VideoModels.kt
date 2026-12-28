package com.hindgamestudio.videoai.model

import kotlin.math.max
import kotlin.math.roundToInt

enum class ResolutionPreset(val label: String, val maxLongEdge: Int?) {
    ORIGINAL("Original", null),
    HD_720P("HD 720p", 1280),
    FULL_HD_1080P("Full HD 1080p", 1920),
    QHD_2K("2K", 2560),
    UHD_4K("4K", 3840)
}

enum class FpsPreset(val label: String, val targetFps: Int?) {
    ORIGINAL("Original FPS", null),
    FPS_30("30 FPS", 30),
    FPS_60("60 FPS", 60),
    FPS_120("120 FPS", 120)
}

data class EnhancementParams(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val sharpness: Float = 0f,
    val exposure: Float = 0f,
    val temperature: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val noiseReduction: Float = 0f,
    val colorCorrection: Float = 0f
)

data class OutputDimensions(val width: Int, val height: Int)

data class FrameDiffMetrics(
    val l1DiffPercent: Double,
    val mse: Double,
    val psnrDb: Double
)

fun computeOrientedDimensions(
    srcWidth: Int,
    srcHeight: Int,
    rotationDegrees: Int,
    preset: ResolutionPreset
): OutputDimensions {
    val swap = (rotationDegrees % 180) != 0
    val orientedW = if (swap) srcHeight else srcWidth
    val orientedH = if (swap) srcWidth else srcHeight

    val maxEdge = preset.maxLongEdge ?: return OutputDimensions(orientedW, orientedH)
    val longest = max(orientedW, orientedH).toFloat()
    if (longest <= maxEdge) return OutputDimensions(orientedW, orientedH)

    val scale = maxEdge / longest
    val outW = ((orientedW * scale).roundToInt() / 2) * 2
    val outH = ((orientedH * scale).roundToInt() / 2) * 2
    return OutputDimensions(max(2, outW), max(2, outH))
}
