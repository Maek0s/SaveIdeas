package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.maek0s.saveideas.domain.CATEGORY_NAME_LIMIT
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.PROJECT_NAME_LIMIT
import com.maek0s.saveideas.domain.ProjectColor
import com.maek0s.saveideas.domain.ProjectIcon
import com.maek0s.saveideas.domain.ProjectStyle
import com.maek0s.saveideas.domain.SECTION_TITLE_LIMIT
import kotlinx.coroutines.launch

private enum class NameAction { Create, Rename, Delete }

/** With an [ink], its icon goes before its name. */
internal data class NamedEntry(val id: String, val name: String, val style: ProjectStyle = ProjectStyle(), val ink: Ink? = null)

/** Texts and operations that make a [NameManager] manage categories, projects or section titles. */
private class NameManagerSpec(
    val manageTitle: String,
    val createTitle: String,
    val renameTitle: String,
    val deleteTitle: String,
    val empty: String,
    val fieldLabel: String,
    val placeholder: String,
    val saveLabel: String,
    val deleteLabel: String,
    val deleteNotice: String,
    val noun: String,
    val limit: Int,
    val create: suspend (String, ProjectStyle) -> Boolean,
    val edit: suspend (String, String, ProjectStyle) -> Boolean,
    val delete: suspend (String) -> Boolean,
    /** Whether the icon and the color can be chosen. */
    val styled: Boolean = false,
)

@Composable
internal fun CategoryManager(
    categories: List<IdeaCategory>,
    model: NotebookModel,
    state: NotebookState,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
    overlay: Boolean = false,
) {
    val spec = remember(model) {
        NameManagerSpec(
            manageTitle = "Administrar categorías",
            createTitle = "Crear categoría",
            renameTitle = "Editar categoría",
            deleteTitle = "¿Eliminar esta categoría?",
            empty = "Aún no hay categorías.",
            fieldLabel = "Nombre de la categoría",
            placeholder = "Ej. Diseño",
            saveLabel = "Guardar categoría",
            deleteLabel = "Eliminar categoría",
            deleteNotice = "Se quitará esta categoría de las ideas asociadas.",
            noun = "categoría",
            limit = CATEGORY_NAME_LIMIT,
            create = { name, _ -> model.createCategory(name) != null },
            edit = { id, name, _ -> model.renameCategory(id, name) },
            delete = model::deleteCategory,
        )
    }
    NameManager(spec, categories.map { NamedEntry(it.id, it.name) }, state, model, onClose, handleBack, overlay)
}

@Composable
internal fun ProjectManager(
    projects: List<IdeaProject>,
    model: NotebookModel,
    state: NotebookState,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
    overlay: Boolean = false,
    startCreating: Boolean = false,
    suggestedName: String = "",
    onCreated: (IdeaProject) -> Unit = {},
) {
    val created by rememberUpdatedState(onCreated)
    val spec = remember(model) {
        NameManagerSpec(
            manageTitle = "Administrar proyectos",
            createTitle = "Crear proyecto",
            renameTitle = "Editar proyecto",
            deleteTitle = "¿Eliminar este proyecto?",
            empty = "Aún no hay proyectos.",
            fieldLabel = "Nombre del proyecto",
            placeholder = "Ej. App de recetas",
            saveLabel = "Guardar proyecto",
            deleteLabel = "Eliminar proyecto",
            deleteNotice = "Sus ideas no se borran: quedarán sin proyecto.",
            noun = "proyecto",
            limit = PROJECT_NAME_LIMIT,
            create = { name, style -> model.createProject(name, style)?.also { created(it) } != null },
            edit = model::editProject,
            delete = model::deleteProject,
            styled = true,
        )
    }
    val inks = projectInks(projects, notebookColors)
    NameManager(
        spec, projects.map { NamedEntry(it.id, it.name, it.style, inks[it.id]) }, state, model, onClose, handleBack, overlay,
        initialAction = if (startCreating) NameAction.Create else null,
        closeAfterCreate = startCreating,
        initialName = suggestedName,
    )
}

/** The section titles that the editor offers; there are none until the user adds them. */
@Composable
internal fun SectionTitleManager(
    titles: List<String>,
    model: NotebookModel,
    state: NotebookState,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
) {
    val spec = remember(model) {
        NameManagerSpec(
            manageTitle = "Secciones sugeridas",
            createTitle = "Añadir sección",
            renameTitle = "Editar sección",
            deleteTitle = "¿Quitar esta sugerencia?",
            empty = "Añade los títulos que repitas y los tendrás a un toque al dividir una idea en secciones.",
            fieldLabel = "Título de la sección",
            placeholder = "Ej. Concepto",
            saveLabel = "Guardar sección",
            deleteLabel = "Quitar sugerencia",
            deleteNotice = "Las ideas que ya usan esta sección no cambian.",
            noun = "sección",
            limit = SECTION_TITLE_LIMIT,
            create = { title, _ -> model.addSectionTitle(title) },
            edit = { title, name, _ -> model.renameSectionTitle(title, name) },
            delete = model::removeSectionTitle,
        )
    }
    // The title is unique, so it identifies its row.
    NameManager(spec, titles.map { NamedEntry(it, it) }, state, model, onClose, handleBack, overlay = false)
}

