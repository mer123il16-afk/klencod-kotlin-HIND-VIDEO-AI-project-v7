package com.hindgamestudio.videoai.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.hindgamestudio.videoai.model.EnhancementParams
import com.hindgamestudio.videoai.model.FpsPreset
import com.hindgamestudio.videoai.model.FrameDiffMetrics
import com.hindgamestudio.videoai.model.ResolutionPreset

@Composable
fun VideoEnhancerScreen(
    selectedUri: Uri?,
    aiNote: String?,
    metrics: FrameDiffMetrics?,
    progressPercent: Int,
    isExporting: Boolean,
    statusMessage: String?,
    lastSavedInfo: String?,
    onPickVideo: () -> Unit,
    onComputeMetrics: (EnhancementParams) -> Unit,
    onStartExport: (ResolutionPreset, FpsPreset, EnhancementParams, Boolean) -> Unit,
    onCancelExport: () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        val context = LocalContext.current
        var resolution by remember { mutableStateOf(ResolutionPreset.FULL_HD_1080P) }
        var fps by remember { mutableStateOf(FpsPreset.FPS_60) }
        var params by remember { mutableStateOf(EnhancementParams()) }
        var preferHevc by remember { mutableStateOf(false) }
        var compareBeforeAfter by remember { mutableStateOf(true) }

        val exoPlayer = remember(context) {
            ExoPlayer.Builder(context).build()
        }

        LaunchedEffect(selectedUri) {
            if (selectedUri != null) {
                exoPlayer.setMediaItem(MediaItem.fromUri(selectedUri))
                exoPlayer.prepare()
            } else {
                exoPlayer.stop()
            }
        }

        DisposableEffect(Unit) {
            onDispose { exoPlayer.release() }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0E14))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "HIND VIDEO AI",
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "محلي بالكامل • بدون API Key • HIND GAME STUDIO",
                color = Color(0xFF9AA4B2),
                style = MaterialTheme.typography.bodySmall
            )

            aiNote?.let {
                Surface(color = Color(0xFF1E293B), shape = MaterialTheme.shapes.medium) {
                    Text(
                        text = it,
                        color = Color(0xFFFDE68A),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (selectedUri != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .background(Color.Black)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onPickVideo, enabled = !isExporting) {
                    Text("اختيار فيديو")
                }
                OutlinedButton(onClick = { compareBeforeAfter = !compareBeforeAfter }) {
                    Text(if (compareBeforeAfter) "الوضع: بعد التحسين" else "الوضع: قبل التحسين")
                }
                TextButton(onClick = { params = EnhancementParams() }) {
                    Text("إعادة ضبط")
                }
            }

            if (selectedUri != null) {
                OutlinedButton(onClick = { onComputeMetrics(params) }) {
                    Text("حساب نسبة الفرق (L1 / PSNR)")
                }
            }

            metrics?.let { m ->
                Surface(color = Color(0xFF111827), shape = MaterialTheme.shapes.medium) {
                    Text(
                        text = "نسبة الفرق: ${String.format("%.2f", m.l1DiffPercent)}% • PSNR: ${String.format("%.2f", m.psnrDb)} dB",
                        color = Color(0xFF38BDF8),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Text(
                text = selectedUri?.lastPathSegment ?: "لم يتم اختيار فيديو بعد",
                color = Color(0xFFE2E8F0),
                style = MaterialTheme.typography.bodyMedium
            )

            Text("الدقة", color = Color.White, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ResolutionPreset.entries) { item ->
                    FilterChip(
                        selected = resolution == item,
                        onClick = { resolution = item },
                        label = { Text(item.label) }
                    )
                }
            }

            Text("معدل الإطارات (FPS)", color = Color.White, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FpsPreset.entries) { item ->
                    FilterChip(
                        selected = fps == item,
                        onClick = { fps = item },
                        label = { Text(item.label) }
                    )
                }
            }

            if (fps == FpsPreset.FPS_120) {
                Text(
                    text = "تنبيه: 120 FPS يتطلب نموذج Interpolation مدمج في assets/models (بدون Frame Dropping).",
                    color = Color(0xFFFBBF24),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            SliderControl("السطوع", params.brightness, -1f..1f) { params = params.copy(brightness = it) }
            SliderControl("التباين", params.contrast, 0.5f..2f) { params = params.copy(contrast = it) }
            SliderControl("التشبع", params.saturation, 0f..2f) { params = params.copy(saturation = it) }
            SliderControl("الحدة", params.sharpness, 0f..1f) { params = params.copy(sharpness = it) }
            SliderControl("التعريض", params.exposure, -2f..2f) { params = params.copy(exposure = it) }
            SliderControl("حرارة الألوان", params.temperature, -1f..1f) { params = params.copy(temperature = it) }
            SliderControl("الإضاءات العالية", params.highlights, -1f..1f) { params = params.copy(highlights = it) }
            SliderControl("الظلال", params.shadows, -1f..1f) { params = params.copy(shadows = it) }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(checked = preferHevc, onCheckedChange = { preferHevc = it })
                Text("تفضيل HEVC (H.265) عند توفره", color = Color.White)
            }

            if (isExporting) {
                LinearProgressIndicator(
                    progress = { progressPercent / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("نسبة التصدير: $progressPercent%", color = Color(0xFF38BDF8))
                OutlinedButton(onClick = onCancelExport) {
                    Text("إلغاء التصدير")
                }
            } else {
                Button(
                    onClick = {
                        selectedUri?.let { onStartExport(resolution, fps, params, preferHevc) }
                    },
                    enabled = selectedUri != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تصدير MP4 وحفظ في المعرض")
                }
            }

            statusMessage?.let {
                Text(it, color = Color(0xFFF87171), style = MaterialTheme.typography.bodyMedium)
            }
            lastSavedInfo?.let {
                Text(it, color = Color(0xFF4ADE80), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SliderControl(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Text(String.format("%.2f", value), color = Color(0xFF94A3B8))
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
