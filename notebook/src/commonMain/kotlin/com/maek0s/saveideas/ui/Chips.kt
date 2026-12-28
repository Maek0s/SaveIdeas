package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun Chips(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Options and the way to edit them; with [single], one of them is always chosen. */
@Composable
internal fun FilterGroup(
    title: String,
    manageLabel: String,
    enabled: Boolean,
    onManage: () -> Unit,
    single: Boolean = true,
    options: @Composable FlowRowScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NotebookText(title, Modifier.weight(1f).semantics { heading() }, role = TextRole.Card)
            IconAction(Glyph.Edit, manageLabel, onManage, enabled = enabled)
        }
        Chips(if (single) Modifier.selectableGroup() else Modifier, options)
    }
}

/** The color of [dot] goes to the [icon] when there is one. */
@Composable
internal fun FilterChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    icon: Glyph? = null,
    dot: Color? = null,
    multiple: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val content = if (selected) colors.onBrand else colors.text
    ChipFrame(
        interactions, if (selected) colors.brand else colors.well, enabled,
        if (multiple) {
            Modifier.toggleable(selected, interactions, indication = null, enabled = enabled, role = Role.Checkbox) { onClick() }
        } else {
            Modifier.selectable(selected, interactions, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        },
    ) {
        if (icon != null) Mark(icon, if (selected) content else dot ?: content, Modifier.size(16.dp), filled = selected)
        else if (dot != null) Box(Modifier.size(10.dp).clip(CircleShape).background(if (selected) content else dot))
        NotebookText(label, role = TextRole.Action, color = content, maxLines = 1)
    }
}

@Composable
internal fun RemovableChip(label: String, ink: Ink? = null, onRemove: () -> Unit) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val content = ink?.text ?: colors.brandText
    ChipFrame(
        interactions, ink?.surface ?: colors.brandSubtle, true,
        Modifier.semantics(mergeDescendants = true) { contentDescription = "Quitar filtro: $label" }
            .clickable(interactions, indication = null, role = Role.Button, onClick = onRemove),
    ) {
        NotebookText(label, Modifier.weight(1f, fill = false).clearAndSetSemantics { }, role = TextRole.Action, color = content, maxLines = 1)
        Mark(Glyph.Close, content, Modifier.size(16.dp))
    }
}

/** A chip that does something; without [label] it only shows its icon. With [open] it opens and closes its options, and says which it is. */
@Composable
internal fun ActionChip(
    label: String?,
    icon: Glyph,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    ink: Ink? = null,
    open: Boolean? = null,
    description: String = label.orEmpty(),
    onClick: () -> Unit,
) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val content = ink?.text ?: colors.text
    ChipFrame(
        interactions, ink?.surface ?: colors.panel, enabled,
        modifier.semantics(mergeDescendants = true) {
            contentDescription = description
            if (open != null) stateDescription = if (open) "Abierto" else "Cerrado"
        }.clickable(interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        marked = open == true,
    ) {
        Mark(icon, content, Modifier.size(16.dp))
        if (label != null) {
            NotebookText(label, Modifier.weight(1f, fill = false).clearAndSetSemantics { }, role = TextRole.Action, color = content, maxLines = 1)
        }
    }
}

@Composable
private fun ChipFrame(
    interactions: MutableInteractionSource,
    background: Color,
    enabled: Boolean,
    input: Modifier,
    marked: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = notebookColors
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    // The outline also works over a chosen option, whose background has the color of the focus.
    val outline = when {
        focused -> colors.text
        marked -> colors.brandText
        pressed || hovered -> colors.fieldLine
        else -> Color.Transparent
    }
    Row(
        Modifier.heightIn(min = 40.dp).widthIn(max = 280.dp).clip(CircleShape).background(background)
            .border(2.dp, outline, CircleShape).then(input)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}
