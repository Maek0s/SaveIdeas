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
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.asDraft
import kotlinx.coroutines.launch

private enum class Confirmation { Discard, Delete, Resend }

private enum class Managing { Categories, Projects, NewProject, Connection }

/**
 * Whether the editor shows something that is not in [stored]. A [completed] idea has no reminder section, so a
 * reminder left from before it was completed does not count.
 */
internal fun unsavedChanges(draft: IdeaDraft, stored: IdeaDraft, completed: Boolean): Boolean =
    draft.title != stored.title || draft.details != stored.details || draft.projectId != stored.projectId ||
        draft.categoryIds.toSet() != stored.categoryIds.toSet() ||
        !completed && (draft.remindAt != stored.remindAt || draft.unfinished != stored.unfinished)

/**
 * Editor of one idea.
 *
 * [opened] is the idea that the fields started from, as [rememberOpenedIdea] keeps it, and [stored] the same one as
 * it is now in the notebook. Both are null for a new idea, which starts with [initialCategoryIds] and
 * [initialProjectId]; only [stored] is null if the idea was deleted elsewhere. [onSave] returns the idea that the
 * editor goes on with, which must then arrive as [opened].
 *
 * [onComplete] receives the idea as stored and completes it or, if it was already completed, takes it back;
 * the editor closes when it returns true. Null hides the action.
 */
