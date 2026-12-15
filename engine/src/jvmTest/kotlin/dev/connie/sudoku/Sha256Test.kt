package dev.connie.sudoku

import dev.connie.sudoku.platform.sha256Software
import org.junit.jupiter.api.Test
import java.security.MessageDigest
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class Sha256Test {
    @Test
    fun softwareMatchesMessageDigest() {
        val samples = listOf(
            ByteArray(0),
            "abc".encodeToByteArray(),
            "variant-sudoku".encodeToByteArray(),
            ByteArray(64) { it.toByte() },
            ByteArray(1000) { (it * 17).toByte() },
        )
        for (sample in samples) {
            val expected = MessageDigest.getInstance("SHA-256").digest(sample)
            assertContentEquals(expected, sha256Software(sample))
        }
    }

    @Test
    fun digestHexStaysTwoCharactersPerByte() {
        val digest = MessageDigest.getInstance("SHA-256").digest("variant-sudoku".encodeToByteArray())
        val formatted = digest.joinToString("") { "%02x".format(it) }
        val masked = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        assertEquals(masked, formatted)
        assertEquals(64, formatted.length)
    }
}