@Composable
private fun NameManager(
    spec: NameManagerSpec,
    entries: List<NamedEntry>,
    state: NotebookState,
    model: NotebookModel,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
    overlay: Boolean,
    initialAction: NameAction? = null,
    closeAfterCreate: Boolean = false,
    initialName: String = "",
) {
    val colors = notebookColors
    val scope = rememberCoroutineScope()
    var action by rememberSaveable { mutableStateOf(initialAction) }
    var targetId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftName by rememberSaveable { mutableStateOf(initialName) }
    var draftIcon by rememberSaveable { mutableStateOf<ProjectIcon?>(null) }
    var draftColor by rememberSaveable { mutableStateOf<ProjectColor?>(null) }
    val target = entries.find { it.id == targetId }
    val title = when (action) {
        NameAction.Create -> spec.createTitle
        NameAction.Rename -> spec.renameTitle
        NameAction.Delete -> spec.deleteTitle
        null -> spec.manageTitle
    }

    fun resetAction() {
        model.clearError()
        action = null
        targetId = null
        draftName = ""
        draftIcon = null
        draftColor = null
    }

    // Opened straight into "create" (e.g. from the editor): leaving the form closes the manager.
    val goBack = {
        if (!state.busy) {
            if (action == null || (closeAfterCreate && action == NameAction.Create)) {
                model.clearError()
                onClose()
            } else {
                resetAction()
            }
        }
    }
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (action) {
                null -> {
                    NotebookButton(spec.createTitle, {
                        resetAction()
                        action = NameAction.Create
                    }, enabled = !state.busy, icon = Glyph.Plus)
                    if (entries.isEmpty()) {
                        NotebookText(spec.empty, color = colors.secondary)
                    } else {
                        Column {
                            NotebookDivider()
                            for (entry in entries) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    entry.ink?.let {
                                        Mark(entry.style.icon?.glyph ?: Glyph.Folder, it.text, Modifier.padding(end = 6.dp).size(20.dp))
                                    }
                                    NotebookText(entry.name, Modifier.weight(1f))
                                    IconAction(Glyph.Edit, "Editar ${spec.noun}: ${entry.name}", {
                                        model.clearError()
                                        targetId = entry.id
                                        draftName = entry.name
                                        draftIcon = entry.style.icon
                                        draftColor = entry.style.color
                                        action = NameAction.Rename
                                    }, enabled = !state.busy)
                                    IconAction(Glyph.Trash, "Eliminar ${spec.noun}: ${entry.name}", {
                                        model.clearError()
                                        targetId = entry.id
                                        action = NameAction.Delete
                                    }, enabled = !state.busy)
                                }
                                NotebookDivider()
                            }
                        }
                    }
                }
                NameAction.Create, NameAction.Rename -> {
                    val focus = remember { FocusRequester() }
                    NotebookField(
                        value = draftName,
                        onValueChange = { name ->
                            if (name.length <= spec.limit) {
                                draftName = name
                                model.clearError()
                            }
                        },
                        label = spec.fieldLabel,
                        placeholder = spec.placeholder,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        issue = state.error,
                        readOnly = state.busy,
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    if (spec.styled) {
                        ProjectStylePicker(ProjectStyle(draftIcon, draftColor), !state.busy) {
                            draftIcon = it.icon
                            draftColor = it.color
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotebookButton(spec.saveLabel, {
                            scope.launch {
                                val creating = action == NameAction.Create
                                val style = ProjectStyle(draftIcon, draftColor)
                                val saved = if (creating) {
                                    spec.create(draftName, style)
                                } else {
                                    target?.let { spec.edit(it.id, draftName, style) } == true
                                }
                                when {
                                    !saved -> Unit
                                    creating && closeAfterCreate -> onClose()
                                    else -> resetAction()
                                }
                            }
                        }, enabled = !state.busy && (action == NameAction.Create || target != null))
                        NotebookButton("Cancelar", goBack, enabled = !state.busy, style = ActionStyle.Secondary)
                    }
                }
                NameAction.Delete -> {
                    if (target != null) {
                        NotebookText(target.name, role = TextRole.Card)
                    }
                    NotebookText(spec.deleteNotice, color = colors.secondary)
                    state.error?.let {
                        NotebookText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.danger)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotebookButton("Cancelar", goBack, enabled = !state.busy, style = ActionStyle.Secondary)
                        NotebookButton(spec.deleteLabel, {
                            if (target != null) {
                                scope.launch { if (spec.delete(target.id)) resetAction() }
                            }
                        }, enabled = !state.busy && target != null, style = ActionStyle.Destructive, icon = Glyph.Trash)
                    }
                }
            }
        }
    }

    val scroll = key(action) { rememberScrollState() }
    if (overlay) {
        val shape = RoundedCornerShape(20.dp)
        Dialog(onDismissRequest = goBack, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
            Column(
                Modifier.padding(12.dp).widthIn(max = 590.dp).fillMaxWidth().imePadding()
                    .clip(shape).background(colors.panel).border(1.dp, colors.line, shape).verticalScroll(scroll),
            ) {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(Glyph.Back, "Volver", goBack, enabled = !state.busy)
                    NotebookText(title, Modifier.semantics { heading() }, role = TextRole.Brand)
                }
                NotebookDivider()
                body()
            }
        }
    } else {
        handleBack(true, goBack)
        NotebookScreen(title, goBack, backEnabled = !state.busy) {
            Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 700.dp).fillMaxWidth().verticalScroll(scroll)) { body() }
            }
        }
    }
}
