package dev.connie.sudoku.state

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import kotlinx.serialization.Serializable

/**
 * One solving session. Digits, both pencil-mark notations, player colours, the undo
 * stack, and a timer that does not need to be ticked to stay correct.
 *
 * [elapsedMillis] is the accumulated paused time. While [timerRunning] is true,
 * the on-screen time is [elapsedMillis] plus the time since [timerAnchorEpochMillis].
 * [freeze] bakes that in so a saved file stays accurate after the process exits.
 * Undo stores whole board snapshots; a 9×9 board is small enough that this stays simple.
 */
@Serializable
data class PlayState(
    val puzzleId: String,
    val values: List<Int>,
    val cornerMarks: List<List<Int>>,
    val centerMarks: List<List<Int>>,
    val colors: List<String?>,
    /**
     * Fog of war visibility, one flag per cell. Empty means the puzzle has no fog.
     * With no custom triggers, a correct digit reveals the 3×3 around that cell.
     * Triggers reveal only their own cells, and fog returns if the digit is cleared.
     */
    val revealed: List<Boolean> = emptyList(),
    val elapsedMillis: Long = 0,
    val timerRunning: Boolean = false,
    val timerAnchorEpochMillis: Long? = null,
    val undo: List<BoardSnap> = emptyList(),
    val redo: List<BoardSnap> = emptyList(),
) {
    fun valueArray(): IntArray = values.toIntArray()

    fun displayedElapsed(nowEpochMillis: Long): Long {
        val running = if (timerRunning && timerAnchorEpochMillis != null) {
            (nowEpochMillis - timerAnchorEpochMillis).coerceAtLeast(0)
        } else {
            0
        }
        return elapsedMillis + running
    }

    fun freeze(nowEpochMillis: Long): PlayState = copy(
        elapsedMillis = displayedElapsed(nowEpochMillis),
        timerRunning = false,
        timerAnchorEpochMillis = null,
    )

    fun resumeTimer(nowEpochMillis: Long): PlayState = if (timerRunning) {
        this
    } else {
        copy(timerRunning = true, timerAnchorEpochMillis = nowEpochMillis)
    }

    fun pauseTimer(nowEpochMillis: Long): PlayState = if (!timerRunning) this else freeze(nowEpochMillis)

    fun enterDigit(puzzle: LoadedPuzzle, index: Int, digit: Int): PlayState {
        if (!canEdit(puzzle, index) || !puzzle.grid.codec.supports(digit)) return this
        val next = values.toMutableList()
        if (next[index] == digit) {
            next[index] = EMPTY
        } else {
            next[index] = digit
        }
        return commit(
            puzzle,
            next,
            clearedMarks(index),
            clearedMarks(index, center = true),
            colors,
            fogVisibility(puzzle, next),
        )
    }

    fun clearCell(puzzle: LoadedPuzzle, index: Int): PlayState {
        if (!canEdit(puzzle, index)) return this
        if (values[index] == EMPTY && cornerMarks[index].isEmpty() && centerMarks[index].isEmpty()) return this
        val next = values.toMutableList()
        next[index] = EMPTY
        return commit(puzzle, next, clearedMarks(index), clearedMarks(index, center = true), colors, fogVisibility(puzzle, next))
    }

    fun toggleCorner(puzzle: LoadedPuzzle, index: Int, digit: Int): PlayState =
        toggleMark(puzzle, index, digit, corner = true)

    fun toggleCenter(puzzle: LoadedPuzzle, index: Int, digit: Int): PlayState =
        toggleMark(puzzle, index, digit, corner = false)

    fun setColor(puzzle: LoadedPuzzle, index: Int, color: String?): PlayState {
        if (!canEdit(puzzle, index) || colors[index] == color) return this
        val next = colors.toMutableList()
        next[index] = color
        return commit(puzzle, values, cornerMarks, centerMarks, next)
    }

    fun undo(): PlayState {
        if (undo.isEmpty()) return this
        val previous = undo.last()
        return copy(
            values = previous.values,
            cornerMarks = previous.cornerMarks,
            centerMarks = previous.centerMarks,
            colors = previous.colors,
            revealed = previous.revealed,
            undo = undo.dropLast(1),
            redo = listOf(snap()) + redo,
        )
    }

    fun redo(): PlayState {
        if (redo.isEmpty()) return this
        val next = redo.first()
        return copy(
            values = next.values,
            cornerMarks = next.cornerMarks,
            centerMarks = next.centerMarks,
            colors = next.colors,
            revealed = next.revealed,
            undo = undo + snap(),
            redo = redo.drop(1),
        )
    }

    /** A cell is visible when the puzzle has no fog, or fog has been lifted there. */
    fun showsCell(puzzle: Puzzle, index: Int): Boolean {
        if (puzzle.fog == null) return true
        if (revealed.size != puzzle.cellCount) return false
        return revealed[index]
    }

    private fun toggleMark(puzzle: LoadedPuzzle, index: Int, digit: Int, corner: Boolean): PlayState {
        if (!canEdit(puzzle, index) || values[index] != EMPTY || !puzzle.grid.codec.supports(digit)) return this
        val source = if (corner) cornerMarks else centerMarks
        val updated = source.toMutableList()
        val marks = updated[index].toMutableSet()
        if (!marks.add(digit)) marks.remove(digit)
        updated[index] = marks.sorted()
        return if (corner) {
            commit(puzzle, values, updated, centerMarks, colors)
        } else {
            commit(puzzle, values, cornerMarks, updated, colors)
        }
    }

    private fun canEdit(puzzle: LoadedPuzzle, index: Int): Boolean =
        index in values.indices && !puzzle.isGiven(index)

    private fun clearedMarks(index: Int, center: Boolean = false): List<List<Int>> {
        val source = if (center) centerMarks else cornerMarks
        return source.mapIndexed { cell, marks -> if (cell == index) emptyList() else marks }
    }

    private fun commit(
        puzzle: LoadedPuzzle,
        newValues: List<Int>,
        newCorners: List<List<Int>>,
        newCenters: List<List<Int>>,
        newColors: List<String?>,
        newRevealed: List<Boolean> = revealed,
    ): PlayState {
        if (newValues == values && newCorners == cornerMarks && newCenters == centerMarks &&
            newColors == colors && newRevealed == revealed
        ) {
            return this
        }
        val history = (undo + snap()).takeLast(UNDO_LIMIT)
        return copy(
            values = newValues,
            cornerMarks = newCorners,
            centerMarks = newCenters,
            colors = newColors,
            revealed = newRevealed,
            undo = history,
            redo = emptyList(),
        )
    }

    private fun snap(): BoardSnap = BoardSnap(values, cornerMarks, centerMarks, colors, revealed)

    private fun fogVisibility(puzzle: LoadedPuzzle, values: List<Int>): List<Boolean> =
        visibleFog(puzzle.puzzle, puzzle.grid, values)

    companion object {
        const val UNDO_LIMIT = 200

        fun start(puzzle: Puzzle, nowEpochMillis: Long? = null): PlayState {
            val loaded = puzzle.load()
            val count = loaded.grid.cellCount
            val values = MutableList(count) { EMPTY }
            for ((address, digit) in puzzle.givens) values[loaded.grid.indexOf(address)] = digit
            for ((address, digit) in puzzle.entered) {
                val index = loaded.grid.indexOf(address)
                if (!loaded.isGiven(index)) values[index] = digit
            }
            fun marks(source: Map<String, List<Int>>): List<List<Int>> {
                val out = MutableList(count) { emptyList<Int>() }
                for ((address, digits) in source) {
                    val index = loaded.grid.indexOf(address)
                    out[index] = digits.filter { loaded.grid.codec.supports(it) }.distinct().sorted()
                }
                return out
            }
            val colors = MutableList<String?>(count) { null }
            for ((address, color) in puzzle.startingColors) {
                colors[loaded.grid.indexOf(address)] = color
            }
            val revealed = visibleFog(puzzle, loaded.grid, values)
            return PlayState(
                puzzleId = puzzle.id,
                values = values,
                cornerMarks = marks(puzzle.startingCornerMarks),
                centerMarks = marks(puzzle.startingCenterMarks),
                colors = colors,
                revealed = revealed,
                elapsedMillis = 0,
                timerRunning = nowEpochMillis != null,
                timerAnchorEpochMillis = nowEpochMillis,
            )
        }
    }
}

