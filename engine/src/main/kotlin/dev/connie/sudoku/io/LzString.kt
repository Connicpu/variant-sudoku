package dev.connie.sudoku.io

/**
 * Decompressor compatible with pieroxy lz-string, the codec f-puzzles (`compressToBase64`)
 * and SudokuPad share links (`compressToEncodedURIComponent`) actually use.
 *
 * The base64 form treats `=` as alphabet index 64, which contributes no low bits, so the
 * padding characters standard base64 would strip are part of the stream and must be kept.
 */
object LzString {
    private const val BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/="
    private const val URI = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+-$"

    fun decompressFromBase64(input: String?): String? = decompress(input, BASE64)

    fun decompressFromEncodedURIComponent(input: String?): String? {
        if (input == null) return ""
        return decompress(input.replace(' ', '+'), URI)
    }

    /**
     * Tries the base64 form, then the URI-safe form. Returns null when neither yields text.
     */
    fun decompress(input: String): String? {
        val order = if ('-' in input || '$' in input) {
            listOf(input to URI, input to BASE64)
        } else {
            listOf(input to BASE64, input.replace(' ', '+') to URI)
        }
        var fallback: String? = null
        for ((text, alphabet) in order) {
            val decoded = decompress(text, alphabet)
            if (decoded.isNullOrEmpty()) continue
            val trimmed = decoded.trimStart()
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) return decoded
            if (fallback == null) fallback = decoded
        }
        return fallback
    }

    private fun decompress(input: String?, alphabet: String): String? {
        if (input == null) return ""
        if (input.isEmpty()) return null
        val indexOf = HashMap<Char, Int>(alphabet.length)
        alphabet.forEachIndexed { index, char -> indexOf[char] = index }
        fun lookup(index: Int): Int {
            if (index !in input.indices) return 0
            return indexOf[input[index]] ?: 0
        }
        return decode(input.length, 32) { lookup(it) }
    }

    private fun decode(length: Int, resetValue: Int, nextValue: (Int) -> Int): String? {
        val dictionary = HashMap<Int, String>()
        var enlargeIn = 4
        var dictSize = 4
        var numBits = 3
        val result = StringBuilder()
        val reader = BitReader(length, resetValue, nextValue)

        val marker = reader.read(2)
        val first = when (marker) {
            0 -> reader.read(8).toChar().toString()
            1 -> reader.read(16).toChar().toString()
            else -> return ""
        }
        dictionary[3] = first
        var word = first
        result.append(first)

        while (true) {
            if (reader.index > length) return ""
            var code = reader.read(numBits)
            when (code) {
                0 -> {
                    dictionary[dictSize++] = reader.read(8).toChar().toString()
                    code = dictSize - 1
                    enlargeIn--
                }
                1 -> {
                    dictionary[dictSize++] = reader.read(16).toChar().toString()
                    code = dictSize - 1
                    enlargeIn--
                }
                2 -> return result.toString()
            }
            if (enlargeIn == 0) {
                if (numBits >= 30) return null
                enlargeIn = 1 shl numBits
                numBits++
            }
            val entry = when {
                dictionary[code] != null -> dictionary[code]!!
                code == dictSize -> word + word[0]
                else -> return null
            }
            result.append(entry)
            dictionary[dictSize++] = word + entry[0]
            enlargeIn--
            word = entry
            if (enlargeIn == 0) {
                if (numBits >= 30) return null
                enlargeIn = 1 shl numBits
                numBits++
            }
        }
    }

    private class BitReader(
        val length: Int,
        private val resetValue: Int,
        private val nextValue: (Int) -> Int,
    ) {
        private var value: Int = nextValue(0)
        private var position: Int = resetValue
        var index: Int = 1

        fun read(bits: Int): Int {
            var out = 0
            var power = 1
            val maxPower = 1 shl bits
            while (power != maxPower) {
                val bit = value and position
                position = position ushr 1
                if (position == 0) {
                    position = resetValue
                    value = nextValue(index)
                    index++
                }
                if (bit > 0) out = out or power
                power = power shl 1
            }
            return out
        }
    }
}
