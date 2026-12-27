package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

typealias NotebookBackHandler = @Composable (Boolean, () -> Unit) -> Unit

@Composable
internal fun NotebookScreen(
    title: String? = null,
    back: (() -> Unit)? = null,
    backEnabled: Boolean = true,
    showLogo: Boolean = false,
    /** As wide as the content, so that both start at the same place in a large window. */
    maxWidth: Dp = 700.dp,
    background: Color = notebookColors.canvas,
    action: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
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
            Modifier.fillMaxWidth().background(background)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.widthIn(max = maxWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (back != null) {
                    IconAction(
                        Glyph.Back, "Volver", back, Modifier.clip(CircleShape).background(notebookColors.panel), backEnabled,
                    )
                }
                if (showLogo) NotebookLogo()
                if (title != null) {
                    NotebookText(title, Modifier.weight(1f).semantics { heading() }, role = TextRole.Brand, maxLines = 2)
                }
                action()
            }
        }
        content()
    }
}
