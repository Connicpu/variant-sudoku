package dev.connie.sudoku.platform

import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Inflater

internal actual class Gate actual constructor() {
    actual fun <T> withLock(block: () -> T): T = synchronized(this) { block() }
}

internal actual fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)

internal actual fun parseUrl(source: String): UrlView? = try {
    val uri = URI(source)
    UrlView(uri.rawQuery, uri.path.orEmpty())
} catch (_: Exception) {
    null
}

internal actual fun urlDecodeUtf8(text: String): String =
    URLDecoder.decode(text, StandardCharsets.UTF_8)

internal actual fun decodeBase64Payload(data: String): ByteArray? = try {
    Base64.getDecoder().decode(data)
} catch (_: IllegalArgumentException) {
    try {
        Base64.getUrlDecoder().decode(data)
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal actual fun inflateUtf8(bytes: ByteArray, nowrap: Boolean): String? {
    val inflater = Inflater(nowrap)
    inflater.setInput(bytes)
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    try {
        var guard = 0
        while (!inflater.finished() && guard++ < 10_000) {
            val read = inflater.inflate(buffer)
            if (read == 0) break
            out.write(buffer, 0, read)
        }
    } catch (_: DataFormatException) {
        return null
    } finally {
        inflater.end()
    }
    return out.toString(StandardCharsets.UTF_8)
}
