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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ProjectFilter
import com.maek0s.saveideas.domain.previewText
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Title and hint for a list where no idea passes the filters; [anyCompleted] is whether a completed one does. */
internal fun emptyNotebookTexts(
    searching: Boolean,
    favorites: Boolean,
    categoryFiltered: Boolean,
    project: ProjectFilter,
    completedView: Boolean,
    anyCompleted: Boolean,
    unfinishedOnly: Boolean = false,
    sentOnly: Boolean = false,
): Pair<String, String> = when {
    searching -> "No hay coincidencias" to "Prueba con otro término."
    sentOnly -> "No hay ideas en desarrollo en esta vista" to "Quita el filtro para ver las demás."
    unfinishedOnly -> "No hay ideas por terminar en esta vista" to "Quita el filtro para ver las demás."
    categoryFiltered -> "No hay ideas en esta vista" to "Cambia el filtro o asigna esta categoría a una idea."
    project != ProjectFilter.All -> "No hay ideas en esta vista" to when {
        !completedView -> "Pulsa Nueva idea para añadir la primera aquí."
        project == ProjectFilter.Unassigned -> "Aquí verás las ideas sin proyecto que completes."
        else -> "Aquí verás las ideas de este proyecto que completes."
    }
    favorites -> "Aún no tienes favoritas" to "Marca con una estrella las ideas que quieras tener a mano."
    completedView -> "No hay ideas completadas" to "Abre una idea y pulsa Completar idea."
    anyCompleted -> "No tienes ideas pendientes" to "Pulsa Nueva idea para apuntar otra."
    else -> "Todavía no hay ideas" to "Pulsa Nueva idea para empezar."
}

@Composable
internal fun EmptyNotebook(title: String, hint: String) {
    val colors = notebookColors
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StillMascot(Modifier.padding(bottom = 10.dp).size(96.dp))
        NotebookText(title, role = TextRole.Card, align = TextAlign.Center)
        NotebookText(hint, role = TextRole.Small, color = colors.secondary, align = TextAlign.Center)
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

/** A full-width row that acts as one button and answers inside [shape]. */
@Composable
internal fun Modifier.actionRow(enabled: Boolean, clickLabel: String, shape: Shape, onClick: () -> Unit): Modifier {
    val interactions = remember { MutableInteractionSource() }
    return fillMaxWidth().then(answer(interactions, shape)).then(action(interactions, enabled, clickLabel, onClick))
}

/** Shows that [interactions] is focused, pressed or under the pointer. */
@Composable
private fun answer(interactions: MutableInteractionSource, shape: Shape): Modifier {
    val colors = notebookColors
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val background = when {
        pressed -> colors.press
        hovered -> colors.hover
        else -> Color.Transparent
    }
    return Modifier.background(background, shape)
        .then(if (focused) Modifier.border(2.dp, colors.focus, shape) else Modifier)
}

private fun action(interactions: MutableInteractionSource, enabled: Boolean, clickLabel: String, onClick: () -> Unit) =
    Modifier.clickable(
        interactionSource = interactions, indication = null, enabled = enabled,
        role = Role.Button, onClickLabel = clickLabel, onClick = onClick,
    ).then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)

private val CardShape = RoundedCornerShape(16.dp)
private val TabShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)

