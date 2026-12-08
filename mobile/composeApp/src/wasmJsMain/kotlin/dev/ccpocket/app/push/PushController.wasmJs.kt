package dev.ccpocket.app.push

actual object PushController {
    actual fun start(onToken: (PushToken) -> Unit) = Unit
    actual fun requestToken(prompt: Boolean, onFailed: (PushRegistrationFailure) -> Unit) {
        onFailed(PushRegistrationFailure.UNSUPPORTED)
    }
    actual fun readAuthorization(cb: (PushAuthorization) -> Unit) {
        cb(PushAuthorization.UNKNOWN)
    }
    actual fun openNotificationSettings() = Unit
}
