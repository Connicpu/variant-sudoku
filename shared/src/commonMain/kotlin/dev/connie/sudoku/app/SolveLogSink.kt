package dev.connie.sudoku.app

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.state.PlayState

/**
 * Silent solve-move logging. Android records and uploads with a build-time token.
 * Web records and uploads with a same-origin start token. Other platforms ignore
 * every call, so the puzzle screen stays unchanged.
 */
interface SolveLogSink {
    fun openPuzzle(puzzle: Puzzle, play: PlayState, alreadySolved: Boolean, nowEpochMillis: Long) {}

    fun notePlay(
        puzzle: Puzzle,
        loaded: LoadedPuzzle,
        before: PlayState,
        after: PlayState,
        nowEpochMillis: Long,
    ) {
    }

    fun markSolved(puzzle: Puzzle, nowEpochMillis: Long) {}

    fun markRestart(puzzle: Puzzle, nowEpochMillis: Long) {}

    fun pause(nowEpochMillis: Long) {}

    fun resume(nowEpochMillis: Long) {}

    fun persistActive() {}

    fun leavePuzzle(nowEpochMillis: Long) {}

    fun flush() {}
}

object SilentSolveLogs : SolveLogSink
