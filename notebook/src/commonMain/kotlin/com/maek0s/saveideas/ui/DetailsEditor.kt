package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.IdeaSection
import com.maek0s.saveideas.domain.ListMarker
import com.maek0s.saveideas.domain.TextEdit
import com.maek0s.saveideas.domain.composeSections
import com.maek0s.saveideas.domain.continueList
import com.maek0s.saveideas.domain.parseSections
import com.maek0s.saveideas.domain.toggleMarker

private val SuggestedSections = listOf("Concepto", "Stack tecnológico", "Ideas de funcionalidades")

/**
 * The content of an idea, written as one note or split into sections. Both views edit the same text, so changing
 * between them loses nothing.
 */
@Composable
internal fun DetailsEditor(details: String, onChange: (String) -> Unit, readOnly: Boolean, compact: Boolean) {
    var sectioned by rememberSaveable { mutableStateOf(parseSections(details).sections.isNotEmpty()) }
    // The list buttons follow the last field that had the focus.
    var activeField by rememberSaveable { mutableStateOf(0) }

    EditorCard("Contenido") {
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CategoryOption("Nota", !sectioned, multiple = false, enabled = !readOnly, fill = false) {
                sectioned = false
                activeField = 0
            }
            CategoryOption("Secciones", sectioned, multiple = false, enabled = !readOnly, fill = false) {
                sectioned = true
                activeField = 0
            }
        }
        if (!sectioned) {
            ListField(
                details, onChange, label = "Detalles", placeholder = "Escribe tu idea…", readOnly = readOnly,
                minLines = if (compact) 3 else 8, active = true, onFocus = {},
            )
        } else {
            val text = parseSections(details)
            fun replace(index: Int, section: IdeaSection) {
                val sections = text.sections.mapIndexed { i, old -> if (i == index) section else old }
                onChange(composeSections(text.copy(sections = sections)))
            }
            ListField(
                text.intro, { onChange(composeSections(text.copy(intro = it))) },
                label = "Introducción", placeholder = "Resume la idea (opcional)", readOnly = readOnly,
                minLines = 2, active = activeField == 0, onFocus = { activeField = 0 },
            )
            text.sections.forEachIndexed { index, section ->
                key(index) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.weight(1f)) {
                                NotebookField(
                                    value = section.title,
                                    onValueChange = { replace(index, section.copy(title = it)) },
                                    label = "Título de la sección ${index + 1}",
                                    placeholder = "Título de la sección",
                                    modifier = Modifier.fillMaxWidth(),
                                    visibleLabel = false,
                                    readOnly = readOnly,
                                    underlined = true,
                                    textRole = TextRole.Card,
                                )
                            }
                            IconAction(
                                Glyph.Close, "Quitar la sección ${section.title} y conservar su texto",
                                {
                                    activeField = 0
                                    onChange(composeSections(text.without(index)))
                                },
                                enabled = !readOnly,
                            )
                        }
                        ListField(
                            section.body, { replace(index, section.copy(body = it)) },
                            label = "Texto de ${section.title.ifBlank { "la sección ${index + 1}" }}",
                            placeholder = "Escribe aquí…", readOnly = readOnly, minLines = 3,
                            active = activeField == index + 1, onFocus = { activeField = index + 1 },
                        )
                    }
                }
            }
            val used = text.sections.map { it.title.trim().lowercase() }
            fun add(title: String) =
                onChange(composeSections(text.copy(sections = text.sections + IdeaSection(title, ""))))
            NotebookText("Añadir sección", role = TextRole.Small, color = notebookColors.secondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (title in SuggestedSections.filterNot { it.lowercase() in used }) {
                    NotebookButton(title, { add(title) }, enabled = !readOnly, style = ActionStyle.Secondary, icon = Glyph.Plus)
                }
                NotebookButton("Otra", { add("Nueva sección") }, enabled = !readOnly, style = ActionStyle.Quiet, icon = Glyph.Plus)
            }
        }
    }
}

/** A multiline field that continues lists on Enter and, while [active], offers to start one. */
@Composable
private fun ListField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
    readOnly: Boolean,
    minLines: Int,
    active: Boolean,
    onFocus: () -> Unit,
) {
    val colors = notebookColors
    var stored by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // The text can change from outside, such as when saving trims it.
    val field = if (stored.text == value) stored else TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val shape = RoundedCornerShape(5.dp)

    fun show(next: TextFieldValue) {
        stored = next
        if (next.text != value) onChange(next.text)
    }
    fun apply(edit: TextEdit) = show(TextFieldValue(edit.text, TextRange(edit.cursor)))
    fun mark(marker: ListMarker) {
        apply(toggleMarker(field.text, field.selection.start, marker))
        focus.requestFocus()
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicTextField(
            value = field,
            onValueChange = { next ->
                val edit = continueList(field.text, next.text, next.selection.start)
                if (edit == null) show(next) else apply(edit)
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                }
                .semantics { contentDescription = label },
            readOnly = readOnly,
            minLines = minLines,
            maxLines = 14,
            textStyle = TextRole.Body.style.copy(color = colors.text),
            cursorBrush = SolidColor(colors.focus),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().clip(shape).background(colors.well)
                        .then(if (focused) Modifier.border(2.dp, colors.focus, shape) else Modifier)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (field.text.isEmpty()) {
                        NotebookText(placeholder, Modifier.clearAndSetSemantics { }, color = colors.secondary)
                    }
                    inner()
                }
            },
        )
        if (active) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                NotebookButton("• Lista", { mark(ListMarker.Bullet) }, enabled = !readOnly, style = ActionStyle.Quiet)
                NotebookButton("☐ Casilla", { mark(ListMarker.Checkbox) }, enabled = !readOnly, style = ActionStyle.Quiet)
            }
        }
    }
}
