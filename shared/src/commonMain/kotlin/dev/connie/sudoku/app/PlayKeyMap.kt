package dev.connie.sudoku.app

/** A key on the browser keyboard, named by its position, so Shift+1 is still the 1 key. */
enum class PlayKey {
    Z, X, C, V, Y, Space, Backspace, Delete,
    Up, Down, Left, Right,
    Digit1, Digit2, Digit3, Digit4, Digit5, Digit6, Digit7, Digit8, Digit9,
    LetterA, LetterB, LetterD, LetterE, LetterF, LetterG, LetterH, LetterI,
    Other,
}

/** What a key press on the play screen does. */
sealed interface PlayKeyAction {
    data object Clear : PlayKeyAction
    data object Undo : PlayKeyAction
    data object Redo : PlayKeyAction
    data class Move(val dRow: Int, val dCol: Int) : PlayKeyAction

    /** Select [mode], the same as tapping its button. */
    data class SetMode(val mode: InputMode) : PlayKeyAction

    /** Digit, Corner, Center, Color, then Digit again. */
    data object CycleMode : PlayKeyAction

    /**
     * Enter [symbol], a digit or a letter A–I numbered 1–9.
     * [asMode] is set when a modifier asks for a mark for this press only: Corner for Shift,
     * Center for Ctrl or Cmd. Null means the selected mode.
     */
    data class Enter(val symbol: Int, val asMode: InputMode?) : PlayKeyAction
}

fun nextInputMode(mode: InputMode): InputMode = when (mode) {
    InputMode.Digit -> InputMode.Corner
    InputMode.Corner -> InputMode.Center
    InputMode.Center -> InputMode.Color
    InputMode.Color -> InputMode.Digit
}

private fun PlayKey.digit(): Int? = when (this) {
    PlayKey.Digit1 -> 1
    PlayKey.Digit2 -> 2
    PlayKey.Digit3 -> 3
    PlayKey.Digit4 -> 4
    PlayKey.Digit5 -> 5
    PlayKey.Digit6 -> 6
    PlayKey.Digit7 -> 7
    PlayKey.Digit8 -> 8
    PlayKey.Digit9 -> 9
    else -> null
}

private fun PlayKey.letter(): Int? = when (this) {
    PlayKey.LetterA -> 1
    PlayKey.LetterB -> 2
    PlayKey.C -> 3
    PlayKey.LetterD -> 4
    PlayKey.LetterE -> 5
    PlayKey.LetterF -> 6
    PlayKey.LetterG -> 7
    PlayKey.LetterH -> 8
    PlayKey.LetterI -> 9
    else -> null
}

/**
 * SudokuPad-style keys for the browser play screen. [command] is Ctrl or Cmd.
 * Returns null when the key is not one the play screen handles, so the browser keeps it.
 *
 * Z, X, C, and V pick Digit, Corner, Center, and Color, and Space cycles them, all without
 * modifiers, so Ctrl+Z still undoes. While the Letters row is on, a plain C enters the
 * letter C, and Z, X, and V still pick modes because they are not letters A–I.
 * Shift with a digit enters a corner mark, and Ctrl or Cmd with a digit a center mark,
 * for that press only. In the Letters row the modifiers do the same for letters A–I.
 */
fun playKeyAction(
    key: PlayKey,
    shift: Boolean,
    command: Boolean,
    alt: Boolean,
    letters: Boolean,
): PlayKeyAction? {
    val plain = !shift && !command && !alt
    when (key) {
        PlayKey.Backspace, PlayKey.Delete -> return PlayKeyAction.Clear
        PlayKey.Up -> return PlayKeyAction.Move(-1, 0)
        PlayKey.Down -> return PlayKeyAction.Move(1, 0)
        PlayKey.Left -> return PlayKeyAction.Move(0, -1)
        PlayKey.Right -> return PlayKeyAction.Move(0, 1)
        PlayKey.Z -> if (command) return if (shift) PlayKeyAction.Redo else PlayKeyAction.Undo
        PlayKey.Y -> if (command) return PlayKeyAction.Redo
        else -> Unit
    }
    if (alt) return null
    if (plain) {
        when (key) {
            PlayKey.Z -> return PlayKeyAction.SetMode(InputMode.Digit)
            PlayKey.X -> return PlayKeyAction.SetMode(InputMode.Corner)
            PlayKey.C -> if (!letters) return PlayKeyAction.SetMode(InputMode.Center)
            PlayKey.V -> return PlayKeyAction.SetMode(InputMode.Color)
            PlayKey.Space -> return PlayKeyAction.CycleMode
            else -> Unit
        }
    }
    if (command && key == PlayKey.Space) return null
    val symbol = if (letters) key.letter() else key.digit()
    if (symbol == null) return null
    val asMode = when {
        command -> InputMode.Center
        shift -> InputMode.Corner
        else -> null
    }
    return PlayKeyAction.Enter(symbol, asMode)
}
