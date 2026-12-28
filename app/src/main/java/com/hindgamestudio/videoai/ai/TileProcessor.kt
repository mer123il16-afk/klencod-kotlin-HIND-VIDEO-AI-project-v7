package com.hindgamestudio.videoai.ai

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

class TileProcessor(
    context: Context,
    modelAssetPath: String,
    private val tileSize: Int = 128,
    private val scaleFactor: Int = 2,
    useGpu: Boolean = false
) : AutoCloseable {

    private val interpreter: Interpreter

    init {
        val assetFd = context.assets.openFd(modelAssetPath)
        val inputStream = assetFd.createInputStream()
        val channel = inputStream.channel
        val buffer = channel.map(
            java.nio.channels.FileChannel.MapMode.READ_ONLY,
            assetFd.startOffset,
            assetFd.declaredLength
        )
        val options = Interpreter.Options().apply {
            numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            if (useGpu) {
                try {
                    val compatList = org.tensorflow.lite.gpu.CompatibilityList()
                    if (compatList.isDelegateSupportedOnThisDevice) {
                        addDelegate(org.tensorflow.lite.gpu.GpuDelegate(compatList.bestOptionsForThisDevice))
                    }
                } catch (_: Throwable) {
                    // fallback to CPU
                }
            }
        }
        interpreter = Interpreter(buffer, options)
        inputStream.close()
        assetFd.close()
    }

    fun upscaleBitmap(src: Bitmap): Bitmap {
        val outW = src.width * scaleFactor
        val outH = src.height * scaleFactor
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)

        val inBuf = ByteBuffer.allocateDirect(1 * tileSize * tileSize * 3 * 4)
            .order(ByteOrder.nativeOrder())
        val outTileSize = tileSize * scaleFactor
        val outBuf = ByteBuffer.allocateDirect(1 * outTileSize * outTileSize * 3 * 4)
            .order(ByteOrder.nativeOrder())

        val pixels = IntArray(tileSize * tileSize)

        var y = 0
        while (y < src.height) {
            var x = 0
            while (x < src.width) {
                val w = min(tileSize, src.width - x)
                val h = min(tileSize, src.height - y)
                val tile = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
                val sub = Bitmap.createBitmap(src, x, y, w, h)
                val canvas = android.graphics.Canvas(tile)
                canvas.drawBitmap(sub, 0f, 0f, null)
                sub.recycle()

                tile.getPixels(pixels, 0, tileSize, 0, 0, tileSize, tileSize)
                tile.recycle()

                inBuf.rewind()
                for (p in pixels) {
                    inBuf.putFloat(((p shr 16) and 0xFF) / 255f)
                    inBuf.putFloat(((p shr 8) and 0xFF) / 255f)
                    inBuf.putFloat((p and 0xFF) / 255f)
                }
                outBuf.rewind()

                interpreter.run(inBuf, outBuf)
                outBuf.rewind()

                val copyW = min(w * scaleFactor, outW - x * scaleFactor)
                val copyH = min(h * scaleFactor, outH - y * scaleFactor)
                val outPixels = IntArray(outTileSize * outTileSize)
                for (i in outPixels.indices) {
                    val r = (outBuf.float * 255f).toInt().coerceIn(0, 255)
                    val g = (outBuf.float * 255f).toInt().coerceIn(0, 255)
                    val b = (outBuf.float * 255f).toInt().coerceIn(0, 255)
                    outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                val outTileBmp = Bitmap.createBitmap(outTileSize, outTileSize, Bitmap.Config.ARGB_8888)
                outTileBmp.setPixels(outPixels, 0, outTileSize, 0, 0, outTileSize, outTileSize)
                val cropped = Bitmap.createBitmap(outTileBmp, 0, 0, copyW, copyH)
                outTileBmp.recycle()

                val dstCanvas = android.graphics.Canvas(out)
                dstCanvas.drawBitmap(cropped, (x * scaleFactor).toFloat(), (y * scaleFactor).toFloat(), null)
                cropped.recycle()

                x += tileSize
            }
            y += tileSize
        }

        return out
    }

    override fun close() {
        interpreter.close()
    }
}
