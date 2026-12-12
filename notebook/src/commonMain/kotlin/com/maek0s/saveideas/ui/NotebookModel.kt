package com.maek0s.saveideas.ui

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class NotebookState(
    val ideas: List<Idea>? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

internal class NotebookModel(private val notebook: IdeaNotebook) {
    private val mutableState = MutableStateFlow(NotebookState())
    val state = mutableState.asStateFlow()

    suspend fun load(): Boolean =
        run("No se pudo abrir el cuaderno. Vuelve a intentarlo.") { notebook.list() }

    suspend fun save(draft: IdeaDraft, id: String?): Boolean =
        run("No se pudieron guardar los cambios. Vuelve a intentarlo.") { notebook.save(draft, id) }

    suspend fun toggleFavorite(id: String): Boolean =
        run("No se pudo actualizar la idea. Vuelve a intentarlo.") { notebook.toggleFavorite(id) }

    suspend fun delete(id: String): Boolean =
        run("No se pudo eliminar la idea. Vuelve a intentarlo.") { notebook.delete(id) }

    fun clearError() = mutableState.update { it.copy(error = null) }

    private suspend fun run(error: String, action: suspend () -> List<Idea>): Boolean {
        val previous = mutableState.value
        if (previous.busy || !mutableState.compareAndSet(previous, previous.copy(busy = true, error = null))) {
            return false
        }
        return try {
            val ideas = action()
            mutableState.update { it.copy(ideas = ideas) }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutableState.update { it.copy(error = error) }
            false
        } finally {
            mutableState.update { it.copy(busy = false) }
        }
    }
}
