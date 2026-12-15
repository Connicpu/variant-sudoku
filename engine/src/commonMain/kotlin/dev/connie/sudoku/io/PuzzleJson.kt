package dev.connie.sudoku.io

import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.state.PlayState
import kotlinx.serialization.json.Json

/** Shared JSON codec for puzzles and saved sessions. */
object PuzzleJson {
    val json: Json = Json {
        prettyPrint = true
        encodeDefaults = false
        explicitNulls = false
        ignoreUnknownKeys = true
        isLenient = true
        classDiscriminator = "type"
    }

    fun encode(puzzle: Puzzle): String = json.encodeToString(Puzzle.serializer(), puzzle)

    fun decode(text: String): Puzzle = json.decodeFromString(Puzzle.serializer(), text)

    fun encode(state: PlayState): String = json.encodeToString(PlayState.serializer(), state)

    fun decodeState(text: String): PlayState = json.decodeFromString(PlayState.serializer(), text)
}
