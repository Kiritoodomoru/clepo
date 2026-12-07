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
import kotlin.math.abs
import kotlin.math.roundToInt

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

    /**
     * Fast live-camera OCR on a cropped Region of Interest (ROI) around the green targeting reticle.
     *
     * Returns the CJK text centered at the reticle crosshair (or across lines when [spanLines] is true),
     * or `null` if no Chinese characters are detected inside the box.
     */
    suspend fun recognizeRoi(
        frameBitmap: Bitmap,
        centerXRatio: Float,
        centerYRatio: Float,
        widthRatio: Float,
        heightRatio: Float,
        spanLines: Boolean,
    ): String? = withContext(Dispatchers.Default) {
        val imgW = frameBitmap.width
        val imgH = frameBitmap.height
        if (imgW <= 0 || imgH <= 0) return@withContext null

        val cropW = (imgW * widthRatio).roundToInt().coerceIn(32, imgW)
        val cropH = (imgH * heightRatio).roundToInt().coerceIn(32, imgH)
        val left = ((imgW * centerXRatio) - cropW / 2f).roundToInt().coerceIn(0, imgW - cropW)
        val top = ((imgH * centerYRatio) - cropH / 2f).roundToInt().coerceIn(0, imgH - cropH)

        val cropped = Bitmap.createBitmap(frameBitmap, left, top, cropW, cropH)
        try {
            val image = InputImage.fromBitmap(cropped, 0)
            val visionText = suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { exc ->
                        if (cont.isActive) cont.resumeWithException(exc)
                    }
            }

            val cx = cropW / 2f
            val cy = cropH / 2f

            val cjkLines = visionText.textBlocks
                .flatMap { it.lines }
                .mapNotNull { line ->
                    val rect = line.boundingBox ?: return@mapNotNull null
                    val cjkOnly = line.text.filter { SearchQueryClassifier.isCjkChar(it) }
                    if (cjkOnly.isEmpty()) return@mapNotNull null
                    Triple(cjkOnly, rect, line)
                }

            if (cjkLines.isEmpty()) return@withContext null

            if (spanLines) {
                val joined = cjkLines
                    .sortedBy { it.second.top }
                    .joinToString("") { it.first }
                return@withContext joined.take(12).ifEmpty { null }
            }

            // Pick the line closest to the center crosshair
            val best = cjkLines.minByOrNull { (_, rect, _) ->
                val dx = rect.exactCenterX() - cx
                val dy = rect.exactCenterY() - cy
                dx * dx + dy * dy
            } ?: return@withContext null

            val (cjkText, rect, _) = best
            if (cjkText.length == 1) return@withContext cjkText

            // Estimate which character sits right under the green '+' crosshair
            val relX = ((cx - rect.left) / rect.width().coerceAtLeast(1).toFloat()).coerceIn(0f, 0.999f)
            val centerIdx = (relX * cjkText.length).toInt().coerceIn(0, cjkText.lastIndex)
            // Return substring starting at centerIdx (up to 4 chars) so longest-match lookup works smoothly
            cjkText.substring(centerIdx).take(4)
        } finally {
            if (!cropped.isRecycled) {
                cropped.recycle()
            }
        }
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
