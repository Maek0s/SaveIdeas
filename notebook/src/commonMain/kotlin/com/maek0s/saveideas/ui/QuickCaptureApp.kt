package com.maek0s.saveideas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.NotebookSync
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
    sync: NotebookSync? = null,
) {
    IdeaCreationApp(
        notebook, onFinish,
        onReminderChosen = onReminderChosen,
        initialCategoryIds = listOfNotNull(categoryId),
        initialProjectId = projectId,
        handleBack = handleBack,
        development = development,
        openConversation = openConversation,
        sync = sync,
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
    sync: NotebookSync? = null,
) {
    val access = rememberSyncAccess(sync)
    val model = remember(notebook) { NotebookModel(notebook) }
    val state by model.state.collectAsState()
    val contents by notebook.contents.collectAsState()
    // Sending a new idea saves it and leaves the editor open; from then on this is the idea being edited.
    var opened by rememberOpenedIdea(contents?.ideas.orEmpty())
    LaunchedEffect(model) {
        if (notebook.contents.value == null) model.load()
    }

    NotebookTheme {
        IdeaEditor(
            opened = opened,
            stored = contents?.ideas?.find { it.id == opened?.id },
            categories = contents?.categories.orEmpty(),
            projects = contents?.projects.orEmpty(),
            model = model,
            state = state,
            onClose = onFinish,
            onSave = { draft -> model.save(draft, opened?.id, opened)?.also { opened = it } },
            onDelete = null,
            focusTitleOnOpen = overlay && (contents != null || state.error != null),
            initialCategoryIds = initialCategoryIds,
            initialProjectId = initialProjectId,
            defaultReminder = contents?.settings?.defaultReminder ?: ReminderPreset.OneDay,
            onReminderChosen = onReminderChosen,
            overlay = overlay,
            handleBack = handleBack,
            development = development,
            openConversation = openConversation,
            sync = access,
        )
    }
}
