package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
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
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ReminderPreset
import kotlinx.coroutines.launch

private enum class Confirmation { Discard, Delete }

private enum class Managing { Categories, Projects, NewProject }

@Composable
internal fun IdeaEditor(
    idea: Idea?,
    categories: List<IdeaCategory>,
    projects: List<IdeaProject>,
    model: NotebookModel,
    state: NotebookState,
    onClose: () -> Unit,
    onSave: (IdeaDraft) -> Unit,
    onDelete: (() -> Unit)?,
    focusTitleOnOpen: Boolean = false,
    initialCategoryIds: List<String> = idea?.categoryIds.orEmpty(),
    initialProjectId: String? = idea?.projectId,
    defaultReminder: ReminderPreset = ReminderPreset.OneDay,
    onReminderChosen: () -> Unit = {},
    overlay: Boolean = false,
    handleBack: NotebookBackHandler = { _, _ -> },
) {
    val (busy, error) = state
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(idea?.title.orEmpty()) }
    var details by rememberSaveable { mutableStateOf(idea?.details.orEmpty()) }
    var categoryIds by rememberSaveable { mutableStateOf(initialCategoryIds) }
    var projectId by rememberSaveable { mutableStateOf(initialProjectId) }
    var remindAt by rememberSaveable { mutableStateOf(idea?.remindAt) }
    var managing by rememberSaveable { mutableStateOf<Managing?>(null) }
    var titleFocusedOnOpen by rememberSaveable { mutableStateOf(false) }
    var titleError by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<Confirmation?>(null) }
    val titleFocus = remember { FocusRequester() }
    val editorScroll = rememberScrollState()
    val confirmationScroll = rememberScrollState()
    val colors = notebookColors
    val availableIds = remember(categories) { categories.mapTo(mutableSetOf(), IdeaCategory::id) }
    val selectedIds = categoryIds.filter(availableIds::contains)
    val projectIds = remember(projects) { projects.mapTo(mutableSetOf(), IdeaProject::id) }
    val selectedProjectId = projectId?.takeIf(projectIds::contains)

    when (managing) {
        Managing.Categories -> {
            CategoryManager(
                categories, model, state,
                onClose = { model.clearError(); managing = null },
                handleBack = handleBack, overlay = overlay,
            )
            return
        }
        Managing.Projects, Managing.NewProject -> {
            ProjectManager(
                projects, model, state,
                onClose = { model.clearError(); managing = null },
                handleBack = handleBack, overlay = overlay,
                startCreating = managing == Managing.NewProject,
                onCreated = { projectId = it.id },
            )
            return
        }
        null -> Unit
    }

    val close = {
        when {
            busy -> Unit
            confirm != null -> confirm = null
            title != idea?.title.orEmpty() || details != idea?.details.orEmpty() ||
                selectedProjectId != initialProjectId?.takeIf(projectIds::contains) || remindAt != idea?.remindAt ||
                selectedIds.toSet() != initialCategoryIds.filter(availableIds::contains).toSet() -> confirm = Confirmation.Discard
            else -> onClose()
        }
    }
    val save = {
        if (title.isBlank()) {
            titleError = true
            titleFocus.requestFocus()
        } else {
            onSave(IdeaDraft(title, details, selectedIds, selectedProjectId, remindAt))
        }
        Unit
    }
    val heading = when {
        confirm == Confirmation.Delete -> "¿Eliminar esta idea?"
        confirm == Confirmation.Discard -> "¿Descartar los cambios?"
        else -> if (idea == null) null else "Editar idea"
    }
    val scroll = if (confirm == null) editorScroll else confirmationScroll
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(if (overlay) 16.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!overlay && heading != null) {
                NotebookText(heading, Modifier.padding(bottom = 8.dp).semantics { heading() }, role = TextRole.Page)
            }
            if (confirm == null) {
                NotebookField(
                    value = title,
                    onValueChange = { if (it.length <= 140) { title = it; titleError = false } },
                    label = "Título (obligatorio)",
                    placeholder = "Título",
                    modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
                    visibleLabel = false,
                    issue = if (titleError) "Escribe un título para guardar la idea." else null,
                    readOnly = busy,
                    underlined = true,
                    textRole = if (overlay) TextRole.Section else TextRole.Page,
                )
                LaunchedEffect(focusTitleOnOpen, busy) {
                    if (focusTitleOnOpen && !busy && !titleFocusedOnOpen) {
                        titleFocusedOnOpen = titleFocus.requestFocus()
                    }
                }
                NotebookField(
                    value = details,
                    onValueChange = { details = it },
                    label = "Detalles",
                    placeholder = "Escribe tu idea…",
                    modifier = Modifier.fillMaxWidth(),
                    visibleLabel = false,
                    minLines = if (overlay) 3 else 6,
                    maxLines = 12,
                    readOnly = busy,
                    underlined = true,
                )
                ReminderSection(
                    remindAt = remindAt,
                    defaultPreset = defaultReminder,
                    busy = busy,
                    onChange = { chosen ->
                        remindAt = chosen
                        if (chosen != null) onReminderChosen()
                    },
                    onSetDefault = { preset -> scope.launch { model.setDefaultReminder(preset) } },
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        NotebookText("Proyecto", role = TextRole.Action)
                        Row {
                            NotebookButton("Nuevo proyecto", {
                                model.clearError()
                                managing = Managing.NewProject
                            }, enabled = !busy, style = ActionStyle.Quiet, icon = Glyph.Plus)
                            if (projects.isNotEmpty()) {
                                IconAction(Glyph.Folder, "Administrar proyectos", {
                                    model.clearError()
                                    managing = Managing.Projects
                                }, enabled = !busy)
                            }
                        }
                    }
                    FlowRow(
                        Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CategoryOption("Sin proyecto", selectedProjectId == null, multiple = false, enabled = !busy, fill = false) {
                            projectId = null
                        }
                        for (project in projects) {
                            CategoryOption(project.name, project.id == selectedProjectId, multiple = false, enabled = !busy, fill = false) {
                                projectId = project.id
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        NotebookText("Categorías", role = TextRole.Action)
                        NotebookButton("Administrar categorías", {
                            model.clearError()
                            managing = Managing.Categories
                        }, enabled = !busy, style = ActionStyle.Quiet, icon = Glyph.Folder)
                    }
                    if (categories.isEmpty()) {
                        NotebookText("Aún no hay categorías.", role = TextRole.Small, color = colors.secondary)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (category in categories) {
                                CategoryOption(category.name, category.id in selectedIds, multiple = true, enabled = !busy) {
                                    categoryIds = if (category.id in selectedIds) selectedIds - category.id else selectedIds + category.id
                                }
                            }
                        }
                    }
                }
                EditorError(error)
                if (onDelete != null) {
                    NotebookDivider()
                    NotebookButton(
                        "Eliminar idea", { confirm = Confirmation.Delete },
                        style = ActionStyle.Destructive, icon = Glyph.Trash, enabled = !busy,
                    )
                }
            } else {
                val deleting = confirm == Confirmation.Delete
                NotebookText(
                    if (deleting) "La idea se eliminará de este dispositivo."
                    else "Perderás los cambios que todavía no has guardado.",
                    color = colors.secondary,
                )
                EditorError(error)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NotebookButton("Volver a la idea", { confirm = null }, enabled = !busy, style = ActionStyle.Secondary)
                    NotebookButton(
                        if (!deleting) "Descartar cambios" else if (busy) "Eliminando…" else "Eliminar idea",
                        { if (deleting) onDelete?.invoke() else onClose() },
                        enabled = !busy,
                        style = ActionStyle.Destructive,
                    )
                }
            }
        }
    }
    if (overlay) {
        val shape = RoundedCornerShape(8.dp)
        Dialog(onDismissRequest = close, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
            Column(
                Modifier.padding(12.dp).widthIn(max = 590.dp).fillMaxWidth().imePadding()
                    .clip(shape).background(colors.panel).border(1.dp, colors.line, shape)
                    .verticalScroll(scroll),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (heading == null) Spacer(Modifier.weight(1f))
                    else NotebookText(heading, Modifier.weight(1f).semantics { heading() }, role = TextRole.Brand)
                    IconAction(Glyph.Close, "Cerrar editor", close, enabled = !busy)
                }
                NotebookDivider()
                body()
                if (confirm == null) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.End) {
                        NotebookButton(if (busy) "Guardando…" else "Guardar idea", save, enabled = !busy)
                    }
                }
            }
        }
    } else {
        handleBack(true, close)
        NotebookScreen(back = close, backEnabled = !busy, background = colors.panel, action = {
            if (confirm == null) {
                NotebookButton(if (busy) "Guardando…" else "Guardar", save, enabled = !busy)
            }
        }) {
            Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(scroll)) { body() }
            }
        }
    }
}

@Composable
private fun EditorError(error: String?) {
    if (error != null) {
        NotebookText(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = notebookColors.danger)
    }
}
