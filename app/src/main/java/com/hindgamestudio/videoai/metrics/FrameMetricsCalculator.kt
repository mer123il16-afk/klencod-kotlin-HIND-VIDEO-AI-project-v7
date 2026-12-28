package com.hindgamestudio.videoai.metrics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.hindgamestudio.videoai.model.EnhancementParams
import com.hindgamestudio.videoai.model.FrameDiffMetrics
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

object FrameMetricsCalculator {

    fun computeFrameDiff(
        context: Context,
        videoUri: Uri,
        params: EnhancementParams
    ): FrameDiffMetrics? {
        val retriever = MediaMetadataRetriever()
        val frame: Bitmap = try {
            retriever.setDataSource(context, videoUri)
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        } finally {
            retriever.release()
        } ?: return null

        val sampleW = min(frame.width, 320).coerceAtLeast(1)
        val sampleH = min(frame.height, 180).coerceAtLeast(1)
        val orig = Bitmap.createScaledBitmap(frame, sampleW, sampleH, true)
        if (orig !== frame) frame.recycle()

        val enhanced = applyCpuApproxGrade(orig, params)

        val total = sampleW * sampleH
        val origPixels = IntArray(total)
        val enhPixels = IntArray(total)
        orig.getPixels(origPixels, 0, sampleW, 0, 0, sampleW, sampleH)
        enhanced.getPixels(enhPixels, 0, sampleW, 0, 0, sampleW, sampleH)

        var sumAbsDiff = 0.0
        var sumSqDiff = 0.0
        for (i in 0 until total) {
            val o = origPixels[i]
            val e = enhPixels[i]
            val dr = abs(Color.red(o) - Color.red(e)).toDouble()
            val dg = abs(Color.green(o) - Color.green(e)).toDouble()
            val db = abs(Color.blue(o) - Color.blue(e)).toDouble()
            sumAbsDiff += (dr + dg + db) / 3.0
            sumSqDiff += (dr * dr + dg * dg + db * db) / 3.0
        }

        orig.recycle()
        enhanced.recycle()

        val l1Percent = (sumAbsDiff / (total * 255.0)) * 100.0
        val mse = sumSqDiff / max(1, total)
        val psnr = if (mse <= 1e-6) 99.0 else 10.0 * log10((255.0 * 255.0) / mse)

        return FrameDiffMetrics(
            l1DiffPercent = l1Percent,
            mse = mse,
            psnrDb = psnr
        )
    }

    private fun applyCpuApproxGrade(src: Bitmap, params: EnhancementParams): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val scale = (1f + params.exposure * 0.25f + params.brightness * 0.35f).coerceIn(0.1f, 3.0f)
        for (i in pixels.indices) {
            val c = pixels[i]
            var r = Color.red(c) * scale
            var g = Color.green(c) * scale
            var b = Color.blue(c) * scale

            r = ((r / 255f - 0.5f) * params.contrast + 0.5f) * 255f
            g = ((g / 255f - 0.5f) * params.contrast + 0.5f) * 255f
            b = ((b / 255f - 0.5f) * params.contrast + 0.5f) * 255f

            r += params.temperature * 30f
            b -= params.temperature * 30f

            pixels[i] = Color.rgb(
                r.toInt().coerceIn(0, 255),
                g.toInt().coerceIn(0, 255),
                b.toInt().coerceIn(0, 255)
            )
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
