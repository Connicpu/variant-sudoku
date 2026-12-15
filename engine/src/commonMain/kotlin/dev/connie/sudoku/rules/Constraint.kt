package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.CellRef

/**
 * One variant rule.
 *
 * [validate] reports a conflict only when the filled digits already make the rule
 * impossible, so an unfinished but still-legal grid stays quiet. [eliminate] may
 * remove candidates. Removals must be sound: a removed digit cannot occur in any
 * completion that satisfies this rule given the other candidates. Skipping a
 * removal is allowed; deleting a digit that still works is not.
 */
interface Constraint {
    val id: String
    val type: String

    fun validate(board: BoardView): List<Conflict>

    fun eliminate(state: SolveState)

    /**
     * Other cells that cannot hold the same digit as [index]. Empty when this
     * rule does not make cells see each other. The cell itself is not included.
     * A new all-different variant overrides this so highlighting and pencil-mark
     * cleanup follow the rule without a special case in the app.
     */
    fun sees(index: Int): List<Int> = emptyList()

    /**
     * Cells that cannot hold [digit] when [index] holds it. Rules that apply to
     * every digit keep [sees]. A rule that names only some digits, such as
     * anti-queen on 9, returns the diagonal for 9 and nothing for the others.
     */
    fun sees(index: Int, digit: Int): List<Int> = sees(index)

    /**
     * Cells that cannot hold the same letter as [index]. Defaults to [sees].
     * A digit-limited rule still separates letters across its whole geometry.
     */
    fun letterPeers(index: Int): List<Int> = sees(index)
}

data class Conflict(
    val constraintId: String,
    val constraintType: String,
    val cells: Set<CellRef>,
    val message: String,
)
