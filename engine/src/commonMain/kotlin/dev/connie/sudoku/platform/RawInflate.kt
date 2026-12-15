package dev.connie.sudoku.platform

/**
 * Raw deflate (RFC 1951) and zlib (RFC 1950) inflate, used on wasm where
 * `java.util.zip.Inflater` is not available. The JVM and Android keep using
 * the JDK inflater; this copy is checked against that implementation in tests.
 */
internal object RawInflate {
    fun utf8(bytes: ByteArray, nowrap: Boolean): String? = bytes(bytes, nowrap)?.decodeToString()

    fun bytes(input: ByteArray, nowrap: Boolean): ByteArray? {
        val payload = if (nowrap) input else zlibPayload(input) ?: return null
        return inflate(payload)
    }

    private const val MAX_OUTPUT = 8_000_000
    private const val MAX_SYMBOLS = 2_000_000

    private class Bad : Exception()

    private class Out {
        private var data = ByteArray(256)
        var size = 0

        fun add(value: Int) {
            if (size >= MAX_OUTPUT) throw Bad()
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = value.toByte()
        }

        fun copyBack(distance: Int, length: Int) {
            if (distance <= 0 || distance > size) throw Bad()
            repeat(length) { add(data[size - distance].toInt() and 0xff) }
        }

        fun toArray(): ByteArray = data.copyOf(size)
    }

    private class Bits(private val src: ByteArray) {
        private var pos = 0
        private val limit = src.size * 8

        fun bit(): Int {
            if (pos >= limit) throw Bad()
            val value = src[pos ushr 3].toInt() and 0xff
            val bit = (value ushr (pos and 7)) and 1
            pos++
            return bit
        }

        fun bits(count: Int): Int {
            var value = 0
            for (index in 0 until count) value = value or (bit() shl index)
            return value
        }

        fun align() {
            val remainder = pos and 7
            if (remainder != 0) pos += 8 - remainder
            if (pos > limit) throw Bad()
        }
    }

    private class Huff(lengths: IntArray) {
        private class Node {
            var symbol: Int = -1
            var zero: Node? = null
            var one: Node? = null
        }

        private val root = Node()

        init {
            val maxLen = 15
            val count = IntArray(maxLen + 1)
            for (length in lengths) {
                if (length == 0) continue
                if (length > maxLen) throw Bad()
                count[length]++
            }
            val next = IntArray(maxLen + 1)
            var code = 0
            for (bits in 1..maxLen) {
                code = (code + count[bits - 1]) shl 1
                next[bits] = code
            }
            for (symbol in lengths.indices) {
                val length = lengths[symbol]
                if (length == 0) continue
                val assigned = next[length]
                if (assigned >= (1 shl length)) throw Bad()
                next[length] = assigned + 1
                var node = root
                for (bit in length - 1 downTo 0) {
                    val one = ((assigned ushr bit) and 1) == 1
                    if (bit == 0) {
                        val leaf = Node()
                        leaf.symbol = symbol
                        if (one) {
                            if (node.one != null) throw Bad()
                            node.one = leaf
                        } else {
                            if (node.zero != null) throw Bad()
                            node.zero = leaf
                        }
                    } else {
                        val child = if (one) node.one else node.zero
                        val nextNode = child ?: Node().also {
                            if (one) node.one = it else node.zero = it
                        }
                        if (nextNode.symbol >= 0) throw Bad()
                        node = nextNode
                    }
                }
            }
        }

        fun read(bits: Bits): Int {
            var node = root
            repeat(16) {
                if (node.symbol >= 0) return node.symbol
                node = (if (bits.bit() == 0) node.zero else node.one) ?: throw Bad()
            }
            throw Bad()
        }
    }

