package com.twdict.app.feature.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.twdict.app.core.db.SearchQueryClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrTextBox(
    val text: String,
    val bounds: Rect,
    val imageWidth: Int,
    val imageHeight: Int,
)

/**
 * 100% offline bundled ML Kit Chinese text recognizer (`text-recognition-chinese:16.0.1`).
 */
object OfflineChineseOcr {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): List<OcrTextBox> = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val visionText = suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { exc ->
                    if (cont.isActive) cont.resumeWithException(exc)
                }
        }

        val boxes = mutableListOf<OcrTextBox>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val rect = line.boundingBox ?: continue
                val txt = line.text.trim()
                if (txt.isEmpty()) continue
                if (txt.any { SearchQueryClassifier.isCjkChar(it) }) {
                    boxes.add(
                        OcrTextBox(
                            text = txt,
                            bounds = rect,
                            imageWidth = bitmap.width,
                            imageHeight = bitmap.height,
                        ),
                    )
                }
            }
        }
        boxes
    }

    suspend fun decodeBitmapFromUri(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, optsBounds)
                }
                val rawW = optsBounds.outWidth
                val rawH = optsBounds.outHeight
                if (rawW <= 0 || rawH <= 0) return@runCatching null

                var sampleSize = 1
                while (rawW / sampleSize > maxDim || rawH / sampleSize > maxDim) {
                    sampleSize *= 2
                }
                val optsDecode = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, optsDecode)
                }
            }.getOrNull()
        }

    fun rotateBitmap(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
