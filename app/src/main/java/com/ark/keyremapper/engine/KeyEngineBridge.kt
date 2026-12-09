package com.ark.keyremapper.engine

import com.ark.keyremapper.model.KeyIdentifier
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class CapturedKeyResult(
    val keyIdentifier: KeyIdentifier?,
    val isBlockedPowerKey: Boolean = false
)

object KeyEngineBridge {

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _isRecordingMode = MutableStateFlow(false)
    val isRecordingMode: StateFlow<Boolean> = _isRecordingMode.asStateFlow()

    private val _recordedKeyEvents = MutableSharedFlow<CapturedKeyResult>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val recordedKeyEvents: SharedFlow<CapturedKeyResult> = _recordedKeyEvents.asSharedFlow()

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
    }

    fun startRecording() {
        _isRecordingMode.value = true
    }

    fun stopRecording() {
        _isRecordingMode.value = false
    }

    fun emitCapturedKey(identifier: KeyIdentifier) {
        _recordedKeyEvents.tryEmit(
            CapturedKeyResult(keyIdentifier = identifier, isBlockedPowerKey = false)
        )
    }

    fun emitBlockedPowerKey() {
        _recordedKeyEvents.tryEmit(
            CapturedKeyResult(keyIdentifier = null, isBlockedPowerKey = true)
        )
    }
}
