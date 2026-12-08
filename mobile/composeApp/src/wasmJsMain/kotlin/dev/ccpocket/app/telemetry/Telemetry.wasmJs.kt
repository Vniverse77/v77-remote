package dev.ccpocket.app.telemetry

actual object Telemetry {
    actual fun setEnabled(enabled: Boolean) = Unit
    actual fun isEnabled(): Boolean = false
    actual fun track(event: TelEvent, params: Map<TelKey, Any>) = Unit
}
