package dev.ccpocket.app.telemetry

/**
 * V77 Remote ships no telemetry: no analytics SDK, no crash reporter, nothing leaves the device.
 * The facade is kept as a no-op so the many call sites in shared code keep compiling.
 */
actual object Telemetry {
    actual fun setEnabled(enabled: Boolean) {}

    actual fun isEnabled(): Boolean = false

    actual fun track(event: TelEvent, params: Map<TelKey, Any>) {}
}
