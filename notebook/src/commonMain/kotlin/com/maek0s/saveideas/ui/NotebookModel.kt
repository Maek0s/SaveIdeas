package com.maek0s.saveideas.ui

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.InvalidName
import com.maek0s.saveideas.domain.ReminderPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class NotebookState(
    val busy: Boolean = false,
    val error: String? = null,
)

internal class NotebookModel(private val notebook: IdeaNotebook) {
    private val mutableState = MutableStateFlow(NotebookState())
    val state = mutableState.asStateFlow()

    suspend fun load(): Boolean =
        run("No se pudo abrir el cuaderno. Vuelve a intentarlo.") { notebook.load() } != null

    /** The idea as it was stored, or null when it could not be saved. */
    suspend fun save(draft: IdeaDraft, id: String?): Idea? =
        run("No se pudieron guardar los cambios. Vuelve a intentarlo.") {
            val ideas = notebook.save(draft, id)
            // New ideas are added at the end.
            if (id == null) ideas.last() else ideas.first { it.id == id }
        }

    suspend fun toggleFavorite(id: String): Boolean =
        run("No se pudo actualizar la idea. Vuelve a intentarlo.") { notebook.toggleFavorite(id) } != null

    suspend fun delete(id: String): Boolean =
        run("No se pudo eliminar la idea. Vuelve a intentarlo.") { notebook.delete(id) } != null

    suspend fun complete(id: String): Boolean =
        run("No se pudo completar la idea. Vuelve a intentarlo.") { notebook.complete(id) } != null

    suspend fun reopen(id: String): Boolean =
        run("No se pudo recuperar la idea. Vuelve a intentarlo.") { notebook.reopen(id) } != null

    suspend fun createCategory(name: String): IdeaCategory? =
        run("No se pudo crear la categoría. Vuelve a intentarlo.") { notebook.createCategory(name) }

    suspend fun renameCategory(id: String, name: String): Boolean =
        run("No se pudo renombrar la categoría. Vuelve a intentarlo.") { notebook.renameCategory(id, name) } != null

    suspend fun deleteCategory(id: String): Boolean =
        run("No se pudo eliminar la categoría. Vuelve a intentarlo.") { notebook.deleteCategory(id) } != null

    suspend fun createProject(name: String): IdeaProject? =
        run("No se pudo crear el proyecto. Vuelve a intentarlo.") { notebook.createProject(name) }

    suspend fun renameProject(id: String, name: String): Boolean =
        run("No se pudo renombrar el proyecto. Vuelve a intentarlo.") { notebook.renameProject(id, name) } != null

    suspend fun deleteProject(id: String): Boolean =
        run("No se pudo eliminar el proyecto. Vuelve a intentarlo.") { notebook.deleteProject(id) } != null

    suspend fun setDefaultReminder(preset: ReminderPreset): Boolean =
        run("No se pudo guardar el plazo por defecto. Vuelve a intentarlo.") { notebook.setDefaultReminder(preset) } != null

    fun clearError() = mutableState.update { it.copy(error = null) }

    private suspend fun <T : Any> run(error: String, action: suspend () -> T): T? {
        val previous = mutableState.value
        if (previous.busy || !mutableState.compareAndSet(previous, previous.copy(busy = true, error = null))) {
            return null
        }
        return try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val message = if (failure is InvalidName) failure.message ?: error else error
            mutableState.update { it.copy(error = message) }
            null
        } finally {
            mutableState.update { it.copy(busy = false) }
        }
    }
}
