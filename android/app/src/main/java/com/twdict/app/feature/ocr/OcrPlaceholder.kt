package com.twdict.app.feature.ocr

/**
 * Phase 5 placeholder: Offline ML Kit Traditional Chinese (zh-Hant) OCR adapter
 * feeding recognized text directly into Search / Reader.
 */
interface OfflineOcrEngine {
    suspend fun recognizeText(imageBytes: ByteArray): String
}
