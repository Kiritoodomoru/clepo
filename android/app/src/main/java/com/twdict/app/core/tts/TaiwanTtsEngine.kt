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
 * Safely guards all initialization and playback calls so missing/disabled TTS engines never crash the app.
 */
class TaiwanTtsEngine(context: Context) {

    @Volatile
    private var tts: TextToSpeech? = null

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) return@TextToSpeech
                runCatching {
                    val engine = tts ?: return@runCatching
                    val twLocale = Locale.TAIWAN // zh-TW
                    val result = engine.setLanguage(twLocale)
                    if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                        runCatching {
                            engine.voices
                                ?.firstOrNull { voice ->
                                    voice.locale.language == "zh" &&
                                        voice.locale.country.equals("TW", ignoreCase = true) &&
                                        !voice.isNetworkConnectionRequired
                                }
                                ?.let { engine.voice = it }
                        }
                        _isReady.value = true
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun speak(text: String) {
        val engine = tts ?: return
        if (!_isReady.value || text.isBlank()) return
        runCatching {
            val params = Bundle().apply {
                // Enforce offline synthesis only
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false")
            }
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "twdict_${System.nanoTime()}")
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _isReady.value = false
    }
}
