package dev.connie.sudoku.model

/**
 * A cell, 0-indexed. Row and column may be -1 when an imported clue sits just
 * outside the grid (f-puzzles writes those as `R0` / `C0`).
 */
data class CellRef(val row: Int, val col: Int) {
    fun index(cols: Int): Int = row * cols + col

    /** Canonical address used in the puzzle JSON, 1-indexed (`r1c1`). */
    fun toAddress(): String = "r${row + 1}c${col + 1}"

    override fun toString(): String = toAddress()

    companion object {
        private val pattern = Regex("""[rR](-?\d+)[cC](-?\d+)""")

        fun parse(text: String): CellRef {
            val match = pattern.matchEntire(text.trim())
                ?: throw IllegalArgumentException("Not a cell address: '$text'. Expected r1c1.")
            return CellRef(
                row = match.groupValues[1].toInt() - 1,
                col = match.groupValues[2].toInt() - 1,
            )
        }
    }
}

/** Empty cell sentinel. Digits themselves are never negative. */
const val EMPTY = -1

/**
 * Maps the puzzle's digit set onto bits so candidate masks stay numeric even when
 * a puzzle uses 0, or any other non-contiguous set, up to 62 symbols.
 */
class DigitCodec(val digits: List<Int>) {
    init {
        require(digits.isNotEmpty()) { "A puzzle needs at least one digit." }
        require(digits.distinct().size == digits.size) { "Digits must be unique: $digits" }
        require(digits.all { it >= 0 }) { "Digits must be non-negative: $digits" }
        require(digits.size <= 62) { "At most 62 digits are supported (mask width)." }
    }

    private val bitOf: Map<Int, Int> = digits.withIndex().associate { it.value to it.index }
    val allMask: Long = if (digits.size == 62) -1L ushr 2 else (1L shl digits.size) - 1
    val minimum: Int = digits.min()
    val maximum: Int = digits.max()

    fun supports(digit: Int): Boolean = digit in bitOf

    fun bit(digit: Int): Long = 1L shl bitOf.getValue(digit)

    fun indexOf(digit: Int): Int = bitOf.getValue(digit)

    fun digitAt(bit: Int): Int = digits[bit]

    fun digitsIn(mask: Long): List<Int> {
        val out = ArrayList<Int>(digits.size)
        for (i in digits.indices) {
            if (mask and (1L shl i) != 0L) out += digits[i]
        }
        return out
    }
}
