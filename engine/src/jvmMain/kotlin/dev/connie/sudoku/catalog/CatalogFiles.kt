package dev.connie.sudoku.catalog

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import java.io.File

object CatalogFiles {
    fun read(directory: File): CatalogIndex {
        val index = File(directory, "index.json")
        if (!index.exists()) {
            return CatalogIndex(updatedAt = "", puzzles = emptyList())
        }
        return PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), index.readText())
    }

    fun writePuzzle(directory: File, puzzle: Puzzle, entry: CatalogEntry) {
        require(isCatalogId(puzzle.id)) { "Puzzle id '${puzzle.id}' cannot be a file name." }
        require(puzzle.id == entry.id) { "Catalog id ${entry.id} does not match puzzle id ${puzzle.id}." }
        val puzzles = File(directory, "puzzles")
        puzzles.mkdirs()
        File(puzzles, "${puzzle.id}.json").writeText(PuzzleJson.encode(puzzle) + "\n")
        val existing = read(directory).puzzles.filter { it.id != entry.id }
        val merged = (existing + entry).sortedBy { it.title.lowercase() }
        val newest = merged.maxOfOrNull { it.updatedAt }.orEmpty()
        val index = CatalogIndex(version = CATALOG_VERSION, updatedAt = newest, puzzles = merged)
        File(directory, "index.json").writeText(
            PuzzleJson.json.encodeToString(CatalogIndex.serializer(), index) + "\n",
        )
    }

    fun readPuzzle(directory: File, id: String): Puzzle {
        require(isCatalogId(id)) { "Unsafe catalog id '$id'." }
        val file = File(directory, "puzzles/$id.json")
        require(file.isFile) { "Catalog is missing puzzles/$id.json." }
        val puzzle = PuzzleJson.decode(file.readText())
        require(puzzle.id == id) { "puzzles/$id.json declares id '${puzzle.id}'." }
        return puzzle
    }
}
