package dev.ccpocket.app

actual fun diaCdpSupported(): Boolean = false

actual suspend fun launchDiaCdp(port: Int): DiaCdpResult =
    DiaCdpResult(ok = false, message = "Not supported in browser")
