package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.ProjectFilter
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.filterIdeas
import kotlinx.coroutines.launch

private const val NEW_IDEA = ""

// Saveable form of ProjectFilter: null = all ideas, NO_PROJECT = ideas without a project, else a project id.
private const val NO_PROJECT = ""

private fun projectFilterOf(key: String?): ProjectFilter = when (key) {
    null -> ProjectFilter.All
    NO_PROJECT -> ProjectFilter.Unassigned
    else -> ProjectFilter.Only(key)
}

private fun ProjectFilter.key(): String? = when (this) {
    ProjectFilter.All -> null
    ProjectFilter.Unassigned -> NO_PROJECT
    is ProjectFilter.Only -> projectId
}

/**
 * Main notebook screen.
 *
 * [openNewIdea] receives the active category and project so a new idea starts inside the current view.
 * [openIdeaId] opens that idea in the editor (e.g. from a reminder notification); [onIdeaOpened] is then called
 * so the caller can forget it. [sync] is null in the builds that do not synchronize; with [pullToSync] the list can
 * also be pulled down to synchronize, which is only for touch screens.
 */
@Composable
fun SaveIdeasApp(
    notebook: IdeaNotebook,
    openNewIdea: ((categoryId: String?, projectId: String?) -> Unit)? = null,
    onReminderChosen: () -> Unit = {},
    openIdeaId: String? = null,
    onIdeaOpened: () -> Unit = {},
    handleBack: NotebookBackHandler = { _, _ -> },
    development: IdeaDevelopment? = null,
    openConversation: (String) -> Unit = {},
    sync: SyncAccess? = null,
    pullToSync: Boolean = false,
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
    // Which editor is open; it stays the same when a new idea is stored or the editor goes on with a copy.
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var projectKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var manageCategories by rememberSaveable { mutableStateOf(false) }
    var showProjects by rememberSaveable { mutableStateOf(false) }
    var manageProjects by rememberSaveable { mutableStateOf(false) }
    var showConnection by rememberSaveable { mutableStateOf(false) }
    val keyRejected = development?.proposals?.keyRejected?.collectAsState()?.value == true
    val sessionExpired = sync?.sync?.status?.collectAsState()?.value == SyncStatus.Expired
    val ideas = contents?.ideas.orEmpty()
    var opened by rememberOpenedIdea(ideas)
    val categories = contents?.categories.orEmpty()
    val projects = contents?.projects.orEmpty()
    val categoryIndex = remember(categories) { categories.associate { it.id to it.name } }
    val projectIndex = remember(projects) { projects.associate { it.id to it.name } }
    val activeCategoryId = categoryFilter?.takeIf(categoryIndex::containsKey)
    // A project that was deleted elsewhere falls back to "all ideas".
    val activeProject = projectFilterOf(projectKey).let {
        if (it is ProjectFilter.Only && it.projectId !in projectIndex) ProjectFilter.All else it
    }
    val activeProjectId = (activeProject as? ProjectFilter.Only)?.projectId
    val pendingIdeas = remember(ideas, query, favorites, activeCategoryId, activeProject, unfinishedOnly) {
        filterIdeas(ideas, query, favorites, activeCategoryId, activeProject, unfinishedOnly = unfinishedOnly)
    }
    // Counted within the current view, so the number matches what the filter will show.
    val unfinishedCount = remember(ideas, query, favorites, activeCategoryId, activeProject) {
        filterIdeas(ideas, query, favorites, activeCategoryId, activeProject, unfinishedOnly = true).size
    }
    val completedIdeas = remember(ideas, query, favorites, activeCategoryId, activeProject) {
        filterIdeas(ideas, query, favorites, activeCategoryId, activeProject, completed = true)
    }
    val filtered = if (completed) completedIdeas else pendingIdeas
    val activeCategory = categoryIndex[activeCategoryId]
    fun openEditor(idea: Idea?) {
        editorId = idea?.id ?: NEW_IDEA
        opened = idea
    }
    fun closeEditor() {
        editorId = null
        opened = null
    }
    val projectHeading = when (activeProject) {
        ProjectFilter.All -> null
        ProjectFilter.Unassigned -> "Sin proyecto"
        is ProjectFilter.Only -> projectIndex[activeProject.projectId].orEmpty()
    }
    val heading = when {
        completed -> listOfNotNull("Completadas", projectHeading).joinToString(" · ")
        else -> projectHeading ?: if (favorites) "Favoritas" else "Ideas"
    }

    LaunchedEffect(model) { model.load() }
    LaunchedEffect(openIdeaId, contents != null) {
        if (openIdeaId != null && contents != null) {
            val idea = ideas.find { it.id == openIdeaId }
            if (idea != null && editorId == null) {
                showCategories = false; manageCategories = false; showProjects = false; manageProjects = false
                showConnection = false
                openEditor(idea)
            }
            onIdeaOpened()
        }
    }
    LaunchedEffect(contents, activeCategoryId, activeProject) {
        if (contents != null && activeCategoryId == null) categoryFilter = null
        if (contents != null && activeProject == ProjectFilter.All) projectKey = null
    }

    NotebookTheme {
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
                        { saved -> if (idea.completion == null) model.complete(saved.id) else model.reopen(saved.id) }
                    },
                    initialCategoryIds = listOfNotNull(activeCategoryId),
                    initialProjectId = activeProjectId,
                    defaultReminder = contents?.settings?.defaultReminder ?: ReminderPreset.OneDay,
                    onReminderChosen = onReminderChosen,
                    handleBack = handleBack,
                    development = development,
                    openConversation = openConversation,
                    sync = sync,
                )
            }
            showConnection && (development != null || sync != null) -> {
                ConnectionScreen(
                    development?.settings, development?.proposals, sync,
                    onClose = { showConnection = false },
                    handleBack = handleBack,
                )
            }
            manageCategories -> {
                CategoryManager(
                    categories, model, state,
                    onClose = { model.clearError(); manageCategories = false },
                    handleBack = handleBack,
                )
            }
            showCategories -> {
                val close = { model.clearError(); showCategories = false }
                handleBack(true) { if (!state.busy) close() }
                CategoryFilterScreen(
                    categories, activeCategoryId, state.busy,
                    onManage = { model.clearError(); manageCategories = true },
                    onSelect = { categoryFilter = it; close() },
                    onClose = close,
                )
            }
            manageProjects -> {
                ProjectManager(
                    projects, model, state,
                    onClose = { model.clearError(); manageProjects = false },
                    handleBack = handleBack,
                )
            }
            showProjects -> {
                val close = { model.clearError(); showProjects = false }
                handleBack(true) { if (!state.busy) close() }
                ProjectFilterScreen(
                    projects, activeProject, state.busy,
                    onManage = { model.clearError(); manageProjects = true },
                    onSelect = { projectKey = it.key(); close() },
                    onClose = close,
                )
            }
            else -> NotebookScreen(title = "SaveIdeas", showLogo = true, action = {
                NotebookButton("Nueva idea", {
                    model.clearError()
                    completed = false
                    unfinishedOnly = false
                    if (openNewIdea == null) openEditor(null) else openNewIdea(activeCategoryId, activeProjectId)
                }, enabled = contents != null && !state.busy, icon = Glyph.Plus)
            }) {
                handleBack(completed) { completed = false }
                val openConnection = { model.clearError(); showConnection = true }
                Box(
                    Modifier.fillMaxWidth().weight(1f).imePadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    PullToSync(sync.takeIf { pullToSync }) {
                        LazyColumn(
                            state = if (completed) completedPosition else listPosition,
                            modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 32.dp),
                        ) {
                            item(key = "tools") {
                                ListTools(
                                    query, onQuery = { query = it },
                                    favorites, onFavorites = { favorites = !favorites },
                                    categoriesEnabled = contents != null && !state.busy,
                                    onCategories = { model.clearError(); showCategories = true },
                                    connectionEnabled = !state.busy,
                                    onConnection = if (sync == null) null else openConnection,
                                )
                                // Wraps instead of squeezing the heading, which would break its words with large text.
                                FlowRow(
                                    Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    NotebookText(heading, Modifier.semantics { heading() }, role = TextRole.Section, maxLines = 2)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (contents != null) {
                                            NotebookText(filtered.size.toString(), role = TextRole.Small, color = notebookColors.secondary)
                                        }
                                        if (completed) {
                                            IconAction(Glyph.Close, "Ver las ideas pendientes", { completed = false })
                                        } else if (activeProject != ProjectFilter.All) {
                                            IconAction(Glyph.Close, "Ver todas las ideas", { projectKey = null })
                                        }
                                    }
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                                        NotebookButton("Proyectos", {
                                            model.clearError()
                                            showProjects = true
                                        }, enabled = contents != null && !state.busy, style = ActionStyle.Quiet, icon = Glyph.Folder)
                                    }
                                }
                                if (activeCategory != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f, fill = false)) { CategoryChips(listOf(activeCategory)) }
                                        IconAction(Glyph.Close, "Quitar filtro de categoría", { categoryFilter = null })
                                    }
                                }
                                if (!completed && (unfinishedOnly || unfinishedCount > 0)) {
                                    CategoryOption(
                                        "Por terminar ($unfinishedCount)", unfinishedOnly, multiple = true, enabled = true,
                                    ) { unfinishedOnly = !unfinishedOnly }
                                }
                                NotebookDivider()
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
                            if (contents == null && state.error == null) {
                                item(key = "loading") {
                                    NotebookText("Abriendo el cuaderno…", Modifier.padding(vertical = 16.dp))
                                }
                            } else if (contents != null && filtered.isEmpty()) {
                                item(key = "empty") {
                                    val (title, hint) = emptyNotebookTexts(
                                        searching = query.isNotBlank(),
                                        favorites = favorites,
                                        categoryFiltered = activeCategory != null,
                                        project = activeProject,
                                        completedView = completed,
                                        anyCompleted = completedIdeas.isNotEmpty(),
                                        unfinishedOnly = unfinishedOnly && !completed,
                                    )
                                    EmptyNotebook(title, hint)
                                }
                            }
                            items(filtered, key = Idea::id) { idea ->
                                IdeaRow(
                                    idea, idea.categoryIds.mapNotNull(categoryIndex::get), !state.busy,
                                    onOpen = { model.clearError(); openEditor(idea) },
                                    onFavorite = { scope.launch { model.toggleFavorite(idea.id) } },
                                    project = if (activeProject == ProjectFilter.All) idea.projectId?.let(projectIndex::get) else null,
                                )
                            }
                            if (!completed && completedIdeas.isNotEmpty()) {
                                item(key = "completed") {
                                    // Every idea already draws a divider below itself.
                                    if (pendingIdeas.isEmpty()) NotebookDivider()
                                    CompletedRow(completedIdeas.size, !state.busy) { model.clearError(); completed = true }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The search and the filters, and with [onConnection] also the way to the connection screen. */
@Composable
private fun ListTools(
    query: String,
    onQuery: (String) -> Unit,
    favorites: Boolean,
    onFavorites: () -> Unit,
    categoriesEnabled: Boolean,
    onCategories: () -> Unit,
    connectionEnabled: Boolean,
    onConnection: (() -> Unit)?,
) {
    val searchAndFavorites: @Composable RowScope.() -> Unit = {
        Box(Modifier.weight(1f)) {
            NotebookField(
                value = query,
                onValueChange = onQuery,
                label = "Buscar ideas",
                placeholder = "Buscar ideas",
                modifier = Modifier.fillMaxWidth(),
                visibleLabel = false,
                leading = Glyph.Search,
                onClear = if (query.isEmpty()) null else { { onQuery("") } },
            )
        }
        IconAction(Glyph.Star, "Solo favoritas", onFavorites, checked = favorites)
    }
    val categories = @Composable {
        NotebookButton("Categorías", onCategories, enabled = categoriesEnabled, style = ActionStyle.Quiet)
    }
    val space = Arrangement.spacedBy(4.dp)
    if (onConnection == null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = space) {
            searchAndFavorites()
            categories()
        }
    } else {
        // Two buttons leave too little room for the search in a narrow screen, so they go below it.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).widthIn(min = 280.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = space,
                content = searchAndFavorites,
            )
            FlowRow(horizontalArrangement = space) {
                categories()
                NotebookButton("Conexión", onConnection, enabled = connectionEnabled, style = ActionStyle.Quiet)
            }
        }
    }
}

/** A problem shown above the ideas, followed by the button that solves it, if any. */
@Composable
private fun ListIssue(message: String, action: @Composable () -> Unit) {
    Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotebookText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = notebookColors.danger)
        action()
    }
}
