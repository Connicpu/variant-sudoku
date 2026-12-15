package dev.connie.sudoku

import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.platform.RawInflate
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class RawInflateTest {
    @Test
    fun fixedHuffmanBlockMatchesTheJdk() {
        // zlib raw deflate of "hello": a single fixed Huffman block.
        val raw = byteArrayOf(203.toByte(), 72, 205.toByte(), 201.toByte(), 201.toByte(), 7, 0)
        assertEquals("hello", RawInflate.utf8(raw, nowrap = true))
        assertEquals("hello", jdkInflate(raw, nowrap = true))
    }

    @Test
    fun matchesTheJdkForRawAndZlibStreams() {
        val samples = listOf(
            "{}".encodeToByteArray(),
            "hello".encodeToByteArray(),
            ByteArray(200) { 'A'.code.toByte() },
            """{"size":4,"title":"Hi"}""".encodeToByteArray(),
            ByteArray(4096) { (it * 17 + 3).toByte() },
            "thermos and fog".repeat(80).encodeToByteArray(),
        )
        for (sample in samples) {
            for (nowrap in listOf(true, false)) {
                for (level in listOf(Deflater.NO_COMPRESSION, Deflater.BEST_SPEED, Deflater.DEFAULT_COMPRESSION, Deflater.BEST_COMPRESSION)) {
                    val compressed = deflate(sample, nowrap, level)
                    val ours = RawInflate.bytes(compressed, nowrap)
                    val jdk = jdkBytes(compressed, nowrap)
                    assertEquals(sample.toList(), jdk?.toList(), "jdk nowrap=$nowrap level=$level")
                    assertEquals(jdk?.toList(), ours?.toList(), "raw nowrap=$nowrap level=$level size=${sample.size}")
                }
            }
        }
    }

    @Test
    fun rejectsATruncatedStream() {
        val raw = deflate("abcdefghijklmnop".encodeToByteArray(), nowrap = true, Deflater.BEST_COMPRESSION)
        assertNull(RawInflate.bytes(raw.copyOf(3), nowrap = true))
        assertNull(RawInflate.utf8(byteArrayOf(0, 1, 2, 3), nowrap = false))
    }

    @Test
    fun rawDeflateBase64ImportsTheSamePuzzleTheJdkDecodes() {
        val json = """
            {"size":4,"title":"Packed","grid":[[{"value":1},{},{},{}],[{},{"value":2},{},{}],[{},{},{"value":3},{}],[{},{},{},{"value":4}]]}
        """.trimIndent()
        val raw = deflate(json.encodeToByteArray(), nowrap = true, Deflater.BEST_COMPRESSION)
        assertEquals(json, RawInflate.utf8(raw, nowrap = true))
        val encoded = Base64.getEncoder().encodeToString(raw)
        val imported = PuzzleImporter.import(encoded)
        assertEquals("Packed", imported.puzzle.title)
        assertEquals(1, imported.puzzle.givens["r1c1"])
        assertEquals(4, imported.puzzle.rows)
        assertTrue(imported.puzzle.givens["r4c4"] == 4)
    }

    private fun deflate(data: ByteArray, nowrap: Boolean, level: Int): ByteArray {
        val deflater = Deflater(level, nowrap)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (!deflater.finished()) {
            val read = deflater.deflate(buffer)
            if (read == 0) break
            out.write(buffer, 0, read)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun jdkInflate(bytes: ByteArray, nowrap: Boolean): String? = jdkBytes(bytes, nowrap)?.decodeToString()

    private fun jdkBytes(bytes: ByteArray, nowrap: Boolean): ByteArray? {
        val inflater = Inflater(nowrap)
        inflater.setInput(bytes)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        try {
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read == 0) break
                out.write(buffer, 0, read)
            }
        } catch (_: Exception) {
            return null
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }
}
