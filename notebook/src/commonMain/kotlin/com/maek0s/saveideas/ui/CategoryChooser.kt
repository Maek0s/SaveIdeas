package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ProjectFilter

@Composable
internal fun CategoryFilterScreen(
    categories: List<IdeaCategory>,
    selected: String?,
    busy: Boolean,
    onManage: () -> Unit,
    onSelect: (String?) -> Unit,
    onClose: () -> Unit,
) {
    NotebookScreen("Categorías", onClose, backEnabled = !busy) {
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 700.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NotebookButton("Administrar categorías", onManage, enabled = !busy, style = ActionStyle.Secondary, icon = Glyph.Folder)
                if (categories.isEmpty()) {
                    NotebookText("Aún no hay categorías.", role = TextRole.Small, color = notebookColors.secondary)
                } else {
                    Column(Modifier.selectableGroup()) {
                        NotebookDivider()
                        CategoryOption("Todas las categorías", selected == null, multiple = false, enabled = !busy) {
                            onSelect(null)
                        }
                        NotebookDivider()
                        categories.forEach { category ->
                            CategoryOption(category.name, category.id == selected, multiple = false, enabled = !busy) {
                                onSelect(category.id)
                            }
                            NotebookDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProjectFilterScreen(
    projects: List<IdeaProject>,
    selected: ProjectFilter,
    busy: Boolean,
    onManage: () -> Unit,
    onSelect: (ProjectFilter) -> Unit,
    onClose: () -> Unit,
) {
    NotebookScreen("Proyectos", onClose, backEnabled = !busy) {
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 700.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NotebookButton("Administrar proyectos", onManage, enabled = !busy, style = ActionStyle.Secondary, icon = Glyph.Folder)
                if (projects.isEmpty()) {
                    NotebookText(
                        "Aún no hay proyectos. Crea uno para agrupar sus ideas.",
                        role = TextRole.Small, color = notebookColors.secondary,
                    )
                } else {
                    Column(Modifier.selectableGroup()) {
                        NotebookDivider()
                        CategoryOption("Todas las ideas", selected == ProjectFilter.All, multiple = false, enabled = !busy) {
                            onSelect(ProjectFilter.All)
                        }
                        NotebookDivider()
                        CategoryOption("Sin proyecto", selected == ProjectFilter.Unassigned, multiple = false, enabled = !busy) {
                            onSelect(ProjectFilter.Unassigned)
                        }
                        NotebookDivider()
                        projects.forEach { project ->
                            val option = ProjectFilter.Only(project.id)
                            CategoryOption(project.name, selected == option, multiple = false, enabled = !busy) {
                                onSelect(option)
                            }
                            NotebookDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CategoryOption(
    label: String,
    selected: Boolean,
    multiple: Boolean,
    enabled: Boolean,
    fill: Boolean = !multiple,
    onClick: () -> Unit,
) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val shape = RoundedCornerShape(5.dp)
    val markerShape = if (multiple) RoundedCornerShape(4.dp) else CircleShape
    val input = if (multiple) {
        Modifier.toggleable(selected, interactions, indication = null, enabled = enabled, role = Role.Checkbox) { onClick() }
    } else {
        Modifier.selectable(selected, interactions, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    }
    val width = if (fill) Modifier.fillMaxWidth() else Modifier.widthIn(max = 320.dp)
    Row(
        width.heightIn(min = 48.dp).clip(shape).background(when {
            pressed -> colors.press
            selected -> colors.brandSubtle
            hovered -> colors.hover
            else -> Color.Transparent
        }).then(if (focused) Modifier.border(2.dp, colors.focus, shape) else Modifier)
            .then(input).then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(20.dp).clip(markerShape).background(if (selected && multiple) colors.brand else Color.Transparent)
                .border(1.dp, if (selected) colors.brand else colors.fieldLine, markerShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected && multiple) {
                Mark(Glyph.Check, colors.onBrand, Modifier.size(16.dp))
            } else if (selected) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(colors.brand))
            }
        }
        NotebookText(label, Modifier.weight(1f, fill = fill), role = TextRole.Action)
    }
}

@Composable
internal fun CategoryChips(names: List<String>, limit: Int = names.size) {
    if (names.isEmpty()) return
    val colors = notebookColors
    val labels = names.take(limit).toMutableList()
    if (names.size > limit) labels.add("+${names.size - limit}")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { label ->
            NotebookText(
                label,
                Modifier.clip(RoundedCornerShape(5.dp)).background(colors.brandSubtle).padding(horizontal = 8.dp, vertical = 4.dp),
                role = TextRole.Caption,
                color = colors.brandText,
                maxLines = 1,
            )
        }
    }
}
