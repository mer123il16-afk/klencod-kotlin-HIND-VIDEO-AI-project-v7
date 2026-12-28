package com.hindgamestudio.videoai

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import com.hindgamestudio.videoai.ai.AiModelEngine
import com.hindgamestudio.videoai.capability.DeviceCapabilityChecker
import com.hindgamestudio.videoai.export.Media3ExportEngine
import com.hindgamestudio.videoai.export.ShaderEffectsFactory
import com.hindgamestudio.videoai.metrics.FrameMetricsCalculator
import com.hindgamestudio.videoai.model.FrameDiffMetrics
import com.hindgamestudio.videoai.model.computeOrientedDimensions
import com.hindgamestudio.videoai.ui.VideoEnhancerScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private lateinit var exportEngine: Media3ExportEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        exportEngine = Media3ExportEngine(this)
        val aiStatus = AiModelEngine.inspectModels(this)

        setContent {
            var selectedUri by remember { mutableStateOf<Uri?>(null) }
            var metrics by remember { mutableStateOf<FrameDiffMetrics?>(null) }
            var progress by remember { mutableIntStateOf(0) }
            var isExporting by remember { mutableStateOf(false) }
            var statusMessage by remember { mutableStateOf<String?>(null) }
            var savedInfo by remember { mutableStateOf<String?>(null) }
            var pollJob by remember { mutableStateOf<Job?>(null) }

            val pickVideoLauncher = registerForActivityResult(
                ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) {
                    selectedUri = uri
                    metrics = null
                    statusMessage = null
                    savedInfo = null
                }
            }

            VideoEnhancerScreen(
                selectedUri = selectedUri,
                aiNote = aiStatus.noteAr,
                metrics = metrics,
                progressPercent = progress,
                isExporting = isExporting,
                statusMessage = statusMessage,
                lastSavedInfo = savedInfo,
                onPickVideo = { pickVideoLauncher.launch("video/*") },
                onComputeMetrics = { params ->
                    val uri = selectedUri ?: return@VideoEnhancerScreen
                    lifecycleScope.launch {
                        val computed = withContext(Dispatchers.Default) {
                            FrameMetricsCalculator.computeFrameDiff(this@MainActivity, uri, params)
                        }
                        if (computed != null) {
                            metrics = computed
                        } else {
                            statusMessage = "تعذر استخراج إطار للمقارنة من الفيديو."
                        }
                    }
                },
                onStartExport = { res, fps, params, preferHevc ->
                    val uri = selectedUri ?: return@VideoEnhancerScreen
                    val meta = readVideoMetadata(uri)
                    val outDims = computeOrientedDimensions(
                        srcWidth = meta.width,
                        srcHeight = meta.height,
                        rotationDegrees = meta.rotation,
                        preset = res
                    )

                    val cap = DeviceCapabilityChecker.checkExportCapability(
                        context = this,
                        dimensions = outDims,
                        fpsPreset = fps,
                        preferHevc = preferHevc
                    )
                    if (!cap.supported) {
                        statusMessage = cap.reasonAr ?: "الإعداد غير مدعوم على هذا الجهاز."
                        return@VideoEnhancerScreen
                    }

                    statusMessage = cap.warningAr
                    savedInfo = null
                    progress = 0
                    isExporting = true

                    val tempFile = File(cacheDir, "export_${System.currentTimeMillis()}.mp4")
                    val effects = ShaderEffectsFactory.buildEffects(params, outDims)

                    pollJob = lifecycleScope.launch {
                        exportEngine.pollProgress { p -> progress = p }
                    }

                    exportEngine.startExport(
                        inputUri = uri,
                        tempOutputFile = tempFile,
                        videoEffects = effects,
                        mimeType = cap.mimeType,
                        onProgress = { p -> progress = p },
                        onSuccess = { galleryUri, size ->
                            pollJob?.cancel()
                            isExporting = false
                            val mb = size / (1024f * 1024f)
                            savedInfo = "تم الحفظ في المعرض (${String.format("%.1f", mb)} MB) • $galleryUri"
                        },
                        onError = { err ->
                            pollJob?.cancel()
                            isExporting = false
                            statusMessage = err
                        }
                    )
                },
                onCancelExport = {
                    exportEngine.cancelExport()
                    pollJob?.cancel()
                    isExporting = false
                    statusMessage = "تم إلغاء التصدير."
                }
            )
        }
    }

    private data class VideoMeta(val width: Int, val height: Int, val rotation: Int)

    private fun readVideoMetadata(uri: Uri): VideoMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
            val r = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            VideoMeta(w, h, r)
        } finally {
            retriever.release()
        }
    }
}