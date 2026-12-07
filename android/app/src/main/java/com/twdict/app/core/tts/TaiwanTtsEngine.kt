package com.twdict.app.core.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * 100% offline Android native TextToSpeech engine defaulting to Taiwan Mandarin (zh-TW).
 */
class TaiwanTtsEngine(context: Context) {

    private var tts: TextToSpeech? = null
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                val twLocale = Locale.TAIWAN // zh-TW
                val result = engine.setLanguage(twLocale)
                if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                    // Prefer an installed offline zh-TW voice when available
                    engine.voices
                        ?.firstOrNull { voice ->
                            voice.locale.language == "zh" &&
                                voice.locale.country.equals("TW", ignoreCase = true) &&
                                !voice.isNetworkConnectionRequired
                        }
                        ?.let { engine.voice = it }
                    _isReady.value = true
                }
            }
        }
    }

    fun speak(text: String) {
        val engine = tts ?: return
        if (!_isReady.value || text.isBlank()) return
        val params = Bundle().apply {
            // Enforce offline synthesis only
            putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false")
        }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "twdict_${System.nanoTime()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        _isReady.value = false
    }
}
