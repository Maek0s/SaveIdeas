package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Shows [text] while it is being heard. Leaving it in any way other than cancelling keeps the text. */
@Composable
internal fun DictationDialog(text: String, onStop: () -> Unit, onCancel: () -> Unit) {
    val colors = notebookColors
    val scroll = rememberScrollState()
    // The last words are the ones to check.
    LaunchedEffect(text, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    NotebookDialog(
        "Te escucho", "Habla con calma. Pulsa Listo cuando termines.", onStop, Glyph.Microphone,
        content = {
            Column(Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 260.dp).verticalScroll(scroll)) {
                NotebookText(text.ifEmpty { "Cuenta tu idea…" }, color = if (text.isEmpty()) colors.secondary else colors.text)
            }
        },
    ) {
        NotebookButton("Cancelar", onCancel, style = ActionStyle.Quiet)
        NotebookButton("Listo", onStop, icon = Glyph.Check)
    }
}
