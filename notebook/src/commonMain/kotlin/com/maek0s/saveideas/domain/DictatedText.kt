package com.maek0s.saveideas.domain

private val SPACES = Regex("""\s+""")
private val WORD = Regex("""[\p{L}\p{N}]+""")

/** Adds what was [heard] at the end of these details. The title is always written by hand. */
fun String.withDictation(heard: String): String {
    val text = heard.trim().replace(SPACES, " ").capitalized()
    val before = trimEnd()
    return when {
        text.isEmpty() -> this
        before.isEmpty() -> text
        else -> "$before\n$text"
    }
}

/** The project named in [text], if any; the longest name when there are several. It may be heard as separate words. */
fun mentionedProject(text: String, projects: List<IdeaProject>): IdeaProject? {
    val words = words(text)
    return projects.filter { project ->
        val name = words(project.name).joinToString("")
        name.length >= 3 && words.indices.any { start -> startsWith(words, start, name) }
    }.maxByOrNull { it.name.length }
}

private fun startsWith(words: List<String>, start: Int, name: String): Boolean {
    var heard = ""
    for (index in start..words.lastIndex) {
        heard += words[index]
        if (heard.length >= name.length) break
    }
    return heard == name
}

internal fun words(text: String): List<String> =
    WORD.findAll(text.lowercase()).map { word -> word.value.map(::withoutAccent).joinToString("") }.toList()

private fun withoutAccent(letter: Char): Char = when (letter) {
    'á', 'à' -> 'a'
    'é', 'è' -> 'e'
    'í', 'ï' -> 'i'
    'ó', 'ò' -> 'o'
    'ú', 'ü' -> 'u'
    else -> letter
}

private fun String.capitalized(): String = replaceFirstChar(Char::uppercase)
