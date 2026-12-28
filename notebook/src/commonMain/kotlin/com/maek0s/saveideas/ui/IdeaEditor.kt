package com.maek0s.saveideas.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.Dictation
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.TITLE_LIMIT
import com.maek0s.saveideas.domain.categoriesFromTitle
import com.maek0s.saveideas.domain.freeTitle
import com.maek0s.saveideas.domain.ideaWithTitle
import com.maek0s.saveideas.domain.projectFromTitle
import com.maek0s.saveideas.domain.titleKey
import com.maek0s.saveideas.domain.asDraft
import com.maek0s.saveideas.domain.mentionedProject
import com.maek0s.saveideas.domain.suggestedProjectName
import com.maek0s.saveideas.domain.withDictation
import com.maek0s.saveideas.domain.withoutEmptySections
import kotlinx.coroutines.launch

private enum class Confirmation { Discard, Delete }

private enum class Managing { Categories, Projects, NewProject }

/** The options that are open below the title; the others stay closed. */
private enum class Panel { Project, Categories, Reminder }

/** The categories of an idea in one chip. */
internal fun categoriesLabel(names: List<String>): String = when (names.size) {
    0 -> "Categorías"
    1 -> names.single()
    else -> "${names.first()} +${names.size - 1}"
}

/**
 * Whether the text of the idea is not the one in [stored]. The rest is stored when it changes, so there is nothing
 * to save nor to lose. Nor does a section with nothing in it count, since it is not stored.
 */
