package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ProjectFilter

/** What the list is narrowed to, apart from the search. */
internal data class IdeaFilters(
    val favorites: Boolean = false,
    val unfinished: Boolean = false,
    val categoryId: String? = null,
    val project: ProjectFilter = ProjectFilter.All,
    val sent: Boolean = false,
) {
    val count: Int
        get() = listOf(favorites, unfinished, sent, categoryId != null, project != ProjectFilter.All).count { it }
}

/** Opens and closes the filters, and says how many are in use. */
@Composable
internal fun FilterButton(count: Int, open: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val active = open || count > 0
    Row(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(ControlShape).background(when {
            pressed -> colors.press
            active -> colors.brandSubtle
            hovered -> colors.hover
            else -> colors.panel
        }).then(if (focused) Modifier.border(2.dp, colors.focus, ControlShape) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = if (count == 0) "Filtros" else "Filtros, $count en uso"
                stateDescription = if (open) "Abiertos" else "Cerrados"
            }
            .clickable(interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Mark(Glyph.Filter, if (active) colors.brandText else colors.secondary)
        if (count > 0) {
            NotebookText(count.toString(), Modifier.clearAndSetSemantics { }, role = TextRole.Action, color = colors.brandText)
        }
    }
}

/** Divides the list by project, or puts it back together. */
@Composable
internal fun GroupButton(grouped: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = notebookColors
    IconAction(
        Glyph.Folder, "Agrupar por proyecto", onClick,
        Modifier.background(if (grouped) colors.brandSubtle else colors.panel, ControlShape),
        enabled = enabled, checked = grouped, filled = false,
    )
}

/** Every filter in one place. Each choice is applied at once, so the list below shows it. */
@Composable
internal fun FilterPanel(
    filters: IdeaFilters,
    onChange: (IdeaFilters) -> Unit,
    categories: List<IdeaCategory>,
    projects: List<IdeaProject>,
    inks: Map<String, Ink>,
    /** Null where unfinished ideas cannot be told apart. */
    unfinishedCount: Int?,
    /** Null where no idea can be in development. */
    sentCount: Int?,
    enabled: Boolean,
    onManageProjects: () -> Unit,
    onManageCategories: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(notebookColors.panel).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Only pending ideas can be favorites, unfinished or sent.
        if (unfinishedCount != null) Chips {
            FilterChip("Favoritas", filters.favorites, enabled, icon = Glyph.Star, multiple = true) {
                onChange(filters.copy(favorites = !filters.favorites))
            }
            FilterChip("Por terminar ($unfinishedCount)", filters.unfinished, enabled, icon = Glyph.Edit, multiple = true) {
                onChange(filters.copy(unfinished = !filters.unfinished))
            }
            if (sentCount != null) {
                FilterChip("Enviadas ($sentCount)", filters.sent, enabled, icon = Glyph.Send, multiple = true) {
                    onChange(filters.copy(sent = !filters.sent))
                }
            }
        }
        FilterGroup("Proyecto", "Administrar proyectos", enabled, onManageProjects) {
            fun choose(project: ProjectFilter) = onChange(filters.copy(project = project))
            FilterChip("Todos", filters.project == ProjectFilter.All, enabled) { choose(ProjectFilter.All) }
            for (project in projects) {
                val option = ProjectFilter.Only(project.id)
                FilterChip(project.name, filters.project == option, enabled, icon = project.icon?.glyph, dot = inks[project.id]?.text) {
                    choose(option)
                }
            }
            FilterChip("Sin proyecto", filters.project == ProjectFilter.Unassigned, enabled) { choose(ProjectFilter.Unassigned) }
        }
        FilterGroup("Categoría", "Administrar categorías", enabled, onManageCategories) {
            FilterChip("Todas", filters.categoryId == null, enabled) { onChange(filters.copy(categoryId = null)) }
            for (category in categories) {
                FilterChip(category.name, filters.categoryId == category.id, enabled) {
                    onChange(filters.copy(categoryId = category.id))
                }
            }
        }
    }
}

/** The filters in use while the panel is closed; each one is removed by pressing it. */
@Composable
internal fun ActiveFilters(
    filters: IdeaFilters,
    onChange: (IdeaFilters) -> Unit,
    category: String?,
    project: String?,
    projectInk: Ink?,
) {
    Chips {
        if (filters.favorites) RemovableChip("Favoritas") { onChange(filters.copy(favorites = false)) }
        if (filters.unfinished) RemovableChip("Por terminar") { onChange(filters.copy(unfinished = false)) }
        if (filters.sent) RemovableChip("Enviadas") { onChange(filters.copy(sent = false)) }
        if (project != null) RemovableChip(project, projectInk) { onChange(filters.copy(project = ProjectFilter.All)) }
        if (category != null) RemovableChip(category) { onChange(filters.copy(categoryId = null)) }
    }
}
