package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Buttons, fields and options share their corners. */
internal val ControlShape = RoundedCornerShape(12.dp)

internal enum class ActionStyle { Primary, Secondary, Destructive, Quiet }

/** What a [NotebookField] holds, which decides its keyboard and whether it is hidden. */
internal enum class FieldKind { Text, Address, Secret }

@Composable
internal fun NotebookButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: ActionStyle = ActionStyle.Primary,
    icon: Glyph? = null,
) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val shape = ControlShape
    val background = when {
        !enabled -> colors.well
        style == ActionStyle.Primary -> when {
            pressed -> colors.brandPress
            hovered -> colors.brandHover
            else -> colors.brand
        }
        style == ActionStyle.Destructive && (pressed || hovered) -> colors.dangerSurface
        pressed -> colors.press
        hovered -> colors.hover
        style == ActionStyle.Quiet -> Color.Transparent
        else -> colors.panel
    }
    val foreground = when {
        !enabled -> colors.secondary
        style == ActionStyle.Primary -> colors.onBrand
        style == ActionStyle.Destructive -> colors.danger
        else -> colors.text
    }
    val outline = when {
        focused && style == ActionStyle.Primary -> foreground
        focused -> colors.focus
        style == ActionStyle.Secondary -> colors.fieldLine
        else -> Color.Transparent
    }

    Row(
        modifier.heightIn(min = 48.dp).clip(shape).background(background)
            .then(if (outline == Color.Transparent) Modifier else Modifier.border(if (focused) 2.dp else 1.dp, outline, shape))
            .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Mark(icon, foreground, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        NotebookText(label, role = TextRole.Action, color = foreground)
    }
}

@Composable
internal fun IconAction(
    icon: Glyph,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    checked: Boolean? = null,
    tint: Color? = null,
    filled: Boolean = checked == true,
) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val shape = ControlShape
    val interaction = if (checked == null) {
        Modifier.clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(checked, interactionSource = interactions, indication = null, enabled = enabled, role = Role.Checkbox) { onClick() }
    }

    Box(
        modifier.size(48.dp).clip(shape)
            .background(when {
                pressed -> colors.press
                hovered -> colors.hover
                else -> Color.Transparent
            })
            .then(if (focused) Modifier.border(2.dp, colors.focus, shape) else Modifier)
            .semantics { contentDescription = label }
            .then(interaction)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val color = if (checked == true && enabled) colors.brandText else tint ?: colors.secondary
        Mark(icon, color, filled = filled)
    }
}

@Composable
internal fun NotebookField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    visibleLabel: Boolean = true,
    hint: String? = null,
    issue: String? = null,
    readOnly: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = minLines,
    leading: Glyph? = null,
    onClear: (() -> Unit)? = null,
    underlined: Boolean = false,
    textRole: TextRole = TextRole.Body,
    kind: FieldKind = FieldKind.Text,
    framed: Boolean = true,
) {
    val colors = notebookColors
    var focused by remember { mutableStateOf(false) }
    // A text that is already there is continued from its end.
    var edited by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val field = if (edited.text == value) edited else edited.copy(text = value)
    val shape = ControlShape
    val outline = when {
        issue != null -> colors.danger
        focused -> colors.focus
        framed -> colors.fieldLine
        else -> Color.Transparent
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (visibleLabel) NotebookText(label, Modifier.clearAndSetSemantics { }, role = TextRole.Action)

        BasicTextField(
            value = field,
            onValueChange = { typed ->
                edited = typed
                if (typed.text != value) onValueChange(typed.text)
            },
            modifier = modifier.onFocusChanged { focused = it.isFocused }.semantics(mergeDescendants = true) {
                contentDescription = label
                if (issue != null) error(issue)
                if (kind == FieldKind.Secret) password()
            },
            readOnly = readOnly,
            singleLine = maxLines == 1,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = textRole.style.copy(color = colors.text),
            cursorBrush = SolidColor(colors.focus),
            keyboardOptions = when (kind) {
                FieldKind.Text -> KeyboardOptions(
                    capitalization = if (visibleLabel || underlined) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                )
                FieldKind.Address -> exactTextKeyboard(KeyboardType.Uri)
                FieldKind.Secret -> exactTextKeyboard(KeyboardType.Password)
            },
            visualTransformation = if (kind == FieldKind.Secret) PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox = { inner ->
                Column {
                    val frame = if (underlined) Modifier else {
                        Modifier.clip(shape).background(colors.panel).border(if (focused) 2.dp else 1.dp, outline, shape)
                            .padding(start = 12.dp, end = if (onClear == null) 12.dp else 1.dp)
                    }
                    Row(
                        frame.heightIn(min = 48.dp),
                        verticalAlignment = if (maxLines == 1) Alignment.CenterVertically else Alignment.Top,
                    ) {
                        if (leading != null) {
                            Mark(leading, colors.secondary, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            if (value.isEmpty()) {
                                NotebookText(
                                    placeholder, Modifier.clearAndSetSemantics { }, role = textRole,
                                    color = colors.secondary, maxLines = if (maxLines == 1) 1 else 2,
                                )
                            }
                            inner()
                        }
                        if (onClear != null) IconAction(Glyph.Close, "Limpiar búsqueda", onClear)
                    }
                    if (underlined) {
                        Spacer(Modifier.fillMaxWidth().height(if (focused) 2.dp else 1.dp)
                            .background(if (focused || issue != null) outline else colors.line))
                    }
                }
            },
        )
        val note = issue ?: hint
        if (note != null) {
            NotebookText(note, role = TextRole.Small, color = if (issue == null) colors.secondary else colors.danger)
        }
    }
}

/** A keyboard that leaves what is typed untouched. */
private fun exactTextKeyboard(type: KeyboardType) =
    KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = type)

@Composable
internal fun NotebookDivider() {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(notebookColors.line))
}