@Composable
internal fun IdeaEditor(
    opened: Idea?,
    stored: Idea?,
    categories: List<IdeaCategory>,
    projects: List<IdeaProject>,
    model: NotebookModel,
    state: NotebookState,
    onClose: () -> Unit,
    onSave: suspend (IdeaDraft) -> Idea?,
    onDelete: (() -> Unit)?,
    onComplete: (suspend (Idea) -> Boolean)? = null,
    focusTitleOnOpen: Boolean = false,
    initialCategoryIds: List<String> = emptyList(),
    initialProjectId: String? = null,
    defaultReminder: ReminderPreset = ReminderPreset.OneDay,
    onReminderChosen: () -> Unit = {},
    overlay: Boolean = false,
    handleBack: NotebookBackHandler = { _, _ -> },
    development: IdeaDevelopment? = null,
    openConversation: (String) -> Unit = {},
    sync: SyncAccess? = null,
) {
    val (busy, error) = state
    val idea = stored ?: opened
    val initial = opened?.asDraft() ?: IdeaDraft("", "", initialCategoryIds, initialProjectId)
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(initial.title) }
    var details by rememberSaveable { mutableStateOf(initial.details) }
    var categoryIds by rememberSaveable { mutableStateOf(initial.categoryIds) }
    var projectId by rememberSaveable { mutableStateOf(initial.projectId) }
    var remindAt by rememberSaveable { mutableStateOf(initial.remindAt) }
    var unfinished by rememberSaveable { mutableStateOf(initial.unfinished) }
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
    val completion = idea?.completion
    val signedIn = sync?.sync?.account?.user?.collectAsState()?.value != null
    val confirmingAccount = sync?.sync?.confirmAccount?.collectAsState()?.value == true
    val synchronizedBefore by produceState(sync != null, sync, signedIn) {
        value = sync != null && (signedIn || sync.sync.hasSynchronized())
    }
    val sending = idea != null && development != null &&
        development.deliveries.collectAsState().value[idea.id] == Delivery.Sending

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
        Managing.Connection -> if (development != null) {
            ConnectionScreen(
                development.settings, development.proposals, sync,
                onClose = { managing = null },
                handleBack = handleBack,
            )
            return
        }
        null -> Unit
    }

    fun draft() = IdeaDraft(title, details, selectedIds, selectedProjectId, remindAt, unfinished)
    /** Compares with what was opened: a change made elsewhere is not something the user wrote. */
    fun hasUnsavedChanges(): Boolean {
        val before = initial.copy(
            categoryIds = initial.categoryIds.filter(availableIds::contains),
            projectId = initial.projectId?.takeIf(projectIds::contains),
        )
        return unsavedChanges(draft(), before, completed = completion != null)
    }
    val close = {
        when {
            busy -> Unit
            confirm != null -> confirm = null
            hasUnsavedChanges() -> confirm = Confirmation.Discard
            else -> onClose()
        }
    }
    fun requireTitle(): Boolean {
        if (title.isNotBlank()) return true
        titleError = true
        titleFocus.requestFocus()
        return false
    }
    val save: () -> Unit = {
        if (requireTitle()) scope.launch { if (onSave(draft()) != null) onClose() }
    }
    /** Stores the draft and shows it as stored, so closing has nothing to discard. */
    suspend fun saveInPlace(): Idea? = onSave(draft())?.also { saved ->
        title = saved.title
        details = saved.details
        categoryIds = saved.categoryIds
        projectId = saved.projectId
        remindAt = saved.remindAt
        unfinished = saved.unfinished
    }
    fun complete(onComplete: suspend (Idea) -> Boolean) {
        if (!requireTitle()) return
        scope.launch {
            // Saving counts as an edit, so an idea without changes keeps its date. One deleted elsewhere comes back.
            val saved = if (stored == null || hasUnsavedChanges()) saveInPlace() ?: return@launch else stored
            if (onComplete(saved)) onClose()
        }
    }
    fun send(development: IdeaDevelopment, confirmed: Boolean) {
        if (!requireTitle()) return
        if (development.settings.address.value == null) {
            model.clearError()
            managing = Managing.Connection
            return
        }
        scope.launch {
            val saved = saveInPlace() ?: return@launch
            development.send(saved.id, confirmed)
        }
    }
    val heading = when {
        confirm == Confirmation.Delete -> "¿Eliminar esta idea?"
        confirm == Confirmation.Discard -> "¿Descartar los cambios?"
        confirm == Confirmation.Resend -> "¿Enviar de nuevo?"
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
                DetailsEditor(details, onChange = { details = it }, readOnly = busy, compact = overlay)
                if (completion == null) {
                    EditorCard("Estado") {
                        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CategoryOption("Preparada", !unfinished, multiple = false, enabled = !busy, fill = false) {
                                unfinished = false
                            }
                            CategoryOption("Por terminar", unfinished, multiple = false, enabled = !busy, fill = false) {
                                unfinished = true
                            }
                        }
                        if (unfinished) {
                            NotebookText(
                                "La encontrarás en el filtro «Por terminar» para acabarla o refinarla.",
                                role = TextRole.Small, color = colors.secondary,
                            )
                        }
                    }
                }
                EditorCard("Organización") {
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
                }
                if (completion == null) {
                    EditorCard {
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
                    }
                }
                if (development != null) {
                    DevelopmentSection(
                        idea, development, enabled = !busy,
                        onConnection = {
                            model.clearError()
                            managing = Managing.Connection
                        },
                        onSend = { send(development, confirmed = false) },
                        onResend = { if (requireTitle()) confirm = Confirmation.Resend },
                        openConversation = openConversation,
                    )
                }
                EditorError(error)
                if (onComplete != null || onDelete != null) {
                    NotebookDivider()
                    if (completion != null) NotebookText(completionText(completion))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onComplete != null) {
                            NotebookButton(
                                if (completion == null) "Completar idea" else "Volver a ideas", { complete(onComplete) },
                                style = ActionStyle.Secondary, icon = if (completion == null) Glyph.Check else null,
                                enabled = !busy && !sending,
                            )
                        }
                        if (onDelete != null) {
                            NotebookButton(
                                "Eliminar idea", { confirm = Confirmation.Delete },
                                style = ActionStyle.Destructive, icon = Glyph.Trash, enabled = !busy,
                            )
                        }
                    }
                }
            } else {
                val deleting = confirm == Confirmation.Delete
                val resending = confirm == Confirmation.Resend
                NotebookText(
                    when {
                        deleting -> deletionNotice(signedIn, confirmingAccount, synchronizedBefore)
                        resending -> "Claude iniciará otro desarrollo y volverá a consumir tu suscripción."
                        else -> "Perderás los cambios que todavía no has guardado."
                    },
                    color = colors.secondary,
                )
                EditorError(error)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NotebookButton("Volver a la idea", { confirm = null }, enabled = !busy, style = ActionStyle.Secondary)
                    if (resending) {
                        NotebookButton("Enviar de nuevo", {
                            confirm = null
                            development?.let { send(it, confirmed = true) }
                        }, enabled = !busy)
                    } else {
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
