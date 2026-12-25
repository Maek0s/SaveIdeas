package com.maek0s.saveideas

import android.app.Application
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.ProposalCheck
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.claude.CLAUDE_KEY_ALIAS
import com.maek0s.saveideas.claude.ClaudeConnection
import com.maek0s.saveideas.claude.ClaudeRoutine
import com.maek0s.saveideas.claude.GITHUB_KEY_ALIAS
import com.maek0s.saveideas.claude.KeyCipher
import com.maek0s.saveideas.claude.SYNC_KEY_ALIAS
import com.maek0s.saveideas.claude.forgetKeystoreKey
import com.maek0s.saveideas.claude.keystoreKey
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.github.GitHubKey
import com.maek0s.saveideas.github.GitHubProposals
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.infrastructure.JsonRemovalLog
import com.maek0s.saveideas.reminder.ReminderAlarms
import com.maek0s.saveideas.supabase.startSync
import com.maek0s.saveideas.supabase.syncConfiguration
import com.maek0s.saveideas.sync.AndroidBrowser
import com.maek0s.saveideas.sync.AppVisibility
import com.maek0s.saveideas.sync.AuthCallback
import com.maek0s.saveideas.sync.KeystoreVault
import com.maek0s.saveideas.sync.openBrowser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath

class SaveIdeasApplication : Application() {
    val notebook by lazy {
        val directory = filesDir.toOkioPath()
        IdeaNotebook(JsonIdeaRepository(directory), removals = syncConfiguration?.let { JsonRemovalLog(directory) })
    }
    private val reminderAlarms by lazy { ReminderAlarms(this) }
    // Outlives every screen, so a send finishes and keeps its link after the editor is closed.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // Kept out of backups: each key is encrypted with its own Keystore key, which does not leave this device.
    private val claude by lazy { ClaudeConnection(noBackupFilesDir.toOkioPath(), keystoreCipher(CLAUDE_KEY_ALIAS)) }
    private val gitHub by lazy { GitHubKey(noBackupFilesDir.toOkioPath(), keystoreCipher(GITHUB_KEY_ALIAS)) }
    val development by lazy {
        val proposals = ProposalCheck(notebook, GitHubProposals(key = gitHub::read), gitHub, scope, System::currentTimeMillis)
        IdeaDevelopment(notebook, ClaudeRoutine(credentials = claude::credentials), claude, scope, proposals)
    }
    private val browser by lazy { AndroidBrowser(::openBrowser) }

    /**
     * Null in the builds that do not synchronize. The first use waits for the stored session to be read; [onCreate]
     * already begins it in the background.
     */
    val sync: NotebookSync? by lazy {
        syncConfiguration?.let {
            val vault = KeystoreVault(noBackupFilesDir.toOkioPath(), keystoreCipher(SYNC_KEY_ALIAS))
            runBlocking { startSync(it, notebook, filesDir.toOkioPath(), vault, browser, scope) }
        }
    }
    private val authCallback by lazy { AuthCallback(browser, scope) { code -> sync?.finishSignIn(code) } }

    override fun onCreate() {
        super.onCreate()
        // Every saved change (from the app, the widget or a delivered reminder) reschedules the alarms.
        scope.launch {
            notebook.contents.filterNotNull().collect { syncReminders(it.ideas) }
        }
        scope.launch { claude.load() }
        scope.launch { gitHub.load() }
        if (syncConfiguration != null) {
            val visibility = AppVisibility().also(::registerActivityLifecycleCallbacks)
            scope.launch { sync?.let { visibility.visible.collect(it::setVisible) } }
        }
    }

    /** False, doing nothing, when [link] is not the answer to a sign-in or this build does not synchronize. */
    internal fun receiveAuthCallback(link: String?) = syncConfiguration != null && authCallback.receive(link)

    fun syncReminders(ideas: List<Idea>) = reminderAlarms.sync(ideas)

    private fun keystoreCipher(alias: String) = KeyCipher({ keystoreKey(alias) }, { forgetKeystoreKey(alias) })
}
