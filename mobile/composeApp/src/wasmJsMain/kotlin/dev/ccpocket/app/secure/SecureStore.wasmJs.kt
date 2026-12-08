@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.app.secure

@JsFun("(k) => { try { return window.localStorage.getItem(k); } catch (e) { return null; } }")
private external fun jsStorageGet(key: String): String?

@JsFun("(k, v) => { try { window.localStorage.setItem(k, v); } catch (e) {} }")
private external fun jsStorageSet(key: String, value: String)

@JsFun("(k) => { try { window.localStorage.removeItem(k); } catch (e) {} }")
private external fun jsStorageRemove(key: String)

private const val PREFIX = "v77_remote:"

actual object SecureStore {
    actual fun getString(key: String): String? = jsStorageGet(PREFIX + key)
    actual fun putString(key: String, value: String) = jsStorageSet(PREFIX + key, value)
    actual fun remove(key: String) = jsStorageRemove(PREFIX + key)
}
