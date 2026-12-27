package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Search, filters and heading above the list of ideas; [count] is null while the notebook is loading. */
@Composable
internal fun IdeaListHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    favorites: Boolean,
    onFavoritesChange: (Boolean) -> Unit,
    actionsEnabled: Boolean,
    onShowCategories: () -> Unit,
    onShowProjects: () -> Unit,
    heading: String,
    count: Int?,
    completed: Boolean,
    onShowPending: () -> Unit,
    projectFiltered: Boolean,
    onClearProject: () -> Unit,
    activeCategory: String?,
    onClearCategory: () -> Unit,
    unfinishedOnly: Boolean,
    unfinishedCount: Int,
    onUnfinishedOnlyChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.weight(1f)) {
            NotebookField(
                value = query,
                onValueChange = onQueryChange,
                label = "Buscar ideas",
                placeholder = "Buscar ideas",
                modifier = Modifier.fillMaxWidth(),
                visibleLabel = false,
                leading = Glyph.Search,
                onClear = if (query.isEmpty()) null else { { onQueryChange("") } },
            )
        }
        IconAction(Glyph.Star, "Solo favoritas", { onFavoritesChange(!favorites) }, checked = favorites)
        NotebookButton("Categorías", onShowCategories, enabled = actionsEnabled, style = ActionStyle.Quiet)
    }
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
            if (count != null) {
                NotebookText(count.toString(), role = TextRole.Small, color = notebookColors.secondary)
            }
            if (completed) {
                IconAction(Glyph.Close, "Ver las ideas pendientes", onShowPending)
            } else if (projectFiltered) {
                IconAction(Glyph.Close, "Ver todas las ideas", onClearProject)
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            NotebookButton("Proyectos", onShowProjects, enabled = actionsEnabled, style = ActionStyle.Quiet, icon = Glyph.Folder)
        }
    }
    if (activeCategory != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f, fill = false)) { CategoryChips(listOf(activeCategory)) }
            IconAction(Glyph.Close, "Quitar filtro de categoría", onClearCategory)
        }
    }
    if (!completed && (unfinishedOnly || unfinishedCount > 0)) {
        CategoryOption(
            "Por terminar ($unfinishedCount)", unfinishedOnly, multiple = true, enabled = true,
        ) { onUnfinishedOnlyChange(!unfinishedOnly) }
    }
    NotebookDivider()
}

/** A problem shown above the ideas, followed by the button that solves it, if any. */
@Composable
internal fun ListIssue(message: String, action: @Composable () -> Unit) {
    Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotebookText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = notebookColors.danger)
        action()
    }
}
