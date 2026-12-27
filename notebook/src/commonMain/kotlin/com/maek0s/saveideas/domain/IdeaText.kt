package com.maek0s.saveideas.domain

/*
 * The details of an idea are one plain text. Sections and lists are only marks inside it, so the text stays
 * readable wherever it goes and nothing changes in how it is stored:
 *
 *   ## Concepto          a section, until the next one
 *   • an item            a list item
 *   ☐ a task, ☑ done     a checkbox
 */

private const val HEADER = "##"
private const val BLANK_LINE = "\n\n"

data class IdeaSection(val title: String, val body: String)

/** The details split into the text before the first section and the sections. */
data class SectionedText(val intro: String, val sections: List<IdeaSection>) {
    /** Removes the title of the section at [index]; its text stays, at the end of what comes before it. */
    fun without(index: Int): SectionedText {
        val removed = sections[index].body
        fun join(first: String) = listOf(first, removed).filter(String::isNotEmpty).joinToString(BLANK_LINE)
        if (index == 0) return SectionedText(join(intro), sections.drop(1))
        val previous = sections[index - 1]
        val merged = previous.copy(body = join(previous.body))
        return copy(sections = sections.take(index - 1) + merged + sections.drop(index + 1))
    }
}

/** The title when the line starts a section, else null. */
private fun sectionTitle(line: String): String? = when {
    line.startsWith("$HEADER ") -> line.substring(HEADER.length + 1)
    else -> null
}

/** The exact inverse of [composeSections] for texts whose lines do not start a section themselves. */
fun parseSections(details: String): SectionedText {
    val titles = mutableListOf<String>()
    val blocks = mutableListOf(mutableListOf<String>())
    for (line in details.split('\n')) {
        val title = sectionTitle(line)
        if (title == null) {
            blocks.last().add(line)
        } else {
            titles.add(title)
            blocks.add(mutableListOf())
        }
    }
    val texts = blocks.mapIndexed { index, lines ->
        // The blank line before the next section separates them; it is not part of the text.
        val separated = index < blocks.lastIndex && lines.lastOrNull()?.isEmpty() == true
        (if (separated) lines.dropLast(1) else lines).joinToString("\n")
    }
    return SectionedText(texts.first(), titles.mapIndexed { index, title -> IdeaSection(title, texts[index + 1]) })
}

fun composeSections(text: SectionedText): String {
    val sections = text.sections.map { "$HEADER ${it.title.replace('\n', ' ')}\n${it.body}" }
    val intro = listOfNotNull(text.intro.takeIf(String::isNotEmpty))
    return (intro + sections).joinToString(BLANK_LINE)
}

/** The details without the sections where neither the title nor the text was written. */
fun withoutEmptySections(details: String): String {
    val text = parseSections(details)
    val written = text.sections.filter { it.title.isNotBlank() || it.body.isNotBlank() }
    return if (written.size == text.sections.size) details else composeSections(text.copy(sections = written))
}

/** The details in one paragraph for a short preview; sections without text are left out. */
fun previewText(details: String): String {
    val text = parseSections(details)
    val sections = text.sections.filter { it.body.isNotBlank() }
        .map { if (it.title.isBlank()) it.body else "${it.title.trim()}: ${it.body}" }
    return (listOf(text.intro) + sections).joinToString(" ").split(Regex("\\s+")).filter(String::isNotEmpty)
        .joinToString(" ")
}

enum class ListMarker(val prefix: String) {
    Bullet("• "),
    Checkbox("☐ "),
}

private const val CHECKED = "☑ "

/** A text and where its cursor goes. */
data class TextEdit(val text: String, val cursor: Int)

private fun markerOf(line: String): String? =
    listOf(ListMarker.Bullet.prefix, ListMarker.Checkbox.prefix, CHECKED).firstOrNull(line::startsWith)

private fun lineStart(text: String, position: Int): Int = text.lastIndexOf('\n', position - 1) + 1

/**
 * Marks the line of the cursor as [marker], or removes the mark it already has. A checkbox goes from empty to
 * ticked before it is removed.
 */
fun toggleMarker(text: String, cursor: Int, marker: ListMarker): TextEdit {
    val at = cursor.coerceIn(0, text.length)
    // lastIndexOf searches position 0 even from -1, so the start of the text needs its own case.
    val start = if (at == 0) 0 else lineStart(text, at)
    val current = markerOf(text.substring(start)).orEmpty()
    val next = when {
        marker == ListMarker.Checkbox && current == marker.prefix -> CHECKED
        marker == ListMarker.Checkbox && current == CHECKED -> ""
        current == marker.prefix -> ""
        else -> marker.prefix
    }
    val result = text.substring(0, start) + next + text.substring(start + current.length)
    return TextEdit(result, start + next.length + maxOf(0, at - start - current.length))
}

/**
 * What [new] becomes when it is [old] after pressing Enter in a list: the new line gets the same mark, and Enter on
 * an empty item ends the list. Null when the change is anything else. [cursor] is the one in [new].
 */
fun continueList(old: String, new: String, cursor: Int): TextEdit? {
    if (new.length != old.length + 1 || cursor < 1 || cursor > new.length || new[cursor - 1] != '\n') return null
    if (new.removeRange(cursor - 1, cursor) != old) return null
    val end = cursor - 1
    val start = if (end == 0) 0 else lineStart(new, end)
    val line = new.substring(start, end)
    val marker = markerOf(line) ?: return null
    if (line == marker && (cursor == new.length || new[cursor] == '\n')) {
        return TextEdit(new.substring(0, start) + new.substring(cursor), start)
    }
    val next = if (marker == CHECKED) ListMarker.Checkbox.prefix else marker
    return TextEdit(new.substring(0, cursor) + next + new.substring(cursor), cursor + next.length)
}
