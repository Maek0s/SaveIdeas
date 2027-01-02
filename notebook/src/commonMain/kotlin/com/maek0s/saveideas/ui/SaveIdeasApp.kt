package com.maek0s.saveideas.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.Dictation
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.domain.Appearance
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.ProjectFilter
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.filterIdeas
import com.maek0s.saveideas.domain.groupByProject
import com.maek0s.saveideas.domain.inDevelopment
import kotlinx.coroutines.launch

private const val NEW_IDEA = ""

/**
 * Main notebook screen.
 *
 * [openNewIdea] receives the active category and project so a new idea starts inside the current view;
 * [openDictatedIdea] does the same but starts by listening, and is null where there is no [dictation].
 * [openIdeaId] opens that idea in the editor (e.g. from a reminder notification); [onIdeaOpened] is then called
 * so the caller can forget it; with [openDevelopment] it shows its development instead. [openConversation] is null
 * where conversations cannot be opened. [sync] is null in the builds that do not synchronize; with [pullToSync] the list can
 * also be pulled down to synchronize, which is only for touch screens. [onDark] receives whether the app is dark.
 * [turnOnNotifications] is null unless the system is not letting the app show them, and [allowExactReminders] unless
 * it may delay the reminders.
 */
@Composable
fun SaveIdeasApp(
    notebook: IdeaNotebook,
    openNewIdea: ((categoryId: String?, projectId: String?) -> Unit)? = null,
    onReminderChosen: () -> Unit = {},
    openIdeaId: String? = null,
    openDevelopment: Boolean = false,
    onIdeaOpened: () -> Unit = {},
    handleBack: NotebookBackHandler = { _, _ -> },
    development: IdeaDevelopment? = null,
    openConversation: ((String) -> Unit)? = null,
    sync: SyncAccess? = null,
    pullToSync: Boolean = false,
    onDark: (Boolean) -> Unit = {},
    turnOnNotifications: (() -> Unit)? = null,
    allowExactReminders: (() -> Unit)? = null,
    dictation: Dictation? = null,
    openDictatedIdea: ((categoryId: String?, projectId: String?) -> Unit)? = null,
) {
    val model = remember(notebook) { NotebookModel(notebook) }
    val state by model.state.collectAsState()
    val contents by notebook.contents.collectAsState()
    val scope = rememberCoroutineScope()
    val listPosition = rememberLazyListState()
    val completedPosition = rememberLazyListState()
    var completed by rememberSaveable { mutableStateOf(false) }
    var favorites by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var unfinishedOnly by rememberSaveable { mutableStateOf(false) }
    var sentOnly by rememberSaveable { mutableStateOf(false) }
    // Which editor is open; it stays the same when a new idea is stored or the editor goes on with a copy.
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var projectKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    // Whether the list is divided by project.
    var grouped by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var manageCategories by rememberSaveable { mutableStateOf(false) }
    var manageProjects by rememberSaveable { mutableStateOf(false) }
    var manageSections by rememberSaveable { mutableStateOf(false) }
    // The idea whose development is shown over the list.
    var developingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showConnection by rememberSaveable { mutableStateOf(false) }
    val keyRejected = development?.proposals?.keyRejected?.collectAsState()?.value == true
    val sessionExpired = sync?.sync?.status?.collectAsState()?.value == SyncStatus.Expired
    val ideas = contents?.ideas.orEmpty()
    var opened by rememberOpenedIdea(ideas)
    val categories = contents?.categories.orEmpty()
    val projects = contents?.projects.orEmpty()
    val categoryIndex = remember(categories) { categories.associate { it.id to it.name } }
    val projectIndex = remember(projects) { projects.associateBy { it.id } }
    val activeCategoryId = categoryFilter?.takeIf(categoryIndex::containsKey)
    // A project that was deleted elsewhere falls back to "all ideas".
    val activeProject = projectFilterOf(projectKey).let {
        if (it is ProjectFilter.Only && it.projectId !in projectIndex) ProjectFilter.All else it
    }
    val activeProjectId = (activeProject as? ProjectFilter.Only)?.projectId
    val pendingIdeas = remember(ideas, query, favorites, activeCategoryId, activeProject, unfinishedOnly, sentOnly) {
        filterIdeas(ideas, query, favorites, activeCategoryId, activeProject, unfinishedOnly = unfinishedOnly, sentOnly = sentOnly)
    }
    // Counted within the current view, so the number matches what the filter will show.
    val unfinishedCount = remember(ideas, query, favorites, activeCategoryId, activeProject) {
        filterIdeas(ideas, query, favorites, activeCategoryId, activeProject, unfinishedOnly = true).size
    }
    val sentCount = remember(ideas, query, favorites, activeCategoryId, activeProject) {
        filterIdeas(ideas, query, favorites, activeCategoryId, activeProject, sentOnly = true).size
    }
    val waiting = remember(ideas) { waitingSummary(ideas) }
    val following = development?.proposals?.keySaved?.collectAsState()?.value == true
    val unseen = remember(ideas, following) { unseenNotifications(ideas, following) }
    var unseenDismissed by rememberSaveable { mutableStateOf(false) }
    val late = remember(ideas) { lateReminders(ideas) }
    var lateDismissed by rememberSaveable { mutableStateOf(false) }
    val completedIdeas = remember(ideas, query, activeCategoryId, activeProject) {
        // Completed ideas cannot be marked as favorites, so that filter is not for them.
        filterIdeas(ideas, query, false, activeCategoryId, activeProject, completed = true)
    }
    val filtered = if (completed) completedIdeas else pendingIdeas
    val groups = remember(filtered, projects, grouped) { if (grouped) groupByProject(filtered, projects) else null }
    val activeCategory = categoryIndex[activeCategoryId]
    fun openEditor(idea: Idea?) {
        editorId = idea?.id ?: NEW_IDEA
        opened = idea
    }
    fun closeEditor() {
        editorId = null
        opened = null
    }
    val projectName = when (activeProject) {
        ProjectFilter.All -> null
        ProjectFilter.Unassigned -> "Sin proyecto"
        is ProjectFilter.Only -> projectIndex[activeProject.projectId]?.name
    }
    // Completed ideas are neither unfinished, favorites nor in development, so those filters are not for them.
    val filters = IdeaFilters(
        favorites && !completed, unfinishedOnly && !completed, activeCategoryId, activeProject, sentOnly && !completed,
    )
    fun filterBy(chosen: IdeaFilters) {
        if (!completed) {
            favorites = chosen.favorites
            unfinishedOnly = chosen.unfinished
            sentOnly = chosen.sent
        }
        categoryFilter = chosen.categoryId
        projectKey = chosen.project.key()
    }
    val connections = listOfNotNull(
        "Sincronización".takeIf { sync != null },
        "Claude".takeIf { development != null },
        "GitHub".takeIf { development?.proposals != null },
    )

    LaunchedEffect(model) { model.load() }
    LaunchedEffect(openIdeaId, contents != null) {
        if (openIdeaId != null && contents != null) {
            val idea = ideas.find { it.id == openIdeaId }
            if (idea != null && editorId == null) {
                manageCategories = false; manageProjects = false
                showSettings = false; showConnection = false; manageSections = false
                developingId = idea.id.takeIf { openDevelopment }
                if (!openDevelopment) openEditor(idea)
            }
            onIdeaOpened()
        }
    }
    LaunchedEffect(contents, activeCategoryId, activeProject) {
        if (contents != null && activeCategoryId == null) categoryFilter = null
        if (contents != null && activeProject == ProjectFilter.All) projectKey = null
    }

    // Null once the idea is deleted elsewhere, which goes back to the list.
    val developing = ideas.find { it.id == developingId }

    NotebookTheme(contents?.settings?.appearance ?: Appearance.System, onDark) {
        when {
            // Stays open if the idea is deleted elsewhere: saving brings it back.
            editorId == NEW_IDEA || opened != null && contents != null -> key(editorId) {
                val stored = ideas.find { it.id == opened?.id }
                val shown = stored ?: opened
                IdeaEditor(
                    opened = opened,
                    stored = stored,
                    categories = categories,
                    projects = projects,
                    model = model,
                    state = state,
                    onClose = { model.clearError(); closeEditor() },
                    onSave = { draft -> model.save(draft, opened?.id, opened)?.also { opened = it } },
                    onDelete = shown?.let { idea ->
                        { scope.launch { if (model.delete(idea.id)) closeEditor() }; Unit }
                    },
                    // Follows the idea on screen, so the button does what it says even if the idea has just changed.
                    onComplete = shown?.let { idea ->
                        { saved ->
                            if (idea.completion == null) model.complete(saved.id)
                            // Back to the pending ideas, where it is now.
                            else model.reopen(saved.id).also { if (it) completed = false }
                        }
                    },
                    initialCategoryIds = listOfNotNull(activeCategoryId),
                    initialProjectId = activeProjectId,
                    defaultReminder = contents?.settings?.usualReminder ?: ReminderPreset.OneDay,
                    onReminderChosen = onReminderChosen,
                    handleBack = handleBack,
                    development = development,
                    sectionTitles = contents?.settings?.sectionTitles.orEmpty(),
                    sync = sync,
                    dictation = dictation,
                    ideas = ideas,
                )
            }
            showConnection && (development != null || sync != null) -> {
                ConnectionScreen(
                    development?.settings, development?.proposals, sync,
                    onClose = { showConnection = false },
                    handleBack = handleBack,
                )
            }
            developing != null -> DevelopmentScreen(
                developing, development,
                onConnection = { developingId = null; model.clearError(); showConnection = true },
                openConversation = openConversation,
                onCheck = { text, done -> scope.launch { model.setManualCheck(developing.id, text, done) } },
                onComplete = { scope.launch { if (model.complete(developing.id)) developingId = null } },
                error = state.error,
                onClose = { developingId = null },
                handleBack = handleBack,
            )
            manageCategories -> {
                CategoryManager(
                    categories, model, state,
                    onClose = { model.clearError(); manageCategories = false },
                    handleBack = handleBack,
                )
            }
            manageProjects -> {
                ProjectManager(
                    projects, model, state,
                    onClose = { model.clearError(); manageProjects = false },
                    handleBack = handleBack,
                )
            }
            manageSections -> SectionTitleManager(
                contents?.settings?.sectionTitles.orEmpty(), model, state,
                onClose = { model.clearError(); manageSections = false },
                handleBack = handleBack,
            )
            showSettings -> SettingsScreen(
                contents?.settings?.appearance ?: Appearance.System,
                onAppearance = { scope.launch { model.setAppearance(it) } },
                error = state.error,
                connections,
                connectionIssue = keyRejected || sessionExpired,
                onConnection = { showConnection = true },
                sectionTitles = contents?.settings?.sectionTitles.orEmpty(),
                onSectionTitles = { model.clearError(); manageSections = true },
                onClose = { model.clearError(); showSettings = false },
                handleBack = handleBack,
            )
            else -> NotebookScreen(title = "SaveIdeas", showLogo = true, maxWidth = 860.dp, action = {
                IconAction(Glyph.Settings, "Ajustes", { model.clearError(); showSettings = true }, enabled = !state.busy)
            }) {
                handleBack(completed || showFilters) { if (showFilters) showFilters = false else completed = false }
                val openConnection = { model.clearError(); showConnection = true }
                val colors = notebookColors
                val inks = remember(projects, colors) { projectInks(projects, colors) }
                val connected = development?.settings?.address?.collectAsState()?.value != null
                val deliveries = development?.deliveries?.collectAsState()?.value.orEmpty()
                Box(
                    Modifier.fillMaxWidth().weight(1f).imePadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    PullToSync(sync.takeIf { pullToSync }, onPull = { development?.proposals?.check(insists = true) }) {
                        LazyColumn(
                            state = if (completed) completedPosition else listPosition,
                            modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
                            // The last idea can be moved above the button for a new one.
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(key = "tools") {
                                Column {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.weight(1f)) {
                                            NotebookField(
                                                value = query,
                                                onValueChange = { query = it },
                                                label = "Buscar ideas",
                                                placeholder = "Buscar ideas",
                                                modifier = Modifier.fillMaxWidth(),
                                                visibleLabel = false,
                                                leading = Glyph.Search,
                                                onClear = if (query.isEmpty()) null else { { query = "" } },
                                                framed = false,
                                            )
                                        }
                                        GroupButton(grouped, contents != null) { grouped = !grouped }
                                        FilterButton(filters.count, showFilters, contents != null) { showFilters = !showFilters }
                                    }
                                    AnimatedVisibility(showFilters) {
                                        Box(Modifier.padding(top = 12.dp)) {
                                            FilterPanel(
                                                filters, ::filterBy, categories, projects, inks,
                                                unfinishedCount = unfinishedCount.takeUnless { completed },
                                                sentCount = sentCount.takeUnless { completed || sentCount == 0 && !sentOnly },
                                                enabled = !state.busy,
                                                onManageProjects = { model.clearError(); manageProjects = true },
                                                onManageCategories = { model.clearError(); manageCategories = true },
                                            )
                                        }
                                    }
                                    AnimatedVisibility(!showFilters && filters.count > 0) {
                                        Box(Modifier.padding(top = 12.dp)) {
                                            ActiveFilters(
                                                filters, ::filterBy, activeCategory, projectName, activeProjectId?.let(inks::get),
                                            )
                                        }
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (completed) IconAction(Glyph.Back, "Ver las ideas pendientes", { completed = false })
                                        NotebookText(
                                            if (completed) "Completadas" else "Ideas",
                                            Modifier.weight(1f, fill = false).semantics { heading() }, role = TextRole.Section,
                                        )
                                        if (contents != null) {
                                            NotebookText(filtered.size.toString(), role = TextRole.Section, color = colors.secondary)
                                        }
                                    }
                                }
                            }
                            if (state.error != null) {
                                item(key = "error") {
                                    ListIssue(state.error.orEmpty()) {
                                        if (contents == null) {
                                            NotebookButton("Volver a intentar", { scope.launch { model.load() } }, style = ActionStyle.Secondary)
                                        }
                                    }
                                }
                            }
                            if (keyRejected) {
                                item(key = "rejectedKey") {
                                    ListIssue("GitHub no reconoce la clave. Revísala en Conexión.") {
                                        NotebookButton("Conexión", openConnection, enabled = !state.busy, style = ActionStyle.Secondary)
                                    }
                                }
                            }
                            if (sessionExpired) {
                                item(key = "expiredSession") {
                                    ListIssue("Vuelve a entrar con Google.") {
                                        NotebookButton("Conexión", openConnection, enabled = !state.busy, style = ActionStyle.Secondary)
                                    }
                                }
                            }
                            if (turnOnNotifications != null && unseen != null && !unseenDismissed) {
                                item(key = "unseen") {
                                    ListIssue(unseen) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            NotebookButton("Activar", turnOnNotifications, style = ActionStyle.Secondary)
                                            NotebookButton("Ahora no", { unseenDismissed = true }, style = ActionStyle.Quiet)
                                        }
                                    }
                                }
                            }
                            // Without notifications there is nothing to delay.
                            if (turnOnNotifications == null && allowExactReminders != null && late != null && !lateDismissed) {
                                item(key = "late") {
                                    ListIssue(late) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            NotebookButton("Permitir alarmas", allowExactReminders, style = ActionStyle.Secondary)
                                            NotebookButton("Ahora no", { lateDismissed = true }, style = ActionStyle.Quiet)
                                        }
                                    }
                                }
                            }
                            if (Delivery.Sending in deliveries.values) {
                                item(key = "sending") { SendingRow() }
                            }
                            if (waiting != null && !completed && !sentOnly) {
                                item(key = "waiting") {
                                    WaitingRow(waiting, !state.busy) { query = ""; filterBy(IdeaFilters(sent = true)) }
                                }
                            }
                            if (contents == null && state.error == null) {
                                item(key = "loading") {
                                    NotebookText("Abriendo el cuaderno…", Modifier.padding(vertical = 16.dp))
                                }
                            } else if (contents != null && filtered.isEmpty()) {
                                item(key = "empty") {
                                    val (title, hint) = emptyNotebookTexts(
                                        searching = query.isNotBlank(),
                                        favorites = filters.favorites,
                                        categoryFiltered = activeCategory != null,
                                        project = activeProject,
                                        completedView = completed,
                                        anyCompleted = completedIdeas.isNotEmpty(),
                                        unfinishedOnly = filters.unfinished,
                                        sentOnly = filters.sent,
                                    )
                                    EmptyNotebook(title, hint)
                                }
                            }
                            fun cards(shown: List<Idea>) = items(shown, key = Idea::id) { idea ->
                                IdeaCard(
                                    idea, idea.categoryIds.mapNotNull(categoryIndex::get), !state.busy,
                                    onOpen = { model.clearError(); openEditor(idea) },
                                    onFavorite = { scope.launch { model.toggleFavorite(idea.id) } },
                                    // Without moving, which would leave the ideas behind the filters while these open.
                                    modifier = Modifier.animateItem(placementSpec = null),
                                    // Under the name of its project there is no need to repeat it.
                                    project = idea.projectId?.takeUnless { grouped }?.let(projectIndex::get),
                                    projectInk = idea.projectId?.takeUnless { grouped }?.let(inks::get),
                                    delivery = deliveries[idea.id],
                                    onDevelopment = if (
                                        if (development == null) idea.inDevelopment
                                        else showsDevelopment(idea, connected, deliveries[idea.id])
                                    ) {
                                        { model.clearError(); developingId = idea.id }
                                    } else null,
                                )
                            }
                            if (groups == null) {
                                cards(filtered)
                            } else {
                                for (group in groups) {
                                    val project = group.project
                                    item(key = "project-${project?.id.orEmpty()}") {
                                        ProjectHeading(project, project?.id?.let(inks::get), group.ideas.size)
                                    }
                                    cards(group.ideas)
                                }
                            }
                            if (!completed && completedIdeas.isNotEmpty()) {
                                item(key = "completed") {
                                    CompletedRow(completedIdeas.size, !state.busy) { model.clearError(); completed = true }
                                }
                            }
                        }
                    }
                    Box(
                        Modifier.widthIn(max = 860.dp).fillMaxWidth().align(Alignment.BottomCenter).padding(16.dp),
                        contentAlignment = Alignment.BottomEnd,
                    ) {
                        fun create(open: (String?, String?) -> Unit) {
                            model.clearError()
                            completed = false
                            unfinishedOnly = false
                            sentOnly = false
                            open(activeCategoryId, activeProjectId)
                        }
                        val enabled = contents != null && !state.busy
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (openDictatedIdea != null) {
                                IconAction(
                                    Glyph.Microphone, "Dictar una idea", { create(openDictatedIdea) },
                                    Modifier.shadow(8.dp, ControlShape).background(colors.panel, ControlShape).size(56.dp),
                                    enabled = enabled, tint = colors.text,
                                )
                            }
                            NotebookButton(
                                "Nueva idea", { create(openNewIdea ?: { _, _ -> openEditor(null) }) },
                                Modifier.shadow(8.dp, ControlShape).heightIn(min = 56.dp), enabled = enabled, icon = Glyph.Plus,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A problem shown above the ideas, followed by the button that solves it, if any. */
@Composable
private fun ListIssue(message: String, action: @Composable () -> Unit) {
    val colors = notebookColors
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.dangerSurface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NotebookText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.danger)
        action()
    }
}
