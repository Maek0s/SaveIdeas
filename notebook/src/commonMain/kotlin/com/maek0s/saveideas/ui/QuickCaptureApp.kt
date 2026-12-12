package com.maek0s.saveideas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.maek0s.saveideas.application.IdeaNotebook
import kotlinx.coroutines.launch

@Composable
fun QuickCaptureApp(notebook: IdeaNotebook, onFinish: () -> Unit) {
    IdeaCreationApp(notebook, onFinish, overlay = true)
}

@Composable
fun NewIdeaApp(notebook: IdeaNotebook, categoryId: String?, onFinish: () -> Unit, handleBack: NotebookBackHandler) {
    IdeaCreationApp(notebook, onFinish, initialCategoryIds = listOfNotNull(categoryId), handleBack = handleBack)
}

@Composable
private fun IdeaCreationApp(
    notebook: IdeaNotebook,
    onFinish: () -> Unit,
    overlay: Boolean = false,
    initialCategoryIds: List<String> = emptyList(),
    handleBack: NotebookBackHandler = { _, _ -> },
) {
    val model = remember(notebook) { NotebookModel(notebook) }
    val state by model.state.collectAsState()
    val contents by notebook.contents.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(model) {
        if (notebook.contents.value == null) model.load()
    }

    NotebookTheme {
        IdeaEditor(
            idea = null,
            categories = contents?.categories.orEmpty(),
            model = model,
            state = state,
            onClose = onFinish,
            onSave = { draft ->
                scope.launch { if (model.save(draft, id = null)) onFinish() }
            },
            onDelete = null,
            focusTitleOnOpen = overlay && (contents != null || state.error != null),
            initialCategoryIds = initialCategoryIds,
            overlay = overlay,
            handleBack = handleBack,
        )
    }
}
