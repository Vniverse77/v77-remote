package dev.ccpocket.daemon.util

import java.io.InputStream

/**
 * Reads [input] as UTF-8 but keeps at most [maxChars] characters. The rest is drained and dropped so the child
 * process never blocks on a full pipe, and memory stays bounded however much it prints (audit L1).
 */
fun readBounded(input: InputStream, maxChars: Int): String {
    val out = StringBuilder()
    input.bufferedReader().use { r ->
        val buf = CharArray(8192)
        while (true) {
            val n = r.read(buf)
            if (n < 0) break
            val room = maxChars - out.length
            if (room > 0) out.append(buf, 0, minOf(n, room))
        }
    }
    return out.toString()
}
