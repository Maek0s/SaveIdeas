package com.maek0s.saveideas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.ReminderPreset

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
    development: IdeaDevelopment? = null,
    openConversation: (String) -> Unit = {},
) {
    IdeaCreationApp(
        notebook, onFinish,
        onReminderChosen = onReminderChosen,
        initialCategoryIds = listOfNotNull(categoryId),
        initialProjectId = projectId,
        handleBack = handleBack,
        development = development,
        openConversation = openConversation,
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
    development: IdeaDevelopment? = null,
    openConversation: (String) -> Unit = {},
) {
    val model = remember(notebook) { NotebookModel(notebook) }
    val state by model.state.collectAsState()
    val contents by notebook.contents.collectAsState()
    // Sending a new idea saves it and leaves the editor open; from then on this is the idea being edited.
    var savedId by rememberSaveable { mutableStateOf<String?>(null) }
    val saved = contents?.ideas?.find { it.id == savedId }
    LaunchedEffect(model) {
        if (notebook.contents.value == null) model.load()
    }

    NotebookTheme {
        IdeaEditor(
            idea = saved,
            categories = contents?.categories.orEmpty(),
            projects = contents?.projects.orEmpty(),
            model = model,
            state = state,
            onClose = onFinish,
            onSave = { draft -> model.save(draft, savedId)?.also { savedId = it.id } },
            onDelete = null,
            focusTitleOnOpen = overlay && (contents != null || state.error != null),
            initialCategoryIds = saved?.categoryIds ?: initialCategoryIds,
            initialProjectId = if (saved != null) saved.projectId else initialProjectId,
            defaultReminder = contents?.settings?.defaultReminder ?: ReminderPreset.OneDay,
            onReminderChosen = onReminderChosen,
            overlay = overlay,
            handleBack = handleBack,
            development = development,
            openConversation = openConversation,
        )
    }
}
