package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft

private enum class Confirmation { Discard, Delete }

@Composable
internal fun IdeaEditor(
    idea: Idea?,
    busy: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (IdeaDraft) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val initialTags = idea?.tags?.joinToString(", ").orEmpty()
    var title by rememberSaveable { mutableStateOf(idea?.title.orEmpty()) }
    var details by rememberSaveable { mutableStateOf(idea?.details.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(initialTags) }
    var titleError by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<Confirmation?>(null) }
    val titleFocus = remember { FocusRequester() }
    val close = {
        when {
            busy -> Unit
            confirm != null -> confirm = null
            title != idea?.title.orEmpty() || details != idea?.details.orEmpty() || tags != initialTags -> confirm = Confirmation.Discard
            else -> onClose()
        }
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(12.dp).widthIn(max = 590.dp).fillMaxWidth().imePadding(),
            shape = RoundedCornerShape(20.dp), tonalElevation = 4.dp,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    val heading = when (confirm) {
                        Confirmation.Delete -> "¿Eliminar esta idea?"
                        Confirmation.Discard -> "¿Descartar los cambios?"
                        null -> if (idea == null) "Nueva idea" else "Editar idea"
                    }
                    Text(heading, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                    IconButton(onClick = close, enabled = !busy, modifier = Modifier.size(48.dp).semantics { contentDescription = "Cerrar editor" }) {
                        Mark(Glyph.Close)
                    }
                }

                if (confirm == null) {
                    OutlinedTextField(
                        title, { if (it.length <= 140) { title = it; titleError = false } },
                        Modifier.fillMaxWidth().focusRequester(titleFocus), label = { Text("Título (obligatorio)") },
                        placeholder = { Text("Dale un nombre a tu idea") }, singleLine = true, readOnly = busy,
                        isError = titleError, supportingText = if (titleError) { { Text("Escribe un título para guardar la idea.") } } else null,
                    )
                    OutlinedTextField(
                        details, { details = it }, Modifier.fillMaxWidth(), label = { Text("Detalles") },
                        placeholder = { Text("Añade contexto, preguntas o próximos pasos.") }, minLines = 4, maxLines = 8, readOnly = busy,
                    )
                    OutlinedTextField(
                        tags, { if (it.length <= 500) tags = it }, Modifier.fillMaxWidth(), label = { Text("Etiquetas") },
                        placeholder = { Text("Ej. vídeo, guion, proyecto personal") },
                        supportingText = { Text("Separa las etiquetas con comas.") }, singleLine = true, readOnly = busy,
                    )
                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onDelete != null) {
                            TextButton(onClick = { confirm = Confirmation.Delete }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Eliminar", color = MaterialTheme.colorScheme.error)
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        Button(onClick = {
                            if (title.isBlank()) {
                                titleError = true
                                titleFocus.requestFocus()
                            } else {
                                onSave(IdeaDraft(title, details, tags))
                            }
                        }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (busy) "Guardando…" else "Guardar idea")
                        }
                    }
                } else {
                    val deleting = confirm == Confirmation.Delete
                    Text(if (deleting) "La idea se eliminará de este dispositivo." else "Perderás los cambios que todavía no has guardado.")
                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { confirm = null }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Volver a la idea")
                        }
                        Button(
                            onClick = { if (deleting) onDelete?.invoke() else onClose() }, enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (!deleting) "Descartar cambios" else if (busy) "Eliminando…" else "Eliminar idea")
                        }
                    }
                }
            }
        }
    }
}