/**
 * SudokuPad fog visibility for [values]. Lights start clear. With no triggers, every
 * cell that already matches the solution also clears the 3×3 around it, including
 * givens. Triggers replace that 3×3 and reveal only their listed cells.
 */
internal fun visibleFog(puzzle: Puzzle, grid: Grid, values: List<Int>): List<Boolean> {
    val fog = puzzle.fog ?: return emptyList()
    val revealed = BooleanArray(grid.cellCount)
    for (light in fog.lights) {
        val index = runCatching { grid.indexOf(light) }.getOrNull() ?: continue
        revealed[index] = true
    }
    val solution = puzzle.solution
    if (fog.triggers.isNotEmpty()) {
        if (solution != null) {
            for (trigger in fog.triggers) {
                val ready = trigger.cells.all { address ->
                    val index = runCatching { grid.indexOf(address) }.getOrNull() ?: return@all false
                    val expected = solution.getOrNull(index) ?: return@all false
                    expected != EMPTY && values.getOrNull(index) == expected
                }
                if (!ready) continue
                for (address in trigger.reveal) {
                    val index = runCatching { grid.indexOf(address) }.getOrNull() ?: continue
                    revealed[index] = true
                }
            }
        }
    } else if (solution != null) {
        for (index in values.indices) {
            val expected = solution.getOrNull(index) ?: continue
            if (expected == EMPTY || values.getOrNull(index) != expected) continue
            revealed[index] = true
            for (neighbor in grid.king(index)) revealed[neighbor] = true
        }
    }
    return revealed.toList()
}

@Serializable
data class BoardSnap(
    val values: List<Int>,
    val cornerMarks: List<List<Int>>,
    val centerMarks: List<List<Int>>,
    val colors: List<String?>,
    val revealed: List<Boolean> = emptyList(),
)
