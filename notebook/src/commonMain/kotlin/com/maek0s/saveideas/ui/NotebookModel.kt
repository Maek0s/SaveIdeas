package com.maek0s.saveideas.ui

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Appearance
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ProjectStyle
import com.maek0s.saveideas.domain.InvalidName
import com.maek0s.saveideas.domain.ReminderPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

internal data class NotebookState(
    val busy: Boolean = false,
    val error: String? = null,
)

internal class NotebookModel(private val notebook: IdeaNotebook) {
    private val mutableState = MutableStateFlow(NotebookState())
    val state = mutableState.asStateFlow()

    suspend fun load(): Boolean =
        run("No se pudo abrir el cuaderno. Vuelve a intentarlo.") { notebook.load() } != null

    /**
     * The idea as it was stored, or null when it could not be saved. With [opened] it may be a copy, as
     * [IdeaNotebook.save] explains.
     */
    suspend fun save(draft: IdeaDraft, id: String?, opened: Idea? = null): Idea? =
        run("No se pudieron guardar los cambios. Vuelve a intentarlo.") { notebook.save(draft, id, opened).idea }

    suspend fun toggleFavorite(id: String): Boolean =
        run("No se pudo actualizar la idea. Vuelve a intentarlo.") { notebook.toggleFavorite(id) } != null

    /**
     * [IdeaNotebook.arrange] while the idea is still being written, so nothing is blocked meanwhile. It finishes
     * even if the editor is closed at once.
     */
    suspend fun arrange(id: String, change: (Idea) -> Idea): Boolean = store { notebook.arrange(id, change) }

    /** [IdeaNotebook.setManualCheck] without blocking the list, so several can be marked in a row. */
    suspend fun setManualCheck(id: String, text: String, done: Boolean): Boolean =
        store { notebook.setManualCheck(id, text, done) }

    private suspend fun store(change: suspend () -> Unit): Boolean = withContext(NonCancellable) {
        try {
            change()
            true
        } catch (_: Exception) {
            mutableState.update { it.copy(error = "No se pudo guardar el cambio. Vuelve a intentarlo.") }
            false
        }
    }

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

    suspend fun createProject(name: String, style: ProjectStyle): IdeaProject? =
        run("No se pudo crear el proyecto. Vuelve a intentarlo.") { notebook.createProject(name, style) }

    suspend fun editProject(id: String, name: String, style: ProjectStyle): Boolean =
        run("No se pudo guardar el proyecto. Vuelve a intentarlo.") { notebook.editProject(id, name, style) } != null

    suspend fun deleteProject(id: String): Boolean =
        run("No se pudo eliminar el proyecto. Vuelve a intentarlo.") { notebook.deleteProject(id) } != null

    suspend fun setDefaultReminder(preset: ReminderPreset): Boolean =
        run("No se pudo guardar el plazo por defecto. Vuelve a intentarlo.") { notebook.setDefaultReminder(preset) } != null

    suspend fun setAppearance(appearance: Appearance): Boolean =
        run("No se pudo cambiar la apariencia. Vuelve a intentarlo.") { notebook.setAppearance(appearance) } != null

    suspend fun addSectionTitle(title: String): Boolean =
        run("No se pudo guardar la sección. Vuelve a intentarlo.") { notebook.addSectionTitle(title) } != null

    suspend fun renameSectionTitle(title: String, name: String): Boolean =
        run("No se pudo cambiar la sección. Vuelve a intentarlo.") { notebook.renameSectionTitle(title, name) } != null

    suspend fun removeSectionTitle(title: String): Boolean =
        run("No se pudo eliminar la sección. Vuelve a intentarlo.") { notebook.removeSectionTitle(title) } != null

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
