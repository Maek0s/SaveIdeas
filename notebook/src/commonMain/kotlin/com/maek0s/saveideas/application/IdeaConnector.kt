package com.maek0s.saveideas.application

data class IdeaForConnector(
    val id: String,
    val title: String,
    val details: String,
    val categoryNames: List<String>,
    val projectName: String? = null,
)

/** Boundary for a future handoff triggered from the notebook. */
fun interface IdeaConnector {
    suspend fun send(idea: IdeaForConnector)
}
