package dev.ccpocket.observability

import kotlin.random.Random

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@JsFun("() => Date.now()")
private external fun jsNowMillis(): Double

internal actual class DiagnosticLock {
    actual fun <T> withLock(block: () -> T): T = block()
}

internal actual fun diagnosticId(): String {
    val bytes = Random.nextBytes(16)
    return buildString(32) {
        for (b in bytes) {
            val v = b.toInt() and 0xff
            append(HEX[v ushr 4]).append(HEX[v and 0x0f])
        }
    }
}

internal actual fun diagnosticEpochMs(): Long = jsNowMillis().toLong()

internal actual fun safeException(error: Throwable): SafeException =
    SafeException(SafeSymbols.type(error::class.simpleName ?: "Throwable"), emptyList())

actual fun diagnosticBudgetStore(
    component: Component,
    environment: Environment,
    directory: String?,
    counters: Boolean,
): DiagnosticBudgetStore = DiagnosticBudgetStore { false }

private const val HEX = "0123456789abcdef"
