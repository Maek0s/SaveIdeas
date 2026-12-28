package com.maek0s.saveideas.domain

internal const val TITLE_LIMIT = 140

private val SPACES = Regex("""\s+""")

/** Words that appear in too many names to say which project or category a title is about. */
private val COMMON_WORDS = setOf(
    "de", "del", "la", "las", "el", "los", "un", "una", "en", "para", "por", "con", "sin", "mis",
    "app", "web", "proyecto", "idea", "ideas", "nueva", "nuevo",
)

/** What makes two titles the same one: case, accents and extra spaces do not count. */
internal fun titleKey(title: String): String = title.trim().replace(SPACES, " ").searchKey()

/** "Mejoras 2#" is the second of the series "Mejoras". "Mejoras #2", as it was written before, still counts. */
private val NUMBERED = Regex("""(.*\S)\s+(?:(\d{1,6})#|#(\d{1,6}))""")

private class SeriesTitle(val base: String, val number: Int?, val oldForm: Boolean = false)

private fun seriesTitle(title: String): SeriesTitle {
    val numbered = NUMBERED.matchEntire(title.trim()) ?: return SeriesTitle(title.trim(), null)
    val (base, number, old) = numbered.destructured
    return SeriesTitle(base, number.ifEmpty { old }.toInt(), oldForm = old.isNotEmpty())
}

/** "Mejoras" for "Mejoras 2#". */
internal fun titleWithoutNumber(title: String): String = seriesTitle(title).base

private fun numbered(base: String, number: Int): String {
    val suffix = " $number#"
    return base.take(TITLE_LIMIT - suffix.length).trimEnd() + suffix
}

/**
 * The ideas after storing the one with [id], numbered if its title was taken: the others of the series that had no
 * number get one, by age, and it goes last. A number is never changed, though one in the old form is rewritten. Unless it was [retitled], the idea only gets
 * a number if another one has its same title.
 */
internal fun withNumberedTitles(ideas: List<Idea>, id: String, retitled: Boolean): List<Idea> {
    val saved = ideas.first { it.id == id }
    val written = seriesTitle(saved.title)
    val series = ideas.filter { it.id != id && titleKey(seriesTitle(it.title).base) == titleKey(written.base) }
        .sortedBy(Idea::createdAt)
    val taken = series.any {
        titleKey(it.title) == titleKey(saved.title) || written.number != null && seriesTitle(it.title).number == written.number
    }
    val continued = retitled && written.number == null && series.any { seriesTitle(it.title).number != null }
    if (!taken && !continued) return ideas

    val base = seriesTitle(series.first().title).base
    val used = series.mapNotNullTo(mutableSetOf()) { seriesTitle(it.title).number }
    val last = retitled || written.number != null
    val plain = series.filter { seriesTitle(it.title).number == null } + if (last) emptyList() else listOf(saved)
    val titles = plain.sortedBy(Idea::createdAt).associateTo(mutableMapOf()) { idea ->
        val number = generateSequence(1) { it + 1 }.first(used::add)
        idea.id to numbered(base, number)
    }
    for (idea in series) {
        val old = seriesTitle(idea.title)
        if (old.oldForm) titles[idea.id] = numbered(base, checkNotNull(old.number))
    }
    if (last) titles[id] = numbered(base, used.max() + 1)
    return ideas.map { idea -> titles[idea.id]?.let { idea.copy(title = it) } ?: idea }
}

/** The title that an idea would get if it were stored with [title], or null if it would keep that one. */
internal fun numberedTitle(title: String, ideas: List<Idea>, exceptId: String?): String? {
    if (title.isBlank()) return null
    val draft = Idea("", title, "", favorite = false, createdAt = Long.MAX_VALUE, updatedAt = 0)
    val stored = withNumberedTitles(ideas.filter { it.id != exceptId } + draft, draft.id, retitled = true).last().title
    return stored.takeIf { it != title }
}

/** "Mejora" and "Mejoras" are the same word here. */
private fun stem(word: String): String = if (word.length > 3) word.removeSuffix("s") else word

private fun telling(name: String): List<String> = words(name).filter { it.length >= 3 && it !in COMMON_WORDS }.map(::stem)

private fun sharesWord(title: String, name: String): Boolean {
    val written = words(title).mapTo(mutableSetOf(), ::stem)
    return telling(name).any(written::contains)
}

/**
 * The project that [title] is about: the one it names or, else, the only one that shares a word with it. Null when
 * there is none or there are several.
 */
internal fun projectFromTitle(title: String, projects: List<IdeaProject>): IdeaProject? =
    mentionedProject(title, projects) ?: projects.filter { sharesWord(title, it.name) }.singleOrNull()

/** The categories that share a word with [title]. */
internal fun categoriesFromTitle(title: String, categories: List<IdeaCategory>): List<IdeaCategory> =
    categories.filter { sharesWord(title, it.name) }
