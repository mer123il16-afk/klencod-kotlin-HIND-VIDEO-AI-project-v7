package com.hindgamestudio.videoai.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.delay
import java.io.File

class Media3ExportEngine(private val context: Context) {

    private var activeTransformer: Transformer? = null

    fun startExport(
        inputUri: Uri,
        tempOutputFile: File,
        videoEffects: List<Effect>,
        mimeType: String,
        onProgress: (percent: Int) -> Unit,
        onSuccess: (galleryUri: Uri, sizeBytes: Long) -> Unit,
        onError: (message: String) -> Unit
    ) {
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(mimeType)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    val savedUri = saveToGalleryMediaStore(tempOutputFile)
                    val size = tempOutputFile.length()
                    tempOutputFile.delete()
                    activeTransformer = null
                    if (savedUri != null) {
                        onProgress(100)
                        onSuccess(savedUri, size)
                    } else {
                        onError("تم التصدير لكن تعذر حفظ الملف في المعرض.")
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    tempOutputFile.delete()
                    activeTransformer = null
                    onError(exportException.localizedMessage ?: "فشل التصدير.")
                }
            })
            .build()

        activeTransformer = transformer

        val mediaItem = MediaItem.fromUri(inputUri)
        val editedItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        transformer.start(editedItem, tempOutputFile.absolutePath)
    }

    suspend fun pollProgress(onPercent: (Int) -> Unit) {
        val holder = ProgressHolder()
        while (activeTransformer != null) {
            val state = activeTransformer?.getProgress(holder)
            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                onPercent(holder.progress.coerceIn(0, 99))
            }
            delay(250L)
        }
    }

    fun cancelExport() {
        activeTransformer?.cancel()
        activeTransformer = null
    }

    private fun saveToGalleryMediaStore(file: File): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "HIND_AI_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/HIND VIDEO AI")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }
}
