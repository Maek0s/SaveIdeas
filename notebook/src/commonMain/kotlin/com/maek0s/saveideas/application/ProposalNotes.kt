package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.ManualCheck

private const val CHECK_LIMIT = 20
private const val TEXT_LIMIT = 300
private const val ANSWER_LIMIT = 2_000
private val HEADING = Regex("""^#{1,6}\s+(.+?)\s*:?\s*#*$""")
private val ITEM = Regex("""^[-*+]\s+(?:\[([ xX])]\s+)?(.+)$""")
/** What ends a part besides another heading: a rule or a mark such as the one of the idea. */
private val END = Regex("""^(-{3,}|\*{3,}|_{3,}|\[[a-z]+:.*])$""")

/** What the description of a proposal tells the user; [attention] is null when nothing is asked, and may be empty. */
data class ProposalNotes(
    val attention: String? = null,
    val checks: List<ManualCheck> = emptyList(),
    /** What was answered to the user; null when there is nothing. */
    val answer: String? = null,
)

/** Reads the parts "Necesita al propietario", "Probar a mano" and "Respuesta de Claude" of a description. */
fun proposalNotes(description: String): ProposalNotes {
    val parts = mutableMapOf<String, MutableList<String>>()
    var part: MutableList<String>? = null
    for (line in description.lineSequence().map(String::trim)) {
        val heading = HEADING.matchEntire(line)?.groupValues?.get(1)?.lowercase()
        when {
            heading != null -> part = parts.getOrPut(heading) { mutableListOf() }
            END.matches(line) -> part = null
            line.isNotEmpty() -> part?.add(line)
        }
    }
    val checks = parts["probar a mano"].orEmpty().mapNotNull { line ->
        ITEM.matchEntire(line)?.let { ManualCheck(it.groupValues[2].plain(), done = it.groupValues[1].isNotBlank()) }
    }
    return ProposalNotes(
        attention = parts["necesita al propietario"]
            ?.joinToString(" ") { ITEM.matchEntire(it)?.groupValues?.get(2) ?: it }?.plain(),
        checks = checks.filter { it.text.isNotEmpty() }.distinctBy(ManualCheck::text).take(CHECK_LIMIT),
        answer = parts["respuesta de claude"]?.joinToString("\n")?.plain(ANSWER_LIMIT)?.ifEmpty { null },
    )
}

/** Without the marks of code and bold text, which the app does not draw. */
private fun String.plain(limit: Int = TEXT_LIMIT): String {
    val text = replace("`", "").replace("**", "").trim()
    return if (text.length <= limit) text else text.take(limit - 1).trimEnd() + "…"
}
