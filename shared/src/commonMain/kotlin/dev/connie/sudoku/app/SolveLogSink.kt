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

    fun discardPending() {}
}

object SilentSolveLogs : SolveLogSink

/**
 * Wraps a [SolveLogSink] with a user opt-out toggle. When [enabled] returns false,
 * no solve traces are recorded, enqueued, or flushed.
 */
class ToggleableSolveLogSink(
    private val delegate: SolveLogSink,
    private val enabled: () -> Boolean,
) : SolveLogSink {
    override fun openPuzzle(puzzle: Puzzle, play: PlayState, alreadySolved: Boolean, nowEpochMillis: Long) {
        if (enabled()) delegate.openPuzzle(puzzle, play, alreadySolved, nowEpochMillis)
    }

    override fun notePlay(
        puzzle: Puzzle,
        loaded: LoadedPuzzle,
        before: PlayState,
        after: PlayState,
        nowEpochMillis: Long,
    ) {
        if (enabled()) delegate.notePlay(puzzle, loaded, before, after, nowEpochMillis)
    }

    override fun markSolved(puzzle: Puzzle, nowEpochMillis: Long) {
        if (enabled()) delegate.markSolved(puzzle, nowEpochMillis)
    }

    override fun markRestart(puzzle: Puzzle, nowEpochMillis: Long) {
        if (enabled()) delegate.markRestart(puzzle, nowEpochMillis)
    }

    override fun pause(nowEpochMillis: Long) {
        if (enabled()) delegate.pause(nowEpochMillis)
    }

    override fun resume(nowEpochMillis: Long) {
        if (enabled()) delegate.resume(nowEpochMillis)
    }

    override fun persistActive() {
        if (enabled()) delegate.persistActive()
    }

    override fun leavePuzzle(nowEpochMillis: Long) {
        if (enabled()) delegate.leavePuzzle(nowEpochMillis)
    }

    override fun flush() {
        if (enabled()) delegate.flush()
    }

    override fun discardPending() {
        delegate.discardPending()
    }
}
