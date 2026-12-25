package com.maek0s.saveideas.application

import kotlinx.coroutines.flow.StateFlow

/** Longest text, as written by [asText], that can be handed over. */
const val CONNECTOR_TEXT_LIMIT = 65_536

data class IdeaForConnector(
    val id: String,
    val title: String,
    val details: String,
    val categoryNames: List<String>,
    val projectName: String? = null,
)

/** The text that Claude receives. */
fun IdeaForConnector.asText(): String = buildString {
    appendLine("ID: $id")
    appendLine("Título: $title")
    appendLine("Proyecto: ${projectName ?: "Sin proyecto"}")
    appendLine("Categorías: ${categoryNames.joinToString().ifEmpty { "Ninguna" }}")
    appendLine()
    appendLine("Detalles:")
    append(details)
}

/** Boundary for the handoff of an idea to development, triggered from the notebook. */
fun interface IdeaConnector {
    /** Hands the idea over once, without retrying, and returns the address of the new conversation. */
    suspend fun send(idea: IdeaForConnector): String
}

/** Why an idea did not end up sent with its link saved; the message is shown as is. */
enum class SendFailure(val message: String) {
    Offline("No hay conexión. La idea está guardada; envíala cuando vuelvas a tener internet."),
    Unrecognized("Claude no reconoce la conexión. Revisa la dirección y la clave."),
    Rejected("Claude no ha aceptado el envío. Comprueba que la tarea no esté en pausa."),
    Forbidden("Tu cuenta de Claude no tiene acceso a esta función."),
    LimitReached("Has llegado al límite de envíos. Prueba más tarde."),
    Unavailable("Claude no está disponible ahora. Prueba dentro de unos minutos."),
    Unknown("No sabemos si Claude recibió la idea. Compruébalo en Claude antes de enviarla de nuevo."),
    TooLong("La idea es demasiado larga para enviarla. El máximo son 65.536 caracteres."),
    NotSaved("No se pudo guardar la idea, así que no se ha enviado. Vuelve a intentarlo."),
    LinkNotSaved("Claude recibió la idea, pero no se pudo guardar el enlace. Búscala en Claude antes de enviarla de nuevo."),
}

/** Thrown by an [IdeaConnector] when it knows why the idea was not handed over. */
class SendRejected(val failure: SendFailure) : Exception(failure.message)

/** The message is shown as is. */
class InvalidConnection(message: String) : IllegalArgumentException(message)

/** The stored connection that an [IdeaConnector] uses. */
interface ConnectorSettings {
    /** Saved address, or null when there is no connection. */
    val address: StateFlow<String?>

    /** A blank [key] keeps the saved one. Throws [InvalidConnection]. */
    suspend fun save(address: String, key: String)

    suspend fun clear()
}
