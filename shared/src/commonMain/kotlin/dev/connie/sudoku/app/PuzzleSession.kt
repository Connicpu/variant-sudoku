package dev.connie.sudoku.app

import androidx.compose.runtime.mutableStateOf
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.progress.storedSession
import dev.connie.sudoku.state.PlayState
import kotlin.reflect.KProperty

internal expect class Latest<T>(initial: T) {
    fun get(): T
    fun set(value: T)
}

/**
 * A value Compose can observe, with a copy updated at the moment of assignment.
 * Saves read [current] so a dispose or background write does not wait for a redraw.
 */
class LiveValue<T>(initial: T) {
    private val state = mutableStateOf(initial)
    private val latest = Latest(initial)

    fun current(): T = latest.get()

    operator fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value

    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        latest.set(value)
        state.value = value
    }
}

/**
 * The board and the cage strikes a puzzle screen is saving. Both are published
 * as soon as they change. [save] reads them inside the call, so the exit save
 * and a strike save cannot overwrite each other with an older copy.
 */
class PuzzleSession(initialPlay: PlayState, loaded: Boolean) {
    val playValue = LiveValue(initialPlay)
    val strikesValue = LiveValue<Map<String, Set<String>>>(emptyMap())
    val progressLoaded = LiveValue(loaded)

    fun save(progress: ProgressStore, puzzle: Puzzle, at: Long, resumeLater: Boolean) {
        val state = playValue.current()
        val strikes = strikesValue.current().mapValues { (_, combos) -> combos.sorted() }
        val stored = state.storedSession(at, resumeWhenForeground = resumeLater)
        val solvedNow = state.isSolved(puzzle.load())
        progress.write(
            puzzle,
            stored,
            solvedNow,
            strikes,
            solvedDate = if (solvedNow) currentLocalDate().iso() else null,
        )
    }
}
