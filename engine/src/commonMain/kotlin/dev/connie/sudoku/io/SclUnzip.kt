package dev.connie.sudoku.io

/**
 * Expands SudokuPad's compact puzzle text into JSON.
 *
 * The text is the lz-string payload after the `scl` prefix (or the raw body the
 * puzzle API sometimes returns). Keys are unquoted, holes in arrays are empty
 * cells, `t`/`f` are booleans, and `#` colours are shortened. This is the inverse
 * of SudokuPad's puzzle zipper, not a general JavaScript parser.
 */
object SclUnzip {
    private val shortToLong = mapOf(
        "c" to "color",
        "ca" to "cages",
        "ct" to "center",
        "c1" to "borderColor",
        "c2" to "backgroundColor",
        "ce" to "cells",
        "cs" to "cellSize",
        "a" to "arrows",
        "o" to "overlays",
        "u" to "underlays",
        "w" to "width",
        "h" to "height",
        "v" to "value",
        "vd" to "videos",
        "l" to "lines",
        "r" to "rounded",
        "re" to "regions",
        "fs" to "fontSize",
        "th" to "thickness",
        "hl" to "headLength",
        "wp" to "wayPoints",
        "t" to "title",
        "te" to "text",
        "d" to "duration",
        "d2" to "d",
    )

    fun tryUnzip(zipped: String): String? = runCatching { unzip(zipped) }.getOrNull()

    fun unzip(zipped: String): String {
        var text = unzipQuotes(zipped.trim())
        val extracted = extractStrings(text)
        text = extracted.body
        text = text.replace(Regex("""([,{\[])([A-Za-z0-9]+):"""), "$1\"$2\":")
        text = text.replace("[]", "\u0000EMPTY\u0000")
        text = text.replace(Regex("""([,{\[])(?=[,}\]])"""), "$1_")
        text = text.replace("{_}", "{}")
        text = text.replace(Regex("""([,{\[])_"""), "$1{}")
        text = text.replace("\u0000EMPTY\u0000", "[]")
        text = text.replace(Regex(""":f([,}\]])"""), ":false$1")
        text = text.replace(Regex(""":t([,}\]])"""), ":true$1")
        text = text.replace(Regex(""":#0([,}\]])"""), ":\"#000000\"$1")
        text = text.replace(Regex(""":#F([,}\]])"""), ":\"#FFFFFF\"$1")
        text = text.replace(Regex(""":([0-9a-fA-F]{6})([,}\]])"""), ":\"#$1\"$2")
        text = injectStrings(text, extracted.strings)
        val element = PuzzleJson.json.parseToJsonElement(text)
        return PuzzleJson.json.encodeToString(
            kotlinx.serialization.json.JsonElement.serializer(),
            remap(element),
        )
    }

    private fun unzipQuotes(value: String): String {
        if ('"' in value) return value
        return value.replace("\\'", "\u2019").replace('\'', '"').replace('\u2019', '\'')
    }

    private data class Extracted(val body: String, val strings: List<String>)

    private fun extractStrings(value: String): Extracted {
        val strings = mutableListOf<String>()
        val body = StringBuilder()
        var index = 0
        while (index < value.length) {
            if (value[index] != '"') {
                body.append(value[index])
                index++
                continue
            }
            val start = index
            index++
            while (index < value.length) {
                val ch = value[index]
                if (ch == '\\' && index + 1 < value.length) {
                    index += 2
                    continue
                }
                index++
                if (ch == '"') break
            }
            val token = strings.size
            strings += value.substring(start, index)
            body.append("\"__{S").append(token).append("}__\"")
        }
        return Extracted(body.toString(), strings)
    }

    private fun injectStrings(value: String, strings: List<String>): String {
        val pattern = Regex("""\"__\{S(\d+)}__\"""")
        return pattern.replace(value) { match ->
            strings[match.groupValues[1].toInt()]
        }
    }

    private fun remap(element: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement {
        return when (element) {
            is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(element.map { remap(it) })
            is kotlinx.serialization.json.JsonObject -> {
                val mapped = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
                for ((key, value) in element) {
                    val long = shortToLong[key]
                    val name = if (long != null && long !in element) long else key
                    mapped[name] = remap(value)
                }
                kotlinx.serialization.json.JsonObject(mapped)
            }
            is kotlinx.serialization.json.JsonPrimitive -> {
                val content = element.content
                if (element.isString && content.matches(Regex("[0-9a-fA-F]{6}"))) {
                    kotlinx.serialization.json.JsonPrimitive("#$content")
                } else {
                    element
                }
            }
        }
    }
}
