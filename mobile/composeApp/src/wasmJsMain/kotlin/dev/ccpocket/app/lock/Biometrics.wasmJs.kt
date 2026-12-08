package dev.ccpocket.app.lock

actual fun createBiometrics(): Biometrics = object : Biometrics {
    override fun kind(): BiometryKind = BiometryKind.NONE
    override fun canAuthenticate(): Boolean = false
    override suspend fun authenticate(reason: String, allowCredential: Boolean): AuthResult = AuthResult.Unavailable
}