internal fun unsavedChanges(draft: IdeaDraft, stored: IdeaDraft): Boolean =
    draft.title != stored.title || withoutEmptySections(draft.details) != withoutEmptySections(stored.details)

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
 *
 * In a stored idea only the text waits to be saved; the rest is stored as soon as it changes.
 *
 * [ideas] are all those of the notebook: two cannot have the same title.
 *
 * With [development], an idea that is saved as ready when it is new or was unfinished ends by offering to send it.
 *
 * [dictation] is null where there is none; it starts by itself once when [dictateOnOpen] becomes true.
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
    sectionTitles: List<String> = emptyList(),
    sync: SyncAccess? = null,
    dictation: Dictation? = null,
    dictateOnOpen: Boolean = false,
    ideas: List<Idea> = emptyList(),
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
    // Which delay was chosen here; the reminder itself only keeps its time.
    var reminderPreset by rememberSaveable { mutableStateOf<ReminderPreset?>(null) }
    var unfinished by rememberSaveable { mutableStateOf(initial.unfinished) }
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    // The idea just stored that is being offered to send.
    var offered by rememberSaveable { mutableStateOf<String?>(null) }
    // Whether that offer came from changing the state, so the editor stays open if it waits.
    var offeredByState by rememberSaveable { mutableStateOf(false) }
    var wasUnfinished by rememberSaveable { mutableStateOf(initial.unfinished) }
    // The title whose words were already used to choose the project and the categories.
    var matchedTitle by rememberSaveable { mutableStateOf(initial.title) }
    var titleHadFocus by remember { mutableStateOf(false) }
    // The replacement proposed for a title that another idea has.
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var managing by rememberSaveable { mutableStateOf<Managing?>(null) }
    var titleFocusedOnOpen by rememberSaveable { mutableStateOf(false) }
    var titleError by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<Confirmation?>(null) }
    var dictatedOnOpen by rememberSaveable { mutableStateOf(false) }
    // While it listens, what it has heard so far: the screen can be created again in the middle.
    var heard by rememberSaveable { mutableStateOf<String?>(null) }
    // The title is not dictated, so it is what comes next.
    var titleAfterDictation by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val editorScroll = rememberScrollState()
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

    fun follow(stored: Idea) {
        categoryIds = stored.categoryIds
        projectId = stored.projectId
        remindAt = stored.remindAt
        unfinished = stored.unfinished
    }
    LaunchedEffect(stored?.categoryIds, stored?.projectId, stored?.remindAt, stored?.unfinished) { stored?.let(::follow) }
    /** Shows a change that is not of the text with [show] and, in an idea already stored, saves it at once. */
    fun arrange(show: () -> Unit, change: (Idea) -> Idea) {
        show()
        if (stored != null) scope.launch { if (!model.arrange(stored.id, change)) follow(stored) }
    }
    fun chooseProject(id: String?) = arrange({ projectId = id }) { it.copy(projectId = id) }

    fun startDictation() { dictation?.start(projects.map(IdeaProject::name)) }
    fun addDictated(text: String) {
        if (text.isBlank()) return
        details = details.withDictation(text)
        titleAfterDictation = title.isBlank()
        if (stored == null && selectedProjectId == null) mentionedProject(text, projects)?.let { projectId = it.id }
    }
    val dictated = dictation?.state?.collectAsState()?.value
    LaunchedEffect(dictated?.listening, dictated?.text) {
        if (dictated == null) return@LaunchedEffect
        if (dictated.listening) {
            heard = dictated.text
        } else {
            heard?.let { addDictated(dictated.text.ifEmpty { it }) }
            heard = null
        }
    }
    LaunchedEffect(dictateOnOpen) {
        if (dictateOnOpen && !dictatedOnOpen) {
            dictatedOnOpen = true
            startDictation()
        }
    }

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
                suggestedName = if (managing == Managing.NewProject) suggestedProjectName(title) else "",
                onCreated = { chooseProject(it.id) },
            )
            return
        }
        null -> Unit
    }

    // Read from the state each time: the title may have just chosen them.
    fun draft() = IdeaDraft(
        title, withoutEmptySections(details), categoryIds.filter(availableIds::contains),
        projectId?.takeIf(projectIds::contains), remindAt, unfinished,
    )
    /** Chooses the project, if there is none, and adds the categories that the words of a new title point to. */
    fun classify() {
        if (completion != null || titleKey(title) == titleKey(matchedTitle)) return
        matchedTitle = title
        if (projectId?.takeIf(projectIds::contains) == null) projectFromTitle(title, projects)?.let { projectId = it.id }
        categoryIds = (categoryIds + categoriesFromTitle(title, categories).map(IdeaCategory::id)).distinct()
    }
    /** The other idea with the title, when the title is not the one that was opened. */
    fun takenBy(written: String): Idea? =
        if (titleKey(written) == titleKey(initial.title)) null else ideaWithTitle(written, ideas, idea?.id)
    /** Compares with what was opened: a change made elsewhere is not something the user wrote. */
    fun hasUnsavedChanges(): Boolean = unsavedChanges(draft(), initial)
    val close = {
        when {
            busy -> Unit
            confirm != null -> confirm = null
            hasUnsavedChanges() -> confirm = Confirmation.Discard
            else -> onClose()
        }
    }
    fun remind(preset: ReminderPreset?) {
        reminderPreset = preset
        val at = preset?.from(currentMillis())
        arrange({ remindAt = at }) { it.copy(remindAt = at) }
        if (preset != null) onReminderChosen()
    }
    fun requireTitle(): Boolean {
        if (title.isNotBlank()) return true
        titleError = true
        titleFocus.requestFocus()
        return false
    }
    fun requireFreeTitle(): Boolean {
        if (takenBy(title) == null) return true
        renaming = freeTitle(title, ideas, idea?.id)
        return false
    }
    fun canOffer(saved: Idea) =
        saved.completion == null && saved.submission == null && saved.unconfirmedSendAt == null
    val canSave = stored == null || hasUnsavedChanges()
    val save: () -> Unit = {
        if (requireTitle() && requireFreeTitle()) {
            classify()
            scope.launch {
                val new = idea == null
                val saved = onSave(draft())
                val connected = development?.settings?.address?.value != null
                when {
                    saved == null -> Unit
                    canOffer(saved) && offersDevelopment(new, unfinished, connected, wasUnfinished) -> {
                        offeredByState = false
                        offered = saved.id
                    }
                    else -> onClose()
                }
            }
        }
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
        if (!requireTitle() || !requireFreeTitle()) return
        scope.launch {
            // Saving counts as an edit, so an idea without changes keeps its date. One deleted elsewhere comes back.
            val saved = if (stored == null || hasUnsavedChanges()) saveInPlace() ?: return@launch else stored
            if (onComplete(saved)) onClose()
        }
    }
    val inks = remember(projects, colors) { projectInks(projects, colors) }
    val chosenInk = Ink(colors.brandText, colors.brandSubtle)
    val status = @Composable { modifier: Modifier ->
        if (completion == null) StatusSwitch(unfinished, !busy, modifier) { chosen ->
            if (chosen) wasUnfinished = true
            arrange({ unfinished = chosen }) { it.copy(unfinished = chosen) }
            // With nothing else to save there is no other moment to offer it.
            val connected = development?.settings?.address?.value != null
            if (stored != null && !hasUnsavedChanges() && canOffer(stored) &&
                offersDevelopment(false, chosen, connected, wasUnfinished)
            ) {
                offeredByState = true
                offered = stored.id
            }
        }
    }
    when (confirm) {
        Confirmation.Discard -> NotebookDialog(
            "¿Guardar los cambios?", title.ifBlank { "Idea sin título" }, { confirm = null }, Glyph.Edit, closeButton = true,
            content = { NotebookText("Si los descartas, perderás lo que has escrito.", color = colors.secondary) },
        ) {
            NotebookButton("Descartar", onClose, style = ActionStyle.Destructive)
            NotebookButton("Guardar", { confirm = null; save() })
        }
        Confirmation.Delete -> NotebookDialog(
            "¿Eliminar esta idea?", title.ifBlank { "Idea sin título" }, { if (!busy) confirm = null }, Glyph.Trash,
            content = {
                NotebookText(deletionNotice(signedIn, confirmingAccount, synchronizedBefore), color = colors.secondary)
                EditorError(error)
            },
        ) {
            NotebookButton("Volver a la idea", { confirm = null }, enabled = !busy, style = ActionStyle.Secondary)
            NotebookButton(
                if (busy) "Eliminando…" else "Eliminar idea", { onDelete?.invoke() },
                enabled = !busy, style = ActionStyle.Destructive,
            )
        }
        null -> Unit
    }
    if (dictation != null && dictated?.listening == true) {
        DictationDialog(
            dictated.text,
            onStop = dictation::stop,
            onCancel = {
                heard = null
                dictation.cancel()
            },
        )
    }
    if (offered != null) {
        val later: () -> Unit = {
            if (offeredByState) {
                offered = null
            } else {
                onClose()
            }
        }
        DevelopmentOffer(
            title,
            onSend = {
                offered?.let { development?.send(it) }
                onClose()
            },
            onLater = later,
        )
    }
    renaming?.let { replacement ->
        val valid = replacement.isNotBlank() && takenBy(replacement) == null
        NotebookDialog(
            "Ya tienes una idea con ese título", title, { renaming = null }, Glyph.Edit,
            content = {
                NotebookField(
                    value = replacement,
                    onValueChange = { if (it.length <= TITLE_LIMIT) renaming = it },
                    label = "Nuevo título",
                    placeholder = "Título",
                    modifier = Modifier.fillMaxWidth(),
                    issue = if (valid) null else "Escribe un título que no tenga otra idea.",
                )
            },
        ) {
            NotebookButton("Cancelar", { renaming = null }, style = ActionStyle.Quiet)
            NotebookButton("Guardar", { title = replacement; renaming = null; save() }, enabled = valid && !busy)
        }
    }
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(if (overlay) 16.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            NotebookField(
                value = title,
                onValueChange = { if (it.length <= TITLE_LIMIT) { title = it; titleError = false } },
                label = "Título (obligatorio)",
                placeholder = "Título",
                modifier = Modifier.fillMaxWidth().focusRequester(titleFocus).onFocusChanged {
                    // An idea already stored is classified when it is saved, so discarding leaves it as it was.
                    if (titleHadFocus && !it.isFocused && stored == null) classify()
                    titleHadFocus = it.isFocused
                },
                visibleLabel = false,
                issue = when {
                    titleError -> "Escribe un título para guardar la idea."
                    takenBy(title) != null -> "Ya tienes una idea con ese título."
                    else -> null
                },
                readOnly = busy,
                underlined = true,
                textRole = if (overlay) TextRole.Section else TextRole.Page,
            )
            LaunchedEffect(focusTitleOnOpen, busy) {
                if (focusTitleOnOpen && !busy && !titleFocusedOnOpen) {
                    titleFocusedOnOpen = titleFocus.requestFocus()
                }
            }
            LaunchedEffect(titleAfterDictation) {
                if (titleAfterDictation) {
                    titleFocus.requestFocus()
                    titleAfterDictation = false
                }
            }
            // Closed, each one takes a word; only the one being changed shows its options.
            Chips {
                fun toggle(chosen: Panel) { panel = if (panel == chosen) null else chosen }
                val project = projects.find { it.id == selectedProjectId }
                ActionChip(
                    project?.name ?: "Proyecto", Glyph.Folder, enabled = !busy, ink = inks[selectedProjectId],
                    open = panel == Panel.Project, description = "Proyecto: ${project?.name ?: "ninguno"}",
                ) { toggle(Panel.Project) }
                val names = categories.filter { it.id in selectedIds }.map { it.name }
                ActionChip(
                    categoriesLabel(names), Glyph.Tag, enabled = !busy, ink = chosenInk.takeIf { names.isNotEmpty() },
                    open = panel == Panel.Categories, description = "Categorías: ${names.joinToString().ifEmpty { "ninguna" }}",
                ) { toggle(Panel.Categories) }
                if (completion == null) {
                    ActionChip(
                        reminderLabel(remindAt), Glyph.Bell, enabled = !busy, ink = chosenInk.takeIf { remindAt != null },
                        open = panel == Panel.Reminder,
                        description = if (remindAt == null) "Recordar en ${defaultReminder.label}" else "Recordatorio: ${reminderLabel(remindAt)}",
                    ) {
                        // The first press is enough for the usual delay; its options open in case it is another.
                        if (remindAt == null) {
                            remind(defaultReminder)
                            panel = Panel.Reminder
                        } else toggle(Panel.Reminder)
                    }
                }
            }
            AnimatedVisibility(panel != null) {
                // Keeps its options while it closes.
                var shown by remember { mutableStateOf(panel) }
                if (panel != null) shown = panel
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.panel).padding(16.dp)) {
                    when (shown) {
                        Panel.Project -> FilterGroup("Proyecto", "Administrar proyectos", !busy, {
                            model.clearError()
                            managing = Managing.Projects
                        }) {
                            FilterChip("Ninguno", selectedProjectId == null, !busy) { chooseProject(null); panel = null }
                            for (project in projects) {
                                FilterChip(project.name, project.id == selectedProjectId, !busy, dot = inks[project.id]?.text) {
                                    chooseProject(project.id)
                                    panel = null
                                }
                            }
                            ActionChip("Nuevo", Glyph.Plus, !busy, ink = Ink(colors.text, colors.well), description = "Nuevo proyecto") {
                                model.clearError()
                                managing = Managing.NewProject
                            }
                        }
                        Panel.Categories -> FilterGroup("Categorías", "Administrar categorías", !busy, {
                            model.clearError()
                            managing = Managing.Categories
                        }, single = false) {
                            if (categories.isEmpty()) {
                                NotebookText("Aún no hay. Créalas con el lápiz.", role = TextRole.Small, color = colors.secondary)
                            }
                            for (category in categories) {
                                val selected = category.id in selectedIds
                                FilterChip(category.name, selected, !busy, multiple = true) {
                                    fun toggled(ids: List<String>) = if (selected) ids - category.id else (ids + category.id).distinct()
                                    arrange({ categoryIds = toggled(selectedIds) }) { it.copy(categoryIds = toggled(it.categoryIds)) }
                                }
                            }
                        }
                        Panel.Reminder -> ReminderPanel(
                            reminderPreset, defaultReminder, busy,
                            onChange = { chosen ->
                                remind(chosen)
                                if (chosen == null) panel = null
                            },
                            onSetDefault = { preset -> scope.launch { model.setDefaultReminder(preset) } },
                        )
                        null -> Unit
                    }
                }
            }
            DetailsEditor(
                details, onChange = { details = it }, sectionTitles, readOnly = busy, compact = overlay,
                onDictate = if (dictation == null) null else ::startDictation,
            )
            EditorError(dictated?.problem?.message)
            if (confirm == null) EditorError(error)
            if (offered == null && (onComplete != null || onDelete != null)) {
                if (completion != null) NotebookText(completionText(completion))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onComplete != null) {
                        NotebookButton(
                            if (completion == null) "Completar idea" else "Marcar como pendiente", { complete(onComplete) },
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
            if (stored != null && offered == null) IdeaHistory(stored)
        }
    }
    if (overlay) {
        val shape = RoundedCornerShape(20.dp)
        Dialog(onDismissRequest = close, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
            Column(
                Modifier.padding(12.dp).widthIn(max = 590.dp).fillMaxWidth().imePadding()
                    .clip(shape).background(colors.canvas).border(1.dp, colors.line, shape)
                    .verticalScroll(editorScroll),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { status(Modifier) }
                    IconAction(Glyph.Close, "Cerrar editor", close, enabled = !busy)
                }
                body()
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.End) {
                    NotebookButton(if (busy) "Guardando…" else "Guardar idea", save, enabled = !busy)
                }
            }
        }
    } else {
        handleBack(true, close)
        NotebookScreen(back = close, backEnabled = !busy, maxWidth = 680.dp, action = {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { status(Modifier) }
            if (canSave) {
                NotebookButton(if (busy) "Guardando…" else "Guardar", save, Modifier.clip(CircleShape), enabled = !busy)
            }
        }) {
            Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(editorScroll)) { body() }
            }
        }
    }
}

@Composable
internal fun EditorError(error: String?) {
    if (error != null) {
        NotebookText(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = notebookColors.danger)
    }
}

/** Whether the idea is ready, as one button that changes it: there are only two answers. */
@Composable
private fun StatusSwitch(unfinished: Boolean, enabled: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    val colors = notebookColors
    ActionChip(
        if (unfinished) "Por terminar" else "Preparada", if (unfinished) Glyph.Edit else Glyph.Check, enabled,
        modifier.heightIn(min = 48.dp),
        ink = if (unfinished) colors.unfinished else null,
        description = if (unfinished) "Estado: por terminar. Cambiar a preparada" else "Estado: preparada. Cambiar a por terminar",
    ) { onChange(!unfinished) }
}
