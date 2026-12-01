package dev.ccpocket.app.net

internal actual fun loopbackRelaysAllowed(): Boolean = System.getProperty("v77.allowLoopbackRelay") == "1"
