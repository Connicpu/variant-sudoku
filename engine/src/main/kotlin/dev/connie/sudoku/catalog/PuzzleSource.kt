package dev.connie.sudoku.catalog

import java.io.File
import java.net.HttpURLConnection
import java.net.URI

/**
 * Turns a CLI argument into puzzle text. A path is read from disk. A SudokuPad
 * short link is downloaded from SudokuPad's public puzzle API. An f-puzzles or
 * SudokuPad link that already contains the puzzle is returned unchanged so the
 * importer can decode it offline. Anything else is treated as inline puzzle data.
 */
object PuzzleSource {
    private val sudokuPadHosts = setOf(
        "sudokupad.app",
        "www.sudokupad.app",
        "beta.sudokupad.app",
        "sudokupad.svencodes.com",
    )

    fun resolve(spec: String, fetch: (String) -> String = ::httpGet): String {
        val trimmed = spec.trim()
        if (trimmed == "-") return System.`in`.bufferedReader().use { it.readText() }
        if (!trimmed.contains('\n') && !trimmed.contains('\r')) {
            val file = File(trimmed)
            if (file.isFile) return file.readText()
        }
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            val shortId = sudokuPadShortId(trimmed)
            if (shortId != null) return fetchSudokuPad(shortId, fetch)
            if (embedsPuzzle(trimmed)) return trimmed
            return fetch(trimmed)
        }
        return trimmed
    }

    /** The id in `https://sudokupad.app/<id>`, or null when the link already carries puzzle data. */
    fun sudokuPadShortId(url: String): String? {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return null
        }
        val host = uri.host?.lowercase() ?: return null
        if (host !in sudokuPadHosts) return null
        if (!uri.rawQuery.isNullOrBlank()) return null
        val path = uri.path.trim('/')
        if (path.isEmpty() || path.contains('/') || path.contains('.')) return null
        return path
    }

    fun fetchSudokuPad(id: String, fetch: (String) -> String = ::httpGet): String {
        val errors = mutableListOf<String>()
        for (base in listOf("https://sudokupad.app", "https://beta.sudokupad.app")) {
            val url = "$base/api/puzzle/$id"
            try {
                val body = fetch(url).trim()
                if (body.isNotEmpty()) return body
                errors += "$url was empty"
            } catch (error: Exception) {
                errors += error.message ?: url
            }
        }
        error("Could not download SudokuPad puzzle '$id'. ${errors.joinToString("; ")}")
    }

    fun httpGet(url: String): String {
        val connection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "text/plain, application/json, */*")
            setRequestProperty("User-Agent", "variant-sudoku-catalog")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("HTTP $code from $url")
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun embedsPuzzle(url: String): Boolean {
        return url.contains("load=") ||
            url.contains("puzzleid=") ||
            url.contains("/fpuzzles/") ||
            url.contains("/puzzle/") ||
            url.contains("/scl/")
    }
}