    private val lenBase = intArrayOf(
        3, 4, 5, 6, 7, 8, 9, 10,
        11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115,
        131, 163, 195, 227, 258,
    )
    private val lenExtra = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4,
        5, 5, 5, 5, 0,
    )
    private val distBase = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
    )
    private val distExtra = intArrayOf(
        0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13,
    )
    private val codeLengthOrder = intArrayOf(
        16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15,
    )

    private val fixedLit = Huff(IntArray(288) { index ->
        when (index) {
            in 0..143 -> 8
            in 144..255 -> 9
            in 256..279 -> 7
            else -> 8
        }
    })
    private val fixedDist = Huff(IntArray(32) { 5 })

    private fun inflate(data: ByteArray): ByteArray? = try {
        val bits = Bits(data)
        val out = Out()
        var finalBlock: Boolean
        do {
            finalBlock = bits.bit() == 1
            when (bits.bits(2)) {
                0 -> stored(bits, out)
                1 -> coded(bits, out, fixedLit, fixedDist)
                2 -> {
                    val trees = dynamic(bits)
                    coded(bits, out, trees.first, trees.second)
                }
                else -> throw Bad()
            }
        } while (!finalBlock)
        out.toArray()
    } catch (_: Bad) {
        null
    }

    private fun stored(bits: Bits, out: Out) {
        bits.align()
        val length = bits.bits(16)
        val complement = bits.bits(16)
        if ((length xor complement) != 0xFFFF) throw Bad()
        repeat(length) { out.add(bits.bits(8)) }
    }

    private fun coded(bits: Bits, out: Out, literal: Huff, distance: Huff) {
        var symbols = 0
        while (true) {
            if (++symbols > MAX_SYMBOLS) throw Bad()
            val symbol = literal.read(bits)
            when {
                symbol < 256 -> out.add(symbol)
                symbol == 256 -> return
                else -> {
                    val length = lengthOf(symbol, bits)
                    val back = distanceOf(distance.read(bits), bits)
                    out.copyBack(back, length)
                }
            }
        }
    }

    private fun lengthOf(symbol: Int, bits: Bits): Int {
        val index = symbol - 257
        if (index !in lenBase.indices) throw Bad()
        return lenBase[index] + bits.bits(lenExtra[index])
    }

    private fun distanceOf(symbol: Int, bits: Bits): Int {
        if (symbol !in distBase.indices) throw Bad()
        return distBase[symbol] + bits.bits(distExtra[symbol])
    }

    private fun dynamic(bits: Bits): Pair<Huff, Huff> {
        val literalCount = bits.bits(5) + 257
        val distanceCount = bits.bits(5) + 1
        val codeLengthCount = bits.bits(4) + 4
        if (literalCount > 286 || distanceCount > 32) throw Bad()
        val codeLengths = IntArray(19)
        for (index in 0 until codeLengthCount) codeLengths[codeLengthOrder[index]] = bits.bits(3)
        val alphabet = Huff(codeLengths)
        val lengths = IntArray(literalCount + distanceCount)
        var index = 0
        while (index < lengths.size) {
            when (val symbol = alphabet.read(bits)) {
                in 0..15 -> lengths[index++] = symbol
                16 -> {
                    if (index == 0) throw Bad()
                    val previous = lengths[index - 1]
                    val repeat = bits.bits(2) + 3
                    if (index + repeat > lengths.size) throw Bad()
                    repeat(repeat) { lengths[index++] = previous }
                }
                17 -> {
                    val repeat = bits.bits(3) + 3
                    if (index + repeat > lengths.size) throw Bad()
                    index += repeat
                }
                18 -> {
                    val repeat = bits.bits(7) + 11
                    if (index + repeat > lengths.size) throw Bad()
                    index += repeat
                }
                else -> throw Bad()
            }
        }
        return Huff(lengths.copyOfRange(0, literalCount)) to Huff(lengths.copyOfRange(literalCount, lengths.size))
    }

    private fun zlibPayload(bytes: ByteArray): ByteArray? {
        if (bytes.size < 6) return null
        val cmf = bytes[0].toInt() and 0xff
        val flg = bytes[1].toInt() and 0xff
        if (cmf and 0x0f != 8) return null
        if ((cmf * 256 + flg) % 31 != 0) return null
        if (flg and 0x20 != 0) return null
        return bytes.copyOfRange(2, bytes.size - 4)
    }
}
