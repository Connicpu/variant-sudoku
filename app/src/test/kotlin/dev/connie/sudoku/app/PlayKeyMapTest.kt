package dev.connie.sudoku.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayKeyMapTest {
    private fun digits(key: PlayKey, shift: Boolean = false, command: Boolean = false, letters: Boolean = false) =
        playKeyAction(key, shift = shift, command = command, alt = false, letters = letters)

    @Test
    fun modeKeysPickModesWithoutModifiers() {
        assertEquals(PlayKeyAction.SetMode(InputMode.Digit), digits(PlayKey.Z))
        assertEquals(PlayKeyAction.SetMode(InputMode.Corner), digits(PlayKey.X))
        assertEquals(PlayKeyAction.SetMode(InputMode.Center), digits(PlayKey.C))
        assertEquals(PlayKeyAction.SetMode(InputMode.Color), digits(PlayKey.V))
        assertEquals(PlayKeyAction.CycleMode, digits(PlayKey.Space))
    }

    @Test
    fun ctrlZStillUndoesAndCtrlShiftZAndCtrlYRedo() {
        assertEquals(PlayKeyAction.Undo, digits(PlayKey.Z, command = true))
        assertEquals(PlayKeyAction.Redo, digits(PlayKey.Z, command = true, shift = true))
        assertEquals(PlayKeyAction.Redo, digits(PlayKey.Y, command = true))
        assertNull(digits(PlayKey.Z, shift = true))
        assertNull(digits(PlayKey.X, command = true))
        assertNull(digits(PlayKey.Y))
    }

    @Test
    fun spaceCyclesThroughEveryModeAndBack() {
        var mode = InputMode.Digit
        val seen = mutableListOf<InputMode>()
        repeat(4) {
            mode = nextInputMode(mode)
            seen += mode
        }
        assertEquals(listOf(InputMode.Corner, InputMode.Center, InputMode.Color, InputMode.Digit), seen)
    }

    @Test
    fun shiftDigitIsACornerMarkAndCtrlDigitIsACenterMark() {
        assertEquals(PlayKeyAction.Enter(5, null), digits(PlayKey.Digit5))
        assertEquals(PlayKeyAction.Enter(3, InputMode.Corner), digits(PlayKey.Digit3, shift = true))
        assertEquals(PlayKeyAction.Enter(4, InputMode.Center), digits(PlayKey.Digit4, command = true))
        assertEquals(PlayKeyAction.Enter(4, InputMode.Center), digits(PlayKey.Digit4, command = true, shift = true))
    }

    @Test
    fun lettersRowKeepsLetterCAndUsesModeKeysForTheOtherThree() {
        assertEquals(PlayKeyAction.Enter(3, null), digits(PlayKey.C, letters = true))
        assertEquals(PlayKeyAction.Enter(3, InputMode.Corner), digits(PlayKey.C, letters = true, shift = true))
        assertEquals(PlayKeyAction.Enter(1, null), digits(PlayKey.LetterA, letters = true))
        assertEquals(PlayKeyAction.Enter(9, InputMode.Center), digits(PlayKey.LetterI, letters = true, command = true))
        assertEquals(PlayKeyAction.SetMode(InputMode.Digit), digits(PlayKey.Z, letters = true))
        assertEquals(PlayKeyAction.SetMode(InputMode.Corner), digits(PlayKey.X, letters = true))
        assertEquals(PlayKeyAction.SetMode(InputMode.Color), digits(PlayKey.V, letters = true))
        assertEquals(PlayKeyAction.Undo, digits(PlayKey.Z, letters = true, command = true))
        // Digits do nothing in the Letters row, as before.
        assertNull(digits(PlayKey.Digit5, letters = true))
        // Letters do nothing outside the Letters row, as before.
        assertNull(digits(PlayKey.LetterA))
    }

    @Test
    fun clearArrowsAndUnknownKeysAreUnchanged() {
        assertEquals(PlayKeyAction.Clear, digits(PlayKey.Backspace))
        assertEquals(PlayKeyAction.Clear, digits(PlayKey.Delete))
        assertEquals(PlayKeyAction.Move(-1, 0), digits(PlayKey.Up))
        assertEquals(PlayKeyAction.Move(0, 1), digits(PlayKey.Right))
        assertNull(digits(PlayKey.Other))
    }
}
