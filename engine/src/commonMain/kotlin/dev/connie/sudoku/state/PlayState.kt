package dev.connie.sudoku.state

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import kotlinx.serialization.Serializable

/**
 * One solving session. Digits, letter labels (A–I, stored as 1–9), both pencil-mark
 * notations, player colours, the undo stack, and a timer that does not need to be ticked
 * to stay correct. Letters are a separate layer: they mark a session started, the
 * same way a pencil mark does, and they are not part of the solution.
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
    /** Placed letters, 1–9 for A–I. A list shorter than the grid means those cells are blank. */
    val letters: List<Int> = emptyList(),
    val letterCorners: List<List<Int>> = emptyList(),
    val letterCenters: List<List<Int>> = emptyList(),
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

    /**
     * Digit mode. One selected cell places or clears [digit]. Several selected
     * cells receive [digit] when no two of them share a box or irregular region.
     * When two share a region, [digit] is toggled as a corner mark, skipping
     * givens and cells that already hold a digit. Either edit is one undo step.
     */
    fun enterSelectionDigit(puzzle: LoadedPuzzle, indexes: Collection<Int>, digit: Int): PlayState {
        val cells = indexes.distinct()
        if (!placesFullDigits(puzzle.grid, cells)) return toggleMarks(puzzle, cells, digit, corner = true)
        val index = cells.singleOrNull() ?: return fillDigits(puzzle, cells, digit)
        return enterDigit(puzzle, index, digit)
    }

    /**
     * Digit-mode Clear. A selection that would place full digits has those digits
     * and their pencil marks removed. A selection that would write corner marks
     * has the corner marks removed and the digits left in place. One undo step.
     */
    fun clearSelection(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState {
        val cells = indexes.distinct()
        return if (placesFullDigits(puzzle.grid, cells)) {
            clearDigits(puzzle, cells)
        } else {
            clearCornerMarks(puzzle, cells)
        }
    }

    fun enterDigit(puzzle: LoadedPuzzle, index: Int, digit: Int): PlayState {
        if (!canEdit(puzzle, index) || !puzzle.grid.codec.supports(digit)) return this
        val next = values.toMutableList()
        val placing = next[index] != digit
        if (placing) next[index] = digit else next[index] = EMPTY
        val revealed = fogVisibility(puzzle, next)
        return commit(
            puzzle,
            next,
            stripSeenMarks(puzzle, if (placing) listOf(index) else emptyList(), digit, clearedMarks(index), revealed),
            stripSeenMarks(puzzle, if (placing) listOf(index) else emptyList(), digit, clearedMarks(index, center = true), revealed),
            colors,
            revealed,
        )
    }

    /**
     * SudokuPad multi-cell digit entry: write [digit] into every selected empty
     * cell that is not a given. Cells that already hold a digit are left alone.
     * Pencil marks of [digit] are removed from every visible cell those placements
     * see. The whole change is one undo step.
     */
    fun fillDigits(puzzle: LoadedPuzzle, indexes: Collection<Int>, digit: Int): PlayState {
        if (!puzzle.grid.codec.supports(digit)) return this
        val next = values.toMutableList()
        val placed = ArrayList<Int>()
        for (index in indexes.distinct()) {
            if (!canEdit(puzzle, index) || next[index] != EMPTY) continue
            next[index] = digit
            placed += index
        }
        if (placed.isEmpty()) return this
        val revealed = fogVisibility(puzzle, next)
        val placedSet = placed.toSet()
        val corners = stripSeenMarks(
            puzzle,
            placed,
            digit,
            cornerMarks.mapIndexed { index, marks -> if (index in placedSet) emptyList() else marks },
            revealed,
        )
        val centers = stripSeenMarks(
            puzzle,
            placed,
            digit,
            centerMarks.mapIndexed { index, marks -> if (index in placedSet) emptyList() else marks },
            revealed,
        )
        return commit(puzzle, next, corners, centers, colors, revealed)
    }

    fun clearCell(puzzle: LoadedPuzzle, index: Int): PlayState = clearDigits(puzzle, listOf(index))

    fun clearDigits(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState {
        val next = values.toMutableList()
        val hit = ArrayList<Int>()
        for (index in indexes.distinct()) {
            if (!canEdit(puzzle, index)) continue
            if (next[index] == EMPTY && cornerMarks[index].isEmpty() && centerMarks[index].isEmpty()) continue
            next[index] = EMPTY
            hit += index
        }
        if (hit.isEmpty()) return this
        val hitSet = hit.toSet()
        return commit(
            puzzle,
            next,
            cornerMarks.mapIndexed { index, marks -> if (index in hitSet) emptyList() else marks },
            centerMarks.mapIndexed { index, marks -> if (index in hitSet) emptyList() else marks },
            colors,
            fogVisibility(puzzle, next),
        )
    }

    fun clearCornerMarks(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState =
        clearMarkLayer(puzzle, indexes, corner = true)

    fun clearCenterMarks(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState =
        clearMarkLayer(puzzle, indexes, corner = false)

    fun clearColors(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState {
        val targets = indexes.distinct().filter { canEdit(puzzle, it) && colors[it] != null }.toSet()
        if (targets.isEmpty()) return this
        val next = colors.mapIndexed { index, color -> if (index in targets) null else color }
        return commit(puzzle, values, cornerMarks, centerMarks, next)
    }

    fun toggleCorner(puzzle: LoadedPuzzle, index: Int, digit: Int): PlayState =
        toggleMarks(puzzle, listOf(index), digit, corner = true)

    fun toggleCenter(puzzle: LoadedPuzzle, index: Int, digit: Int): PlayState =
        toggleMarks(puzzle, listOf(index), digit, corner = false)

    /**
     * SudokuPad pencil marks on a selection. When every editable empty cell already
     * has [digit], it is removed. Otherwise it is added to each of those cells.
     * One undo step.
     */
    fun toggleMarks(puzzle: LoadedPuzzle, indexes: Collection<Int>, digit: Int, corner: Boolean): PlayState {
        if (!puzzle.grid.codec.supports(digit)) return this
        val targets = indexes.distinct().filter { canEdit(puzzle, it) && values[it] == EMPTY }
        if (targets.isEmpty()) return this
        val source = if (corner) cornerMarks else centerMarks
        val remove = targets.all { digit in source[it] }
        val updated = source.toMutableList()
        for (index in targets) {
            val marks = updated[index].toMutableSet()
            if (remove) marks.remove(digit) else marks.add(digit)
            updated[index] = marks.sorted()
        }
        return if (corner) {
            commit(puzzle, values, updated, centerMarks, colors)
        } else {
            commit(puzzle, values, cornerMarks, updated, colors)
        }
    }

    fun setColor(puzzle: LoadedPuzzle, index: Int, color: String?): PlayState =
        paintCells(puzzle, listOf(index), color)

    /** Colour every selected editable cell. If they already share [color], clear it. */
    fun paintCells(puzzle: LoadedPuzzle, indexes: Collection<Int>, color: String?): PlayState {
        val targets = indexes.distinct().filter { canEdit(puzzle, it) }
        if (targets.isEmpty()) return this
        val clear = color != null && targets.all { colors[it] == color }
        val applied = if (clear) null else color
        val next = colors.toMutableList()
        var changed = false
        for (index in targets) {
            if (next[index] != applied) {
                next[index] = applied
                changed = true
            }
        }
        if (!changed) return this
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
            letters = previous.letters.fit(previous.values.size, letters),
            letterCorners = previous.letterCorners.fitMarks(previous.values.size, letterCorners),
            letterCenters = previous.letterCenters.fitMarks(previous.values.size, letterCenters),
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
            letters = next.letters.fit(next.values.size, letters),
            letterCorners = next.letterCorners.fitMarks(next.values.size, letterCorners),
            letterCenters = next.letterCenters.fitMarks(next.values.size, letterCenters),
            undo = undo + snap(),
            redo = redo.drop(1),
        )
    }

    /**
     * Letter mode, mirroring digit entry. A single cell toggles [letter]. A selection
     * whose cells lie in different regions receives the letter in each cell. When two
     * share a region, [letter] is toggled as a corner mark. One undo step.
     */
    fun enterSelectionLetter(puzzle: LoadedPuzzle, indexes: Collection<Int>, letter: Int): PlayState {
        val cells = indexes.distinct()
        if (!placesFullDigits(puzzle.grid, cells)) return toggleLetterMarks(puzzle, cells, letter, corner = true)
        val index = cells.singleOrNull() ?: return fillLetters(puzzle, cells, letter)
        return enterLetter(puzzle, index, letter)
    }

    fun toggleLetterCorner(puzzle: LoadedPuzzle, indexes: Collection<Int>, letter: Int): PlayState =
        toggleLetterMarks(puzzle, indexes, letter, corner = true)

    fun toggleLetterCenter(puzzle: LoadedPuzzle, indexes: Collection<Int>, letter: Int): PlayState =
        toggleLetterMarks(puzzle, indexes, letter, corner = false)

    fun clearPlacedLetters(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState {
        val count = puzzle.grid.cellCount
        val (base, corners, centers) = paddedLetters(count)
        val targets = indexes.distinct().filter { it in base.indices && base[it] != EMPTY }.toSet()
        if (targets.isEmpty()) return this
        val next = base.mapIndexed { index, letter -> if (index in targets) EMPTY else letter }
        return commit(
            puzzle, values, cornerMarks, centerMarks, colors,
            newLetters = next, newLetterCorners = corners, newLetterCenters = centers,
        )
    }

    /**
     * Letter-mode Clear, mirroring [clearSelection]. A selection that would place
     * letters clears those letters and their pencil marks. A selection that would
     * write corner marks clears the corner marks and leaves the letters.
     */
    fun clearSelectionLetters(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState {
        val cells = indexes.distinct()
        return if (placesFullDigits(puzzle.grid, cells)) {
            clearLettersAndMarks(puzzle, cells)
        } else {
            clearLetterCorners(puzzle, cells)
        }
    }

    fun clearLetterCorners(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState =
        clearLetterLayer(puzzle, indexes, corner = true)

    fun clearLetterCenters(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState =
        clearLetterLayer(puzzle, indexes, corner = false)

    /** Cells whose placed letter repeats in a row, column, box, or another no-repeat rule. */
    fun conflictingLetterCells(loaded: LoadedPuzzle): Set<Int> {
        val placed = paddedLetters(loaded.grid.cellCount).first
        val bad = HashSet<Int>()
        for (index in placed.indices) {
            val letter = placed[index]
            if (letter == EMPTY) continue
            for (other in loaded.letterPeers(index)) {
                if (placed.getOrNull(other) == letter) {
                    bad += index
                    bad += other
                }
            }
        }
        return bad
    }

    /** Placed letters that rule a letter out of each cell, for pencil-mark colouring. */
    fun ruledOutLetters(loaded: LoadedPuzzle): List<Set<Int>> {
        val count = loaded.grid.cellCount
        val placed = paddedLetters(count).first
        val ruled = Array(count) { HashSet<Int>() }
        for (index in placed.indices) {
            val letter = placed[index]
            if (letter == EMPTY) continue
            for (other in loaded.letterPeers(index)) {
                if (other in ruled.indices) ruled[other].add(letter)
            }
        }
        return ruled.map { it.toSet() }
    }

    /** A cell is visible when the puzzle has no fog, or fog has been lifted there. */
    fun showsCell(puzzle: Puzzle, index: Int): Boolean {
        if (puzzle.fog == null) return true
        if (revealed.size != puzzle.cellCount) return false
        return revealed[index]
    }

    /**
     * The board as the player can see it. A cell still under fog reads as empty, whether
     * it holds a given or a digit typed there, so a hidden given never feeds a conflict,
     * a red pencil mark, same-digit highlighting, or a double-tap selection. Once fog
     * lifts from a cell its digit counts again. Without fog this is [values] itself.
     */
    fun visibleValues(puzzle: Puzzle): List<Int> {
        if (puzzle.fog == null) return values
        return List(values.size) { index ->
            val value = values[index]
            if (value != EMPTY && showsCell(puzzle, index)) value else EMPTY
        }
    }

    /**
     * The digits drawn on the board: a given still under fog reads as empty, and a digit
     * the player typed under fog stays, because it is drawn. The digit keys count this, so
     * a key does not dim because of a given the player cannot see.
     */
    fun shownValues(puzzle: LoadedPuzzle): List<Int> {
        if (puzzle.puzzle.fog == null) return values
        return List(values.size) { index ->
            val value = values[index]
            if (value == EMPTY || (puzzle.isGiven(index) && !showsCell(puzzle.puzzle, index))) EMPTY else value
        }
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

    /**
     * True when a digit press should fill cells rather than toggle corner marks.
     * A single cell always fills. A larger selection fills only when no two
     * selected cells belong to the same region. Cells in no region do not
     * count as sharing one.
     */
    private fun placesFullDigits(grid: Grid, cells: List<Int>): Boolean {
        if (cells.size <= 1) return true
        val seen = HashSet<Int>()
        for (index in cells) {
            if (index !in grid.regionOf.indices) continue
            val region = grid.regionOf[index]
            if (region < 0) continue
            if (!seen.add(region)) return false
        }
        return true
    }

    private fun clearMarkLayer(puzzle: LoadedPuzzle, indexes: Collection<Int>, corner: Boolean): PlayState {
        val source = if (corner) cornerMarks else centerMarks
        val targets = indexes.distinct().filter { canEdit(puzzle, it) && source[it].isNotEmpty() }.toSet()
        if (targets.isEmpty()) return this
        val updated = source.mapIndexed { index, marks -> if (index in targets) emptyList() else marks }
        return if (corner) {
            commit(puzzle, values, updated, centerMarks, colors)
        } else {
            commit(puzzle, values, cornerMarks, updated, colors)
        }
    }

    /**
     * Drop [digit] from corner or centre marks in visible cells that see a placement.
     * Fogged cells are left alone, so a covered mark is not changed until it is visible.
     */
    private fun stripSeenMarks(
        puzzle: LoadedPuzzle,
        placed: List<Int>,
        digit: Int,
        marks: List<List<Int>>,
        revealed: List<Boolean>,
    ): List<List<Int>> {
        if (placed.isEmpty()) return marks
        val placedSet = placed.toSet()
        val victims = HashSet<Int>()
        for (index in placed) {
            for (other in puzzle.seenCells(index, digit)) {
                if (other in placedSet) continue
                if (!markVisible(puzzle, revealed, other)) continue
                victims += other
            }
        }
        if (victims.isEmpty()) return marks
        return marks.mapIndexed { index, list ->
            if (index !in victims || digit !in list) list else list.filter { it != digit }
        }
    }

    private fun markVisible(puzzle: LoadedPuzzle, revealed: List<Boolean>, index: Int): Boolean {
        if (puzzle.puzzle.fog == null) return true
        return revealed.getOrNull(index) == true
    }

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
        newLetters: List<Int> = letters,
        newLetterCorners: List<List<Int>> = letterCorners,
        newLetterCenters: List<List<Int>> = letterCenters,
    ): PlayState {
        if (newValues == values && newCorners == cornerMarks && newCenters == centerMarks &&
            newColors == colors && newRevealed == revealed && newLetters == letters &&
            newLetterCorners == letterCorners && newLetterCenters == letterCenters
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
            letters = newLetters,
            letterCorners = newLetterCorners,
            letterCenters = newLetterCenters,
            undo = history,
            redo = emptyList(),
        )
    }

    private fun snap(): BoardSnap = BoardSnap(
        values,
        cornerMarks,
        centerMarks,
        colors,
        revealed,
        letters = paddedLetters(values.size).first,
        letterCorners = paddedLetters(values.size).second,
        letterCenters = paddedLetters(values.size).third,
    )

    private fun paddedLetters(count: Int): Triple<List<Int>, List<List<Int>>, List<List<Int>>> {
        val base = if (letters.size == count) letters else List(count) { letters.getOrNull(it) ?: EMPTY }
        val corners = if (letterCorners.size == count) letterCorners else List(count) { letterCorners.getOrNull(it) ?: emptyList() }
        val centers = if (letterCenters.size == count) letterCenters else List(count) { letterCenters.getOrNull(it) ?: emptyList() }
        return Triple(base, corners, centers)
    }

    private fun enterLetter(puzzle: LoadedPuzzle, index: Int, letter: Int): PlayState {
        if (index !in values.indices || !puzzle.grid.codec.supports(letter)) return this
        val (base, corners, centers) = paddedLetters(puzzle.grid.cellCount)
        val next = base.toMutableList()
        val placing = next[index] != letter
        next[index] = if (placing) letter else EMPTY
        val clearedCorners = corners.mapIndexed { cell, marks -> if (cell == index) emptyList() else marks }
        val clearedCenters = centers.mapIndexed { cell, marks -> if (cell == index) emptyList() else marks }
        val placed = if (placing) listOf(index) else emptyList()
        return commit(
            puzzle, values, cornerMarks, centerMarks, colors,
            newLetters = next,
            newLetterCorners = stripSeenLetters(puzzle, placed, letter, clearedCorners),
            newLetterCenters = stripSeenLetters(puzzle, placed, letter, clearedCenters),
        )
    }

    private fun fillLetters(puzzle: LoadedPuzzle, indexes: Collection<Int>, letter: Int): PlayState {
        if (!puzzle.grid.codec.supports(letter)) return this
        val (base, corners, centers) = paddedLetters(puzzle.grid.cellCount)
        val next = base.toMutableList()
        val placed = ArrayList<Int>()
        for (index in indexes.distinct()) {
            if (index !in next.indices || next[index] != EMPTY) continue
            next[index] = letter
            placed += index
        }
        if (placed.isEmpty()) return this
        val placedSet = placed.toSet()
        val clearedCorners = corners.mapIndexed { index, marks -> if (index in placedSet) emptyList() else marks }
        val clearedCenters = centers.mapIndexed { index, marks -> if (index in placedSet) emptyList() else marks }
        return commit(
            puzzle, values, cornerMarks, centerMarks, colors,
            newLetters = next,
            newLetterCorners = stripSeenLetters(puzzle, placed, letter, clearedCorners),
            newLetterCenters = stripSeenLetters(puzzle, placed, letter, clearedCenters),
        )
    }

    /** Drop [letter] from visible letter marks in cells that share a no-repeat rule with a placement. */
    private fun stripSeenLetters(
        puzzle: LoadedPuzzle,
        placed: List<Int>,
        letter: Int,
        marks: List<List<Int>>,
    ): List<List<Int>> {
        if (placed.isEmpty()) return marks
        val placedSet = placed.toSet()
        val victims = HashSet<Int>()
        for (index in placed) {
            for (other in puzzle.letterPeers(index)) {
                if (other in placedSet) continue
                if (!markVisible(puzzle, revealed, other)) continue
                victims += other
            }
        }
        if (victims.isEmpty()) return marks
        return marks.mapIndexed { index, list ->
            if (index !in victims || letter !in list) list else list.filter { it != letter }
        }
    }

    private fun clearLettersAndMarks(puzzle: LoadedPuzzle, indexes: Collection<Int>): PlayState {
        val (base, corners, centers) = paddedLetters(puzzle.grid.cellCount)
        val hit = indexes.distinct().filter { index ->
            index in base.indices &&
                (base[index] != EMPTY || corners[index].isNotEmpty() || centers[index].isNotEmpty())
        }.toSet()
        if (hit.isEmpty()) return this
        return commit(
            puzzle, values, cornerMarks, centerMarks, colors,
            newLetters = base.mapIndexed { index, letter -> if (index in hit) EMPTY else letter },
            newLetterCorners = corners.mapIndexed { index, marks -> if (index in hit) emptyList() else marks },
            newLetterCenters = centers.mapIndexed { index, marks -> if (index in hit) emptyList() else marks },
        )
    }

    private fun toggleLetterMarks(
        puzzle: LoadedPuzzle,
        indexes: Collection<Int>,
        letter: Int,
        corner: Boolean,
    ): PlayState {
        if (!puzzle.grid.codec.supports(letter)) return this
        val (base, corners, centers) = paddedLetters(puzzle.grid.cellCount)
        val source = if (corner) corners else centers
        val targets = indexes.distinct().filter { index ->
            index in base.indices && base[index] == EMPTY && (values.getOrNull(index) ?: EMPTY) == EMPTY
        }
        if (targets.isEmpty()) return this
        val remove = targets.all { letter in source[it] }
        val updated = source.toMutableList()
        for (index in targets) {
            val marks = updated[index].toMutableSet()
            if (remove) marks.remove(letter) else marks.add(letter)
            updated[index] = marks.sorted()
        }
        return if (corner) {
            commit(
                puzzle, values, cornerMarks, centerMarks, colors,
                newLetters = base, newLetterCorners = updated, newLetterCenters = centers,
            )
        } else {
            commit(
                puzzle, values, cornerMarks, centerMarks, colors,
                newLetters = base, newLetterCorners = corners, newLetterCenters = updated,
            )
        }
    }

    private fun clearLetterLayer(puzzle: LoadedPuzzle, indexes: Collection<Int>, corner: Boolean): PlayState {
        val (base, corners, centers) = paddedLetters(puzzle.grid.cellCount)
        val source = if (corner) corners else centers
        val targets = indexes.distinct().filter { it in source.indices && source[it].isNotEmpty() }.toSet()
        if (targets.isEmpty()) return this
        val updated = source.mapIndexed { index, marks -> if (index in targets) emptyList() else marks }
        return if (corner) {
            commit(
                puzzle, values, cornerMarks, centerMarks, colors,
                newLetters = base, newLetterCorners = updated, newLetterCenters = centers,
            )
        } else {
            commit(
                puzzle, values, cornerMarks, centerMarks, colors,
                newLetters = base, newLetterCorners = corners, newLetterCenters = updated,
            )
        }
    }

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
            val blank = List(count) { EMPTY }
            val noMarks = List(count) { emptyList<Int>() }
            return PlayState(
                puzzleId = puzzle.id,
                values = values,
                cornerMarks = marks(puzzle.startingCornerMarks),
                centerMarks = marks(puzzle.startingCenterMarks),
                colors = colors,
                revealed = revealed,
                letters = blank,
                letterCorners = noMarks,
                letterCenters = noMarks,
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
 * givens. Triggers replace that 3×3 and reveal only their listed cells. A trigger
 * with [FogTrigger.requiresReveal] also waits until every cell in its [FogTrigger.cells]
 * is uncovered. Triggers are re-checked until nothing new is revealed, so one reveal
 * can set off the next.
 */
fun visibleFog(puzzle: Puzzle, grid: Grid, values: List<Int>): List<Boolean> {
    val fog = puzzle.fog ?: return emptyList()
    val revealed = BooleanArray(grid.cellCount)
    for (light in fog.lights) {
        val index = runCatching { grid.indexOf(light) }.getOrNull() ?: continue
        revealed[index] = true
    }
    val solution = puzzle.solution
    if (fog.triggers.isNotEmpty()) {
        if (solution != null) {
            fun indexOf(address: String): Int? = runCatching { grid.indexOf(address) }.getOrNull()
            fun correct(address: String): Boolean {
                val index = indexOf(address) ?: return false
                val expected = solution.getOrNull(index) ?: return false
                return expected != EMPTY && values.getOrNull(index) == expected
            }
            val fired = BooleanArray(fog.triggers.size)
            var changed = true
            while (changed) {
                changed = false
                fog.triggers.forEachIndexed { t, trigger ->
                    if (fired[t]) return@forEachIndexed
                    val ready = trigger.cells.all { address ->
                        correct(address) && (!trigger.requiresReveal || indexOf(address)?.let { revealed[it] } == true)
                    }
                    if (!ready) return@forEachIndexed
                    fired[t] = true
                    for (address in trigger.reveal) {
                        val index = indexOf(address) ?: continue
                        if (!revealed[index]) {
                            revealed[index] = true
                            changed = true
                        }
                    }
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
    val letters: List<Int> = emptyList(),
    val letterCorners: List<List<Int>> = emptyList(),
    val letterCenters: List<List<Int>> = emptyList(),
)

private fun List<Int>.fit(count: Int, fallback: List<Int>): List<Int> = if (size == count) this else fallback

private fun List<List<Int>>.fitMarks(count: Int, fallback: List<List<Int>>): List<List<Int>> =
    if (size == count) this else fallback
