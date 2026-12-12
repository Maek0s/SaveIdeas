package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

typealias NotebookBackHandler = @Composable (Boolean, () -> Unit) -> Unit

@Composable
internal fun NotebookScreen(
    title: String? = null,
    back: (() -> Unit)? = null,
    backEnabled: Boolean = true,
    showLogo: Boolean = false,
    background: Color = notebookColors.canvas,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = notebookColors
    val escape = if (back != null && backEnabled) Modifier.onPreviewKeyEvent {
        if (it.key != Key.Escape || it.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
        back()
        true
    } else Modifier
    Column(
        Modifier.fillMaxSize().background(background).then(escape)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) {
        Box(
            Modifier.fillMaxWidth().background(colors.panel)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.widthIn(max = 920.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (back != null) {
                    if (title == null) {
                        NotebookButton("Volver", back, enabled = backEnabled, style = ActionStyle.Quiet, icon = Glyph.Back)
                    } else {
                        IconAction(Glyph.Back, "Volver", back, enabled = backEnabled)
                    }
                }
                if (showLogo) NotebookLogo()
                if (title != null) {
                    NotebookText(title, Modifier.weight(1f).semantics { heading() }, role = TextRole.Brand, maxLines = 2)
                } else {
                    Spacer(Modifier.weight(1f))
                }
                action()
            }
        }
        NotebookDivider()
        content()
    }
}
