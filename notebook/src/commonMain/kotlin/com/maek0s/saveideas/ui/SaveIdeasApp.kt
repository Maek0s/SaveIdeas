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
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.filterIdeas
import kotlinx.coroutines.launch

private const val NEW_IDEA = ""

@Composable
fun SaveIdeasApp(
    notebook: IdeaNotebook,
    openNewIdea: ((String?) -> Unit)? = null,
    handleBack: NotebookBackHandler = { _, _ -> },
) {
    val model = remember(notebook) { NotebookModel(notebook) }
    val state by model.state.collectAsState()
    val contents by notebook.contents.collectAsState()
    val scope = rememberCoroutineScope()
    val listPosition = rememberLazyListState()
    var favorites by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var manageCategories by rememberSaveable { mutableStateOf(false) }
    val ideas = contents?.ideas.orEmpty()
    val categories = contents?.categories.orEmpty()
    val categoryIndex = remember(categories) { categories.associate { it.id to it.name } }
    val activeCategoryId = categoryFilter?.takeIf(categoryIndex::containsKey)
    val filtered = remember(ideas, query, favorites, activeCategoryId) { filterIdeas(ideas, query, favorites, activeCategoryId) }
    val activeCategory = categoryIndex[activeCategoryId]
    val selected = ideas.find { it.id == editorId }

    LaunchedEffect(model) { model.load() }
    LaunchedEffect(contents, activeCategoryId) {
        if (contents != null && activeCategoryId == null) categoryFilter = null
    }

    NotebookTheme {
        when {
            editorId == NEW_IDEA || selected != null -> key(editorId) {
                IdeaEditor(
                    idea = selected,
                    categories = categories,
                    model = model,
                    state = state,
                    onClose = { model.clearError(); editorId = null },
                    onSave = { draft ->
                        scope.launch { if (model.save(draft, selected?.id)) editorId = null }
                    },
                    onDelete = selected?.let { idea ->
                        { scope.launch { if (model.delete(idea.id)) editorId = null }; Unit }
                    },
                    initialCategoryIds = selected?.categoryIds ?: listOfNotNull(activeCategoryId),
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
            else -> NotebookScreen(title = "SaveIdeas", showLogo = true, action = {
                NotebookButton("Nueva idea", {
                    model.clearError()
                    if (openNewIdea == null) editorId = NEW_IDEA else openNewIdea(activeCategoryId)
                }, enabled = contents != null && !state.busy, icon = Glyph.Plus)
            }) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).imePadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    LazyColumn(
                        state = listPosition,
                        modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 32.dp),
                    ) {
                        item(key = "tools") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                    )
                                }
                                IconAction(Glyph.Star, "Solo favoritas", { favorites = !favorites }, checked = favorites)
                                NotebookButton("Categorías", {
                                    model.clearError()
                                    showCategories = true
                                }, enabled = contents != null && !state.busy, style = ActionStyle.Quiet)
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NotebookText(
                                    if (favorites) "Favoritas" else "Ideas",
                                    Modifier.weight(1f, fill = false).semantics { heading() }, role = TextRole.Section,
                                )
                                if (contents != null) {
                                    NotebookText(filtered.size.toString(), role = TextRole.Small, color = notebookColors.secondary)
                                }
                            }
                            if (activeCategory != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f, fill = false)) { CategoryChips(listOf(activeCategory)) }
                                    IconAction(Glyph.Close, "Quitar filtro de categoría", { categoryFilter = null })
                                }
                            }
                            NotebookDivider()
                        }
                        if (state.error != null) {
                            item(key = "error") {
                                Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NotebookText(
                                        state.error.orEmpty(),
                                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        color = notebookColors.danger,
                                    )
                                    if (contents == null) {
                                        NotebookButton("Volver a intentar", { scope.launch { model.load() } }, style = ActionStyle.Secondary)
                                    }
                                }
                            }
                        }
                        if (contents == null && state.error == null) {
                            item(key = "loading") {
                                NotebookText("Abriendo el cuaderno…", Modifier.padding(vertical = 16.dp))
                            }
                        } else if (contents != null && filtered.isEmpty()) {
                            item(key = "empty") {
                                EmptyNotebook(query.isNotBlank(), favorites, activeCategory != null)
                            }
                        }
                        items(filtered, key = Idea::id) { idea ->
                            IdeaRow(
                                idea, idea.categoryIds.mapNotNull(categoryIndex::get), !state.busy,
                                onOpen = { model.clearError(); editorId = idea.id },
                                onFavorite = { scope.launch { model.toggleFavorite(idea.id) } },
                            )
                        }
                    }
                }
            }
        }
    }
}
