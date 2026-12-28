package com.hindgamestudio.videoai.capability

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Environment
import android.os.StatFs
import com.hindgamestudio.videoai.ai.AiModelEngine
import com.hindgamestudio.videoai.model.FpsPreset
import com.hindgamestudio.videoai.model.OutputDimensions

data class CapabilityResult(
    val supported: Boolean,
    val reasonAr: String? = null,
    val warningAr: String? = null,
    val mimeType: String = MediaFormat.MIMETYPE_VIDEO_AVC
)

object DeviceCapabilityChecker {

    fun checkExportCapability(
        context: Context,
        dimensions: OutputDimensions,
        fpsPreset: FpsPreset,
        preferHevc: Boolean = false
    ): CapabilityResult {
        val mime = if (preferHevc) {
            MediaFormat.MIMETYPE_VIDEO_HEVC
        } else {
            MediaFormat.MIMETYPE_VIDEO_AVC
        }

        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val encoderInfo = codecList.codecInfos.firstOrNull { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        } ?: return CapabilityResult(
            supported = false,
            reasonAr = "المشفر المطلوب غير مدعوم على هذا الجهاز."
        )

        val caps = encoderInfo.getCapabilitiesForType(mime)
        val videoCaps = caps.videoCapabilities
        val widthOk = videoCaps.supportedWidths.contains(dimensions.width)
        val heightOk = videoCaps.supportedHeights.contains(dimensions.height)
        if (!widthOk || !heightOk) {
            return CapabilityResult(
                supported = false,
                reasonAr = "الدقة ${dimensions.width}x${dimensions.height} غير مدعومة من مشفر الجهاز."
            )
        }

        val aiStatus = AiModelEngine.inspectModels(context)
        if (fpsPreset == FpsPreset.FPS_120 && !aiStatus.hasInterpolationModel) {
            return CapabilityResult(
                supported = false,
                reasonAr = "خيار 120 FPS يتطلب نموذج Interpolation مدمج في assets/models (بدون Frame Dropping)."
            )
        }

        val actMgr = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actMgr.getMemoryInfo(memInfo)
        val minRamBytes = if (dimensions.width >= 3840 || dimensions.height >= 3840) {
            1_500L * 1024L * 1024L
        } else {
            700L * 1024L * 1024L
        }
        if (memInfo.availMem < minRamBytes) {
            return CapabilityResult(
                supported = false,
                reasonAr = "الذاكرة المتاحة (RAM) غير كافية لتصدير هذه الدقة بأمان."
            )
        }

        val stat = StatFs(Environment.getDataDirectory().path)
        if (stat.availableBytes < 1L * 1024L * 1024L * 1024L) {
            return CapabilityResult(
                supported = false,
                reasonAr = "المساحة التخزينية غير كافية (يُنصح بتوفير 1GB على الأقل)."
            )
        }

        val warning = if (!aiStatus.hasUpscaleModel) aiStatus.noteAr else null
        return CapabilityResult(supported = true, warningAr = warning, mimeType = mime)
    }
}
