package com.twdict.app.core.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory singleton holding verified ready-to-install APK update state for non-blocking UI observation.
 */
object UpdateStateRepository {

    private val _readyUpdate = MutableStateFlow<ReadyUpdate?>(null)
    val readyUpdate: StateFlow<ReadyUpdate?> = _readyUpdate.asStateFlow()

    private val _isBannerDismissed = MutableStateFlow(false)
    val isBannerDismissed: StateFlow<Boolean> = _isBannerDismissed.asStateFlow()

    fun publishReadyUpdate(update: ReadyUpdate) {
        val previous = _readyUpdate.value
        _readyUpdate.value = update
        if (previous == null || previous.versionCode != update.versionCode) {
            _isBannerDismissed.value = false
        }
    }

    fun dismissBanner() {
        _isBannerDismissed.value = true
    }

    fun clearReadyUpdate() {
        _readyUpdate.value = null
        _isBannerDismissed.value = false
    }
}
