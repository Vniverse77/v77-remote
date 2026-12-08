package dev.ccpocket.app.net

actual suspend fun tcpReachable(host: String, port: Int, timeoutMs: Long): Boolean = false
