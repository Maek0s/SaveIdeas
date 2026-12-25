package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.infrastructure.JsonSyncStore
import kotlinx.coroutines.CoroutineScope
import okio.Path

/**
 * Starts to synchronize [notebook], stored in [directory], with the session in [vault]. The session is read first:
 * otherwise the engine would begin as if nobody were signed in.
 */
suspend fun startSync(
    configuration: SupabaseConfiguration,
    notebook: IdeaNotebook,
    directory: Path,
    vault: SessionVault,
    browser: GoogleBrowser,
    scope: CoroutineScope,
): NotebookSync {
    val session = SupabaseSession(configuration, vault, browser, System::currentTimeMillis)
    session.load()
    val server = SupabaseSync(configuration, session)
    return NotebookSync(notebook, server, session, JsonSyncStore(directory), scope, System::currentTimeMillis)
}
