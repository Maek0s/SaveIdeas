package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject

/** Whether the idea is ready or still needs work. */
@Composable
internal fun StatusCard(unfinished: Boolean, busy: Boolean, onChange: (unfinished: Boolean) -> Unit) {
    EditorCard("Estado") {
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CategoryOption("Preparada", !unfinished, multiple = false, enabled = !busy, fill = false) {
                onChange(false)
            }
            CategoryOption("Por terminar", unfinished, multiple = false, enabled = !busy, fill = false) {
                onChange(true)
            }
        }
        if (unfinished) {
            NotebookText(
                "La encontrarás en el filtro «Por terminar» para acabarla o refinarla.",
                role = TextRole.Small, color = notebookColors.secondary,
            )
        }
    }
}

/** The project and the categories of the idea, with access to manage both. */
@Composable
internal fun OrganizationCard(
    categories: List<IdeaCategory>,
    projects: List<IdeaProject>,
    selectedCategoryIds: List<String>,
    selectedProjectId: String?,
    busy: Boolean,
    onCategoriesChange: (List<String>) -> Unit,
    onProjectChange: (String?) -> Unit,
    onManageCategories: () -> Unit,
    onManageProjects: () -> Unit,
    onNewProject: () -> Unit,
) {
    EditorCard("Organización") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                NotebookText("Proyecto", role = TextRole.Action)
                Row {
                    NotebookButton("Nuevo proyecto", onNewProject, enabled = !busy, style = ActionStyle.Quiet, icon = Glyph.Plus)
                    if (projects.isNotEmpty()) {
                        IconAction(Glyph.Folder, "Administrar proyectos", onManageProjects, enabled = !busy)
                    }
                }
            }
            FlowRow(
                Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CategoryOption("Sin proyecto", selectedProjectId == null, multiple = false, enabled = !busy, fill = false) {
                    onProjectChange(null)
                }
                for (project in projects) {
                    CategoryOption(project.name, project.id == selectedProjectId, multiple = false, enabled = !busy, fill = false) {
                        onProjectChange(project.id)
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
                NotebookButton("Administrar categorías", onManageCategories, enabled = !busy, style = ActionStyle.Quiet, icon = Glyph.Folder)
            }
            if (categories.isEmpty()) {
                NotebookText("Aún no hay categorías.", role = TextRole.Small, color = notebookColors.secondary)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (category in categories) {
                        CategoryOption(category.name, category.id in selectedCategoryIds, multiple = true, enabled = !busy) {
                            onCategoriesChange(
                                if (category.id in selectedCategoryIds) selectedCategoryIds - category.id
                                else selectedCategoryIds + category.id,
                            )
                        }
                    }
                }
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
