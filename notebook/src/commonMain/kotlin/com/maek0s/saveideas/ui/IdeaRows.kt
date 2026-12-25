package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.Idea
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun EmptyNotebook(searching: Boolean, favorites: Boolean, categoryFiltered: Boolean, projectFiltered: Boolean = false) {
    val title = when {
        searching -> "No hay coincidencias"
        categoryFiltered || projectFiltered -> "No hay ideas en esta vista"
        favorites -> "Aún no tienes favoritas"
        else -> "Todavía no hay ideas"
    }
    val hint = when {
        searching -> "Prueba con otro término."
        categoryFiltered -> "Cambia el filtro o asigna esta categoría a una idea."
        projectFiltered -> "Pulsa Nueva idea para añadir la primera aquí."
        favorites -> "Marca con una estrella las ideas que quieras tener a mano."
        else -> "Pulsa Nueva idea para empezar."
    }
    Column(Modifier.padding(vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        NotebookText(title, role = TextRole.Card)
        NotebookText(hint, role = TextRole.Small, color = notebookColors.secondary)
    }
}

/** "24/12/2026", in the device's time zone. */
internal fun shortDate(millis: Long): String {
    val local = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${local.day}/${local.month.ordinal + 1}/${local.year}"
}

@Composable
internal fun IdeaRow(
    idea: Idea,
    categories: List<String>,
    enabled: Boolean,
    onOpen: () -> Unit,
    onFavorite: () -> Unit,
    project: String? = null,
) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val date = remember(idea.updatedAt) { shortDate(idea.updatedAt) }

    Row(
        Modifier.fillMaxWidth().background(when {
            pressed -> colors.press
            hovered -> colors.hover
            else -> Color.Transparent
        }).then(if (focused) Modifier.border(2.dp, colors.focus) else Modifier)
            .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClickLabel = "Editar idea", onClick = onOpen)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .padding(start = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NotebookText(idea.title, role = TextRole.Card, maxLines = 2)
            if (idea.details.isNotBlank()) {
                NotebookText(idea.details, role = TextRole.Small, color = colors.secondary, maxLines = 2)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                NotebookText(date, role = TextRole.Caption, color = colors.secondary)
                if (idea.submission != null) {
                    NotebookText("En desarrollo", role = TextRole.Caption, color = colors.brandText, maxLines = 1)
                }
                idea.remindAt?.let { remindAt ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Mark(Glyph.Bell, colors.brandText, Modifier.size(13.dp))
                        NotebookText(reminderMoment(remindAt), role = TextRole.Caption, color = colors.brandText, maxLines = 1)
                    }
                }
                if (project != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Mark(Glyph.Folder, colors.secondary, Modifier.size(13.dp))
                        NotebookText(project, role = TextRole.Caption, color = colors.secondary, maxLines = 1)
                    }
                }
                if (categories.isNotEmpty()) {
                    NotebookText(categories.joinToString(" · "), role = TextRole.Caption, color = colors.brandText, maxLines = 1)
                }
            }
        }
        IconAction(Glyph.Star, "Favorita: ${idea.title}", onFavorite, enabled = enabled, checked = idea.favorite)
    }
    NotebookDivider()
}
