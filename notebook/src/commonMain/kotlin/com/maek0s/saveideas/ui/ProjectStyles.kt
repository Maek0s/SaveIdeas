package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.ProjectColor
import com.maek0s.saveideas.domain.ProjectIcon
import com.maek0s.saveideas.domain.ProjectStyle

internal val ProjectIcon.glyph: Glyph
    get() = when (this) {
        ProjectIcon.Phone -> Glyph.Phone
        ProjectIcon.Computer -> Glyph.Computer
        ProjectIcon.Web -> Glyph.Globe
        ProjectIcon.Code -> Glyph.Code
        ProjectIcon.Tools -> Glyph.Tools
        ProjectIcon.Calculator -> Glyph.Calculator
        ProjectIcon.Game -> Glyph.Game
        ProjectIcon.Book -> Glyph.Book
        ProjectIcon.Music -> Glyph.Music
        ProjectIcon.Camera -> Glyph.Camera
        ProjectIcon.Cart -> Glyph.Cart
        ProjectIcon.Home -> Glyph.Home
    }

private val ProjectIcon.label: String
    get() = when (this) {
        ProjectIcon.Phone -> "Móvil"
        ProjectIcon.Computer -> "Ordenador"
        ProjectIcon.Web -> "Web"
        ProjectIcon.Code -> "Código"
        ProjectIcon.Tools -> "Herramientas"
        ProjectIcon.Calculator -> "Calculadora"
        ProjectIcon.Game -> "Juego"
        ProjectIcon.Book -> "Libro"
        ProjectIcon.Music -> "Música"
        ProjectIcon.Camera -> "Cámara"
        ProjectIcon.Cart -> "Compras"
        ProjectIcon.Home -> "Casa"
    }

private val ProjectColor.label: String
    get() = when (this) {
        ProjectColor.Terracotta -> "Terracota"
        ProjectColor.Violet -> "Violeta"
        ProjectColor.Pink -> "Rosa"
        ProjectColor.Olive -> "Verde oliva"
        ProjectColor.Teal -> "Turquesa"
        ProjectColor.Brown -> "Marrón"
        ProjectColor.Purple -> "Morado"
    }

/** Chooses the icon and the color of a project. */
@Composable
internal fun ProjectStylePicker(style: ProjectStyle, enabled: Boolean, onChange: (ProjectStyle) -> Unit) {
    val colors = notebookColors
    val ink = style.color?.let(colors::ink) ?: Ink(colors.brandText, colors.brandSubtle)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotebookText("Icono", Modifier.semantics { heading() }, role = TextRole.Card)
        Chips(Modifier.selectableGroup()) {
            FilterChip("Ninguno", style.icon == null, enabled) { onChange(style.copy(icon = null)) }
            for (icon in ProjectIcon.entries) {
                val selected = icon == style.icon
                StyleOption("Icono: ${icon.label}", selected, enabled, if (selected) ink.surface else colors.well, {
                    onChange(style.copy(icon = icon))
                }) { Mark(icon.glyph, if (selected) ink.text else colors.text) }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotebookText("Color", Modifier.semantics { heading() }, role = TextRole.Card)
        Chips(Modifier.selectableGroup()) {
            FilterChip("Automático", style.color == null, enabled) { onChange(style.copy(color = null)) }
            for (color in ProjectColor.entries) {
                val option = colors.ink(color)
                val selected = color == style.color
                StyleOption("Color: ${color.label}", selected, enabled, option.surface, {
                    onChange(style.copy(color = color))
                }) {
                    if (selected) Mark(Glyph.Check, option.text)
                    else Box(Modifier.size(14.dp).clip(CircleShape).background(option.text))
                }
            }
        }
    }
}

@Composable
private fun StyleOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    background: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val outline = when {
        focused -> colors.text
        selected -> colors.brandText
        else -> Color.Transparent
    }
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(background).border(2.dp, outline, CircleShape)
            .semantics { contentDescription = label }
            .selectable(selected, interactions, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}
