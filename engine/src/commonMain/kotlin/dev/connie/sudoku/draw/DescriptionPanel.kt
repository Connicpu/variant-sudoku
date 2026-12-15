package dev.connie.sudoku.draw

/**
 * Whether the play-screen description is open.
 * A missing preference is collapsed, so the board starts with the height it can use.
 */
fun descriptionExpanded(stored: Boolean?): Boolean = stored == true
