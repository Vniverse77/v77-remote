package dev.ccpocket.app.voice

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

actual class VoiceRecorder {
    actual val levels: Flow<Float> = emptyFlow()
    actual val interruptions: Flow<Unit> = emptyFlow()
    actual suspend fun start() {
        throw VoicePermissionDenied()
    }
    actual suspend fun stop(): RecordedAudio = RecordedAudio(ByteArray(0), "audio/wav", 0L)
    actual fun cancel() = Unit
}

actual fun openAppSettings() = Unit
