package com.maek0s.saveideas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.ReminderPreset
import kotlinx.coroutines.launch

/** Editor shown over the home screen from the Android widget; it can pick or create a project too. */
@Composable
fun QuickCaptureApp(notebook: IdeaNotebook, onFinish: () -> Unit, onReminderChosen: () -> Unit = {}) {
    IdeaCreationApp(notebook, onFinish, overlay = true, onReminderChosen = onReminderChosen)
}

@Composable
fun NewIdeaApp(
    notebook: IdeaNotebook,
    categoryId: String?,
    projectId: String?,
    onFinish: () -> Unit,
    handleBack: NotebookBackHandler,
    onReminderChosen: () -> Unit = {},
) {
    IdeaCreationApp(
        notebook, onFinish,
        onReminderChosen = onReminderChosen,
        initialCategoryIds = listOfNotNull(categoryId),
        initialProjectId = projectId,
        handleBack = handleBack,
    )
}

@Composable
private fun IdeaCreationApp(
    notebook: IdeaNotebook,
    onFinish: () -> Unit,
    overlay: Boolean = false,
    initialCategoryIds: List<String> = emptyList(),
    initialProjectId: String? = null,
    handleBack: NotebookBackHandler = { _, _ -> },
    onReminderChosen: () -> Unit = {},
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
            projects = contents?.projects.orEmpty(),
            model = model,
            state = state,
            onClose = onFinish,
            onSave = { draft ->
                scope.launch { if (model.save(draft, id = null)) onFinish() }
            },
            onDelete = null,
            focusTitleOnOpen = overlay && (contents != null || state.error != null),
            initialCategoryIds = initialCategoryIds,
            initialProjectId = initialProjectId,
            defaultReminder = contents?.settings?.defaultReminder ?: ReminderPreset.OneDay,
            onReminderChosen = onReminderChosen,
            overlay = overlay,
            handleBack = handleBack,
        )
    }
}
