@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.app.pins

@JsFun("(k) => { try { return window.localStorage.getItem(k); } catch (e) { return null; } }")
private external fun jsPinGet(key: String): String?

@JsFun("(k, v) => { try { window.localStorage.setItem(k, v); return true; } catch (e) { return false; } }")
private external fun jsPinSet(key: String, value: String): Boolean

@JsFun("(prefix) => { try { const out = []; for (let i = 0; i < window.localStorage.length; i++) { const k = window.localStorage.key(i); if (k && k.startsWith(prefix)) out.push(k.slice(prefix.length)); } return out.join('\\n'); } catch (e) { return null; } }")
private external fun jsPinList(prefix: String): String?

private const val PIN_PREFIX = "v77_remote_pin:"

private object WebProjectPinPersistence : ProjectPinPersistence {
    override fun read(name: String): PinFileRead {
        val raw = jsPinGet(PIN_PREFIX + name) ?: return PinFileRead.Missing
        return PinFileRead.Found(raw)
    }

    override fun write(name: String, text: String): PinFileWrite =
        if (jsPinSet(PIN_PREFIX + name, text)) PinFileWrite.Durable else PinFileWrite.NotWritten

    override fun recover(name: String): PinFileRead = read(name)

    override fun list(): PinFileListing {
        val raw = jsPinList(PIN_PREFIX) ?: return PinFileListing.Failed
        val names = raw.split('\n').filter { it.isNotEmpty() }
        return PinFileListing.Ready(names, hasRecoveryArtifacts = false)
    }
}

actual fun platformProjectPinPersistence(): ProjectPinPersistence = WebProjectPinPersistence

actual class PinLock {
    actual fun <T> withLock(block: () -> T): T = block()
}
