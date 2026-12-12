package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.maek0s.saveideas.domain.CATEGORY_NAME_LIMIT
import com.maek0s.saveideas.domain.IdeaCategory
import kotlinx.coroutines.launch

private enum class CategoryAction { Create, Rename, Delete }

@Composable
internal fun CategoryManager(
    categories: List<IdeaCategory>,
    model: NotebookModel,
    state: NotebookState,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
    overlay: Boolean = false,
) {
    val colors = notebookColors
    val scope = rememberCoroutineScope()
    var action by rememberSaveable { mutableStateOf<CategoryAction?>(null) }
    var targetId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftName by rememberSaveable { mutableStateOf("") }
    val target = categories.find { it.id == targetId }
    val title = when (action) {
        CategoryAction.Create -> "Crear categoría"
        CategoryAction.Rename -> "Editar categoría"
        CategoryAction.Delete -> "¿Eliminar esta categoría?"
        null -> "Administrar categorías"
    }

    fun resetAction() {
        model.clearError()
        action = null
        targetId = null
        draftName = ""
    }

    val goBack = {
        if (!state.busy) {
            if (action == null) onClose() else resetAction()
        }
    }
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (action) {
                null -> {
                    NotebookButton("Crear categoría", {
                        resetAction()
                        action = CategoryAction.Create
                    }, enabled = !state.busy, icon = Glyph.Plus)
                    if (categories.isEmpty()) {
                        NotebookText("Aún no hay categorías.", color = colors.secondary)
                    } else {
                        Column {
                            NotebookDivider()
                            for (category in categories) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    NotebookText(category.name, Modifier.weight(1f))
                                    IconAction(Glyph.Edit, "Editar categoría: ${category.name}", {
                                        model.clearError()
                                        targetId = category.id
                                        draftName = category.name
                                        action = CategoryAction.Rename
                                    }, enabled = !state.busy)
                                    IconAction(Glyph.Trash, "Eliminar categoría: ${category.name}", {
                                        model.clearError()
                                        targetId = category.id
                                        action = CategoryAction.Delete
                                    }, enabled = !state.busy)
                                }
                                NotebookDivider()
                            }
                        }
                    }
                }
                CategoryAction.Create, CategoryAction.Rename -> {
                    val focus = remember { FocusRequester() }
                    NotebookField(
                        value = draftName,
                        onValueChange = { name ->
                            if (name.length <= CATEGORY_NAME_LIMIT) {
                                draftName = name
                                model.clearError()
                            }
                        },
                        label = "Nombre de la categoría",
                        placeholder = "Ej. Proyectos",
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        issue = state.error,
                        readOnly = state.busy,
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotebookButton("Guardar categoría", {
                            scope.launch {
                                val saved = if (action == CategoryAction.Create) {
                                    model.createCategory(draftName) != null
                                } else {
                                    target?.let { model.renameCategory(it.id, draftName) } == true
                                }
                                if (saved) resetAction()
                            }
                        }, enabled = !state.busy && (action == CategoryAction.Create || target != null))
                        NotebookButton("Cancelar", goBack, enabled = !state.busy, style = ActionStyle.Secondary)
                    }
                }
                CategoryAction.Delete -> {
                    if (target != null) {
                        NotebookText(target.name, role = TextRole.Card)
                    }
                    NotebookText("Se quitará esta categoría de las ideas asociadas.", color = colors.secondary)
                    state.error?.let {
                        NotebookText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.danger)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotebookButton("Cancelar", goBack, enabled = !state.busy, style = ActionStyle.Secondary)
                        NotebookButton("Eliminar categoría", {
                            if (target != null) {
                                scope.launch { if (model.deleteCategory(target.id)) resetAction() }
                            }
                        }, enabled = !state.busy && target != null, style = ActionStyle.Destructive, icon = Glyph.Trash)
                    }
                }
            }
        }
    }

    val scroll = key(action) { rememberScrollState() }
    if (overlay) {
        val shape = RoundedCornerShape(8.dp)
        Dialog(onDismissRequest = goBack, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
            Column(
                Modifier.padding(12.dp).widthIn(max = 590.dp).fillMaxWidth().imePadding()
                    .clip(shape).background(colors.panel).border(1.dp, colors.line, shape).verticalScroll(scroll),
            ) {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(Glyph.Back, "Volver", goBack, enabled = !state.busy)
                    NotebookText(title, Modifier.semantics { heading() }, role = TextRole.Brand)
                }
                NotebookDivider()
                body()
            }
        }
    } else {
        handleBack(true, goBack)
        NotebookScreen(title, goBack, backEnabled = !state.busy) {
            Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 700.dp).fillMaxWidth().verticalScroll(scroll)) { body() }
            }
        }
    }
}
