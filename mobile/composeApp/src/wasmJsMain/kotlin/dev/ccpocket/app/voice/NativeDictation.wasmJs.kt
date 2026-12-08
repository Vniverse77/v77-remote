package dev.ccpocket.app.voice

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

actual object NativeDictation {
    actual val available: Boolean = false
    actual fun start(): Flow<DictationEvent> = emptyFlow()
    actual suspend fun stop() = Unit
    actual fun cancel() = Unit
}
