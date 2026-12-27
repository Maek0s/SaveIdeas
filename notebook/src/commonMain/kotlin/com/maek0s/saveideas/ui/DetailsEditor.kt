package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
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

/**
 * The content of an idea, written as one note or split into sections. Both views edit the same text, so changing
 * between them loses nothing. [sectionTitles] are the ones the user wants at hand. [onDictate] is null where there is
 * no dictation.
 */
@Composable
internal fun DetailsEditor(
    details: String,
    onChange: (String) -> Unit,
    sectionTitles: List<String>,
    readOnly: Boolean,
    compact: Boolean,
    onDictate: (() -> Unit)? = null,
) {
    var sectioned by rememberSaveable { mutableStateOf(parseSections(details).sections.isNotEmpty()) }
    // The list buttons follow the last field that had the focus.
    var activeField by rememberSaveable { mutableStateOf(0) }
    // The section just added, whose title is the next thing to write.
    var added by remember { mutableStateOf<Int?>(null) }
    val text = if (sectioned) parseSections(details) else null
    fun change(sections: List<IdeaSection>) { text?.let { onChange(composeSections(it.copy(sections = sections))) } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ListField(
            text?.intro ?: details,
            { onChange(if (text == null) it else composeSections(text.copy(intro = it))) },
            label = if (text == null) "Detalles" else "Introducción",
            placeholder = if (text == null) "Escribe tu idea…" else "Resume la idea (opcional)",
            readOnly = readOnly,
            minLines = if (text != null) 2 else if (compact) 3 else 9,
            active = activeField == 0, onFocus = { activeField = 0 },
        ) {
            if (onDictate != null) IconAction(Glyph.Microphone, "Dictar", onDictate, enabled = !readOnly)
            ViewSwitch(sectioned, !readOnly) {
                sectioned = it
                activeField = 0
            }
        }
        if (text != null) {
            text.sections.forEachIndexed { index, section ->
                fun replace(changed: IdeaSection) = change(text.sections.mapIndexed { i, old -> if (i == index) changed else old })
                key(index) {
                    val titleFocus = remember { FocusRequester() }
                    LaunchedEffect(added) {
                        if (added == index) {
                            titleFocus.requestFocus()
                            added = null
                        }
                    }
                    ListField(
                        section.body, { replace(section.copy(body = it)) },
                        label = "Texto de ${section.title.ifBlank { "la sección ${index + 1}" }}",
                        placeholder = "Escribe aquí…", readOnly = readOnly, minLines = 3,
                        active = activeField == index + 1, onFocus = { activeField = index + 1 },
                        header = {
                            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp)) {
                                Box(Modifier.weight(1f)) {
                                    NotebookField(
                                        value = section.title,
                                        onValueChange = { replace(section.copy(title = it)) },
                                        label = "Título de la sección ${index + 1}",
                                        placeholder = "Título de la sección",
                                        modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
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
                        },
                    )
                }
            }
            fun add(title: String) {
                if (title.isEmpty()) added = text.sections.size
                change(text.sections + IdeaSection(title, ""))
            }
            val used = text.sections.map { it.title.trim().lowercase() }
            Chips {
                ActionChip("Añadir sección", Glyph.Plus, enabled = !readOnly) { add("") }
                for (title in sectionTitles.filterNot { it.lowercase() in used }) {
                    ActionChip(title, Glyph.Plus, enabled = !readOnly, description = "Añadir la sección $title") { add(title) }
                }
            }
        }
    }
}

/** Two icons to change between one note and sections. */
@Composable
private fun ViewSwitch(sectioned: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val colors = notebookColors
    Row(Modifier.selectableGroup().clip(ControlShape).background(colors.well)) {
        for (option in listOf(false, true)) {
            val selected = option == sectioned
            val interactions = remember { MutableInteractionSource() }
            val focused by interactions.collectIsFocusedAsState()
            val hovered by interactions.collectIsHoveredAsState()
            Box(
                Modifier.size(width = 48.dp, height = 40.dp).clip(ControlShape)
                    .background(if (selected) colors.brandSubtle else if (hovered) colors.press else Color.Transparent)
                    .then(if (focused) Modifier.border(2.dp, colors.focus, ControlShape) else Modifier)
                    .semantics { contentDescription = if (option) "Dividir en secciones" else "Una sola nota" }
                    .selectable(selected, interactions, indication = null, enabled = enabled, role = Role.RadioButton) { onChange(option) }
                    .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier),
                contentAlignment = Alignment.Center,
            ) { Mark(if (option) Glyph.Sections else Glyph.Note, if (selected) colors.brandText else colors.secondary) }
        }
    }
}

/**
 * A sheet to write on that continues lists on Enter and, while [active], offers to start one. [header] goes above
 * the text and [tools] at the end of the line below it.
 */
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
    header: @Composable () -> Unit = {},
    tools: (@Composable () -> Unit)? = null,
) {
    val colors = notebookColors
    var stored by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // The text can change from outside, such as when saving trims it.
    val field = if (stored.text == value) stored else TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val shape = RoundedCornerShape(16.dp)

    fun show(next: TextFieldValue) {
        stored = next
        if (next.text != value) onChange(next.text)
    }
    fun apply(edit: TextEdit) = show(TextFieldValue(edit.text, TextRange(edit.cursor)))
    fun mark(marker: ListMarker) {
        apply(toggleMarker(field.text, field.selection.start, marker))
        focus.requestFocus()
    }

    Column(
        Modifier.fillMaxWidth().clip(shape).background(colors.panel)
            .border(2.dp, if (focused) colors.focus else Color.Transparent, shape),
    ) {
        header()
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
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                    if (field.text.isEmpty()) {
                        NotebookText(placeholder, Modifier.clearAndSetSemantics { }, color = colors.secondary)
                    }
                    inner()
                }
            },
        )
        if (active || tools != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active) {
                    IconAction(Glyph.Bullets, "Lista", { mark(ListMarker.Bullet) }, enabled = !readOnly)
                    IconAction(Glyph.Checkbox, "Casilla", { mark(ListMarker.Checkbox) }, enabled = !readOnly)
                }
                Spacer(Modifier.weight(1f))
                tools?.invoke()
            }
        }
    }
}
