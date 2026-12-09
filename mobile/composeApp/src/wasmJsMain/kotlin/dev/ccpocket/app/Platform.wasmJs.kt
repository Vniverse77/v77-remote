@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.app

@JsFun("() => Date.now()")
private external fun jsNow(): Double

@JsFun("(ms) => { const d = new Date(ms); return [d.getFullYear(), d.getMonth() + 1, d.getDate(), d.getHours(), d.getMinutes(), d.getSeconds(), d.getDay() === 0 ? 7 : d.getDay()].join(','); }")
private external fun jsLocalClockCsv(ms: Double): String

actual fun epochMillis(): Long = jsNow().toLong()

actual fun localClock(epochMs: Long): LocalClock {
    val parts = jsLocalClockCsv(epochMs.toDouble()).split(',')
    return LocalClock(
        year = parts[0].toInt(),
        monthOfYear = parts[1].toInt(),
        dayOfMonth = parts[2].toInt(),
        hour = parts[3].toInt(),
        minute = parts[4].toInt(),
        second = parts[5].toInt(),
        isoDayOfWeek = parts[6].toInt(),
    )
}

actual fun supportPlatformLabel(): String = "Web"

actual fun appUpdateRoute(): AppUpdateRoute = AppUpdateRoute.WEB

actual fun platformCapabilities(): PlatformCapabilities = PlatformCapabilities(
    qrScanner = false,
    voiceInput = false,
    appLock = false,
    skipInstallOnboarding = true,
    wsNativePingAndFrameCap = false,
    touchFirst = false,
)

actual fun isPreviewMode(): Boolean = false

actual fun supportsLeanHistory(): Boolean = true
