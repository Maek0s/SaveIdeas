package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.Appearance

/** The settings of the app. [connections] is what this build can connect to; without any, there is no connection. */
@Composable
internal fun SettingsScreen(
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    error: String?,
    connections: List<String>,
    connectionIssue: Boolean,
    onConnection: () -> Unit,
    sectionTitles: List<String>,
    onSectionTitles: () -> Unit,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
) {
    handleBack(true, onClose)
    NotebookScreen("Ajustes", onClose) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 700.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppearanceSetting(appearance, onAppearance)
                EditorError(error)
                if (connections.isNotEmpty()) {
                    SettingsRow(
                        Glyph.Link, "Conexión",
                        if (connectionIssue) "Necesita tu atención" else connections.joinToString(),
                        issue = connectionIssue, onClick = onConnection,
                    )
                }
                SettingsRow(
                    Glyph.Sections, "Secciones sugeridas", sectionTitles.joinToString().ifEmpty { "Ninguna" },
                    onClick = onSectionTitles,
                )
                SettingsRow(Glyph.Brand, "Versión", APP_VERSION)
            }
        }
    }
}

@Composable
private fun AppearanceSetting(chosen: Appearance, onChange: (Appearance) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(notebookColors.panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingIcon(Glyph.Contrast)
            Column(Modifier.weight(1f)) {
                NotebookText("Apariencia", role = TextRole.Card)
                NotebookText(
                    if (chosen == Appearance.System) "Cambia con el sistema" else "Siempre ${chosen.label.lowercase()}",
                    role = TextRole.Small, color = notebookColors.secondary,
                )
            }
        }
        Chips(Modifier.selectableGroup()) {
            for (option in Appearance.entries) FilterChip(option.label, option == chosen, enabled = true) { onChange(option) }
        }
    }
}

@Composable
private fun SettingIcon(icon: Glyph) {
    Box(
        Modifier.size(40.dp).clip(ControlShape).background(notebookColors.brandSubtle),
        contentAlignment = Alignment.Center,
    ) { Mark(icon, notebookColors.brandText) }
}

/** One setting and its value; without [onClick] it only informs. */
@Composable
private fun SettingsRow(icon: Glyph, title: String, value: String, issue: Boolean = false, onClick: (() -> Unit)? = null) {
    val colors = notebookColors
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(colors.panel)
            .then(if (onClick == null) Modifier.semantics(mergeDescendants = true) { } else Modifier.actionRow(true, "Abrir", shape, onClick))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingIcon(icon)
        Column(Modifier.weight(1f)) {
            NotebookText(title, role = TextRole.Card)
            NotebookText(value, role = TextRole.Small, maxLines = 2, color = if (issue) colors.danger else colors.secondary)
        }
        if (onClick != null) Mark(Glyph.Forward)
    }
}
