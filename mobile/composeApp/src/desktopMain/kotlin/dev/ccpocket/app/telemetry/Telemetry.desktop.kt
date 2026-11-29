package dev.ccpocket.app.telemetry

/**
 * V77 Remote ships no telemetry: nothing is ever sent from the desktop app. The facade is kept as a no-op
 * so the many call sites in shared code keep compiling.
 */
fun initDesktopTelemetry() {}

/** Test-only observation seam (desktop compilation only): `internal`, null in production. It sees exactly
 *  [Telemetry.track]'s own arguments — enum event + enum-keyed params — and nothing ever leaves the process. */
internal var telemetryTap: ((TelEvent, Map<TelKey, Any>) -> Unit)? = null

actual object Telemetry {
    actual fun setEnabled(enabled: Boolean) {}

    /** `true` only so the in-process event plumbing (and the tests observing it through [telemetryTap])
     *  keeps behaving as before; [track] sends nothing anywhere. */
    actual fun isEnabled(): Boolean = true

    actual fun track(event: TelEvent, params: Map<TelKey, Any>) {
        telemetryTap?.invoke(event, params)
    }
}
