package com.hindgamestudio.videoai.ai

import android.content.Context

data class AiCapabilityStatus(
    val hasUpscaleModel: Boolean,
    val hasInterpolationModel: Boolean,
    val modelFiles: List<String>,
    val noteAr: String
)

object AiModelEngine {
    private const val MODELS_DIR = "models"

    fun inspectModels(context: Context): AiCapabilityStatus {
        val files = try {
            context.assets.list(MODELS_DIR)?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        val hasUpscale = files.any {
            it.endsWith(".tflite", true) &&
                (it.contains("esrgan", true) || it.contains("upscale", true) || it.contains("sr", true))
        }
        val hasInterp = files.any {
            it.endsWith(".tflite", true) &&
                (it.contains("rife", true) || it.contains("film", true) || it.contains("interp", true))
        }

        val note = when {
            hasUpscale && hasInterp -> "تم رصد نماذج TFLite محلية للرفع والتوليد في assets/models."
            hasUpscale -> "تم رصد نموذج Upscale (.tflite)؛ 120 FPS يتطلب نموذج Interpolation."
            else -> "لا توجد أوزان .tflite حقيقية في assets/models؛ يعمل التطبيق بـ Media3 + OpenGL Shader فقط."
        }

        return AiCapabilityStatus(hasUpscale, hasInterp, files, note)
    }
}
