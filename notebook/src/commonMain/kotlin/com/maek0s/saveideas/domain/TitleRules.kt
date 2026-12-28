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

/** Another idea, not [exceptId], that already has [title]. */
internal fun ideaWithTitle(title: String, ideas: List<Idea>, exceptId: String?): Idea? {
    val key = titleKey(title)
    if (key.isEmpty()) return null
    return ideas.firstOrNull { it.id != exceptId && titleKey(it.title) == key }
}

/** [title] with the first number that no other idea has, to offer it as a replacement. */
internal fun freeTitle(title: String, ideas: List<Idea>, exceptId: String?): String =
    generateSequence(2) { it + 1 }
        .map { number ->
            val suffix = " ($number)"
            title.trim().take(TITLE_LIMIT - suffix.length).trimEnd() + suffix
        }
        .first { ideaWithTitle(it, ideas, exceptId) == null }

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
