package dev.connie.sudoku.platform

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal actual class Gate actual constructor() {
    actual fun <T> withLock(block: () -> T): T = block()
}

internal actual fun sha256(bytes: ByteArray): ByteArray = sha256Software(bytes)

internal actual fun parseUrl(source: String): UrlView? {
    val scheme = source.substringBefore("://", missingDelimiterValue = "")
    if (scheme.isEmpty()) return null
    val rest = source.substringAfter("://")
    val slash = rest.indexOf('/')
    val pathAndQuery = if (slash < 0) "/" else rest.substring(slash)
    val path = pathAndQuery.substringBefore('?')
    val rawQuery = if ('?' in pathAndQuery) pathAndQuery.substringAfter('?') else null
    return UrlView(rawQuery, path)
}

internal actual fun urlDecodeUtf8(text: String): String {
    val bytes = ArrayList<Byte>(text.length)
    var index = 0
    while (index < text.length) {
        val char = text[index]
        if (char == '%' && index + 2 < text.length) {
            val value = text.substring(index + 1, index + 3).toIntOrNull(16) ?: return text
            bytes += value.toByte()
            index += 3
        } else {
            bytes += char.code.toByte()
            index++
        }
    }
    return bytes.toByteArray().decodeToString()
}

@OptIn(ExperimentalEncodingApi::class)
internal actual fun decodeBase64Payload(data: String): ByteArray? =
    try {
        Base64.decode(data)
    } catch (_: IllegalArgumentException) {
        try {
            Base64.UrlSafe.decode(data)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

internal actual fun inflateUtf8(bytes: ByteArray, nowrap: Boolean): String? =
    RawInflate.utf8(bytes, nowrap)