/** An idea as a sheet of the notebook: its project sticks out above it, like the tab of a divider. */
@Composable
internal fun IdeaCard(
    idea: Idea,
    categories: List<String>,
    enabled: Boolean,
    onOpen: () -> Unit,
    onFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    project: IdeaProject? = null,
    projectInk: Ink? = null,
    delivery: Delivery? = null,
    /** Null when there is nothing to send nor to see. */
    onDevelopment: (() -> Unit)? = null,
) {
    val colors = notebookColors
    val date = remember(idea.updatedAt, idea.completion) { ideaDate(idea) }
    val preview = remember(idea.details) { previewText(idea.details) }
    val interactions = remember { MutableInteractionSource() }

    Column(modifier.fillMaxWidth().then(action(interactions, enabled, "Editar idea", onOpen))) {
        if (project != null && projectInk != null) {
            Row(
                Modifier.padding(start = 16.dp, end = 64.dp).clip(TabShape).background(projectInk.surface)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                project.icon?.let { Mark(it.glyph, projectInk.text, Modifier.size(14.dp)) }
                NotebookText(project.name, role = TextRole.Caption, color = projectInk.text, maxLines = 1)
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(CardShape).background(colors.panel).then(answer(interactions, CardShape))
                .padding(start = 16.dp, top = 6.dp, bottom = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NotebookText(idea.title, role = TextRole.Card, maxLines = 2)
                if (preview.isNotEmpty()) {
                    NotebookText(preview, role = TextRole.Small, color = colors.secondary, maxLines = 2)
                }
                FlowRow(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (idea.unfinished) Badge("Por terminar", colors.unfinished)
                    when {
                        idea.completion != null -> Unit
                        delivery == Delivery.Sending -> Badge("Enviando…", colors.development)
                        visibleFailure(idea.unconfirmedSendAt != null, delivery) != null ->
                            Badge("Envío sin completar", Ink(colors.danger, colors.dangerSurface))
                        idea.submission != null -> Badge(developmentLabel(idea), developmentInk(idea, colors))
                    }
                    if (idea.answer != null && idea.completion == null) Badge("Claude respondió", colors.development)
                    idea.remindAt?.let { Badge(reminderMoment(it), Ink(colors.text, colors.well), Glyph.Bell) }
                    for (category in categories) Badge(category, Ink(colors.secondary, colors.well))
                    NotebookText(date, role = TextRole.Caption, color = colors.secondary)
                }
            }
            Column {
                if (idea.completion == null) {
                    IconAction(Glyph.Star, "Favorita: ${idea.title}", onFavorite, enabled = enabled, checked = idea.favorite)
                }
                if (onDevelopment != null) {
                    val sent = idea.submission != null
                    val testing = idea.progress?.stage == DevelopmentStage.Testing
                    IconAction(
                        when {
                            // A completed idea cannot be sent: the button only shows how it went.
                            idea.completion != null -> Glyph.Link
                            testing -> Glyph.Checkbox
                            else -> Glyph.Send
                        },
                        "${if (sent) "Ver el desarrollo de" else "Enviar a desarrollo"}: ${idea.title}", onDevelopment,
                        enabled = enabled, tint = if (sent) developmentInk(idea, colors).text else null,
                        filled = sent && !testing && idea.completion == null,
                    )
                }
            }
        }
    }
}

@Composable
private fun Badge(label: String, ink: Ink, icon: Glyph? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(7.dp)).background(ink.surface).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Mark(icon, ink.text, Modifier.size(13.dp))
        NotebookText(label, role = TextRole.Caption, color = ink.text, maxLines = 1)
    }
}

/** The name above the ideas of a project in the divided list; null is for those without one. */
@Composable
internal fun ProjectHeading(project: IdeaProject?, ink: Ink?, count: Int) {
    val colors = notebookColors
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Mark(project?.icon?.glyph ?: Glyph.Folder, ink?.text ?: colors.secondary, Modifier.size(18.dp))
        NotebookText(
            project?.name ?: "Sin proyecto", Modifier.weight(1f, fill = false),
            role = TextRole.Card, color = ink?.text ?: colors.text, maxLines = 1,
        )
        NotebookText(count.toString(), role = TextRole.Small, color = colors.secondary)
    }
}

/** The end of the pending list: how many completed ideas pass the filters and the way to them. */
@Composable
internal fun CompletedRow(count: Int, enabled: Boolean, onOpen: () -> Unit) {
    val colors = notebookColors
    Row(
        Modifier.actionRow(enabled, "Ver las ideas completadas", CardShape, onOpen)
            .border(1.dp, colors.line, CardShape).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Mark(Glyph.Check, colors.brandText)
        NotebookText("Completadas", role = TextRole.Card)
        NotebookText(count.toString(), role = TextRole.Small, color = colors.secondary)
        Spacer(Modifier.weight(1f))
        Mark(Glyph.Forward)
    }
}
