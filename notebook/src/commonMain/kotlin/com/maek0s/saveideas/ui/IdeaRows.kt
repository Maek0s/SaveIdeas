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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Shown when no idea passes the filters; [anyCompleted] is whether a completed one does. */
@Composable
internal fun EmptyNotebook(
    searching: Boolean,
    favorites: Boolean,
    categoryFiltered: Boolean,
    projectFiltered: Boolean,
    completedView: Boolean,
    anyCompleted: Boolean,
) {
    val title = when {
        searching -> "No hay coincidencias"
        categoryFiltered || projectFiltered -> "No hay ideas en esta vista"
        favorites -> "Aún no tienes favoritas"
        completedView -> "No hay ideas completadas"
        anyCompleted -> "No tienes ideas pendientes"
        else -> "Todavía no hay ideas"
    }
    val hint = when {
        searching -> "Prueba con otro término."
        categoryFiltered -> "Cambia el filtro o asigna esta categoría a una idea."
        projectFiltered && completedView -> "Aquí verás las ideas de este proyecto que completes."
        projectFiltered -> "Pulsa Nueva idea para añadir la primera aquí."
        favorites -> "Marca con una estrella las ideas que quieras tener a mano."
        completedView -> "Abre una idea y pulsa Completar idea."
        anyCompleted -> "Pulsa Nueva idea para apuntar otra."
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

private fun completedOn(completion: IdeaCompletion) = "Completada el ${shortDate(completion.completedAt)}"

/** The date under an idea in the list: when it was completed or, while pending, when it was last edited. */
internal fun ideaDate(idea: Idea): String = idea.completion?.let(::completedOn) ?: shortDate(idea.updatedAt)

/** When and how the idea was completed. */
internal fun completionText(completion: IdeaCompletion): String =
    completedOn(completion) + if (completion.proposalUrl != null) " · Cambios aceptados en GitHub" else ""

/** A full-width row that acts as one button. */
@Composable
private fun Modifier.actionRow(enabled: Boolean, clickLabel: String, onClick: () -> Unit): Modifier {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()

    return fillMaxWidth().background(when {
        pressed -> colors.press
        hovered -> colors.hover
        else -> Color.Transparent
    }).then(if (focused) Modifier.border(2.dp, colors.focus) else Modifier)
        .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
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
    val date = remember(idea.updatedAt, idea.completion) { ideaDate(idea) }

    Row(
        Modifier.actionRow(enabled, "Editar idea", onOpen).padding(start = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NotebookText(idea.title, role = TextRole.Card, maxLines = 2)
            if (idea.details.isNotBlank()) {
                NotebookText(idea.details, role = TextRole.Small, color = colors.secondary, maxLines = 2)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                NotebookText(date, role = TextRole.Caption, color = colors.secondary)
                if (idea.submission != null && idea.completion == null) {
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

/** The end of the pending list: how many completed ideas pass the filters and the way to them. */
@Composable
internal fun CompletedRow(count: Int, enabled: Boolean, onOpen: () -> Unit) {
    val colors = notebookColors
    Row(
        Modifier.actionRow(enabled, "Ver las ideas completadas", onOpen).heightIn(min = 48.dp)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NotebookText("Completadas", role = TextRole.Card)
        NotebookText(count.toString(), role = TextRole.Small, color = colors.secondary)
        Spacer(Modifier.weight(1f))
        NotebookText("›", Modifier.clearAndSetSemantics { }, role = TextRole.Card, color = colors.secondary)
    }
}
