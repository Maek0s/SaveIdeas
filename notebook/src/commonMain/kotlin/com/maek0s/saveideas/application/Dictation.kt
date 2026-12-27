package com.maek0s.saveideas.application

import kotlinx.coroutines.flow.StateFlow

/** Why nothing, or not everything, was heard; the message is shown as is. */
enum class DictationProblem(val message: String) {
    NotAllowed("SaveIdeas no puede usar el micrófono. Permítelo en los ajustes de Android."),
    NothingHeard("No se ha oído nada. Prueba otra vez."),
    Offline("El reconocimiento de voz se ha quedado sin conexión. Lo que se haya oído se conserva."),
    Language("El móvil no tiene el reconocimiento de voz en tu idioma. Descárgalo en los ajustes de Android."),
    Failed("El reconocimiento de voz ha fallado. Lo que se haya oído se conserva."),
}

/** [text] is what has been heard since the last start, also once it no longer listens. */
data class DictationState(
    val listening: Boolean = false,
    val text: String = "",
    val problem: DictationProblem? = null,
)

/** Turns speech into text until it is told to stop; pauses do not end it. */
interface Dictation {
    val state: StateFlow<DictationState>

    /** Forgets the previous text. [hints] are names that are likely to be said. */
    fun start(hints: List<String> = emptyList())

    /** Keeps what was heard, which may still change until it stops listening. */
    fun stop()

    /** Throws away what was heard. */
    fun cancel()
}

/** What has been heard: the finished parts and the one that may still change. */
data class Transcript(private val finished: String = "", private val current: String = "") {
    val text: String get() = joined(finished, current)

    /** The recognizer repeats the whole part every time it understands more of it. */
    fun hearing(part: String): Transcript = copy(current = part.trim())

    /** Ends the current part; without a [part] it keeps what was understood so far. */
    fun finish(part: String? = null): Transcript = Transcript(joined(finished, part?.trim()?.ifEmpty { null } ?: current))

    private fun joined(first: String, second: String) = listOf(first, second).filter(String::isNotEmpty).joinToString(" ")
}
