package dev.connie.sudoku.platform

/** Mutual exclusion for [dev.connie.sudoku.catalog.PuzzleMemory]. Reentrant on the JVM and Android. */
internal expect class Gate() {
    fun <T> withLock(block: () -> T): T
}

/** SHA-256. The JVM and Android actuals are [java.security.MessageDigest]. */
internal expect fun sha256(bytes: ByteArray): ByteArray

internal data class UrlView(val rawQuery: String?, val path: String)

/** `java.net.URI` on the JVM and Android: raw query, decoded path. Null when the text is not a URI. */
internal expect fun parseUrl(source: String): UrlView?

/** `java.net.URLDecoder` for UTF-8 on the JVM and Android. */
internal expect fun urlDecodeUtf8(text: String): String

/** Standard Base64, then the URL-safe alphabet. Null when neither accepts the text. */
internal expect fun decodeBase64Payload(data: String): ByteArray?

/** Inflate to a UTF-8 string. [nowrap] is raw deflate. Null when the bytes are not deflate. */
internal expect fun inflateUtf8(bytes: ByteArray, nowrap: Boolean): String?
