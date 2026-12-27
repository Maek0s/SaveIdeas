package com.maek0s.saveideas

import android.app.Application
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.ProposalCheck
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
import com.maek0s.saveideas.ui.SyncAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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

    private val startedSync = MutableStateFlow<SyncAccess?>(null)

    /**
     * The same for every screen. Null until the stored session is read, just after the app starts, and always in the
     * builds without synchronization.
     */
    val sync: StateFlow<SyncAccess?> = startedSync.asStateFlow()
    private val authCallback by lazy { AuthCallback(browser, scope) { code -> sync.filterNotNull().first().sync.finishSignIn(code) } }

    override fun onCreate() {
        super.onCreate()
        // Every saved change (from the app, the widget or a delivered reminder) reschedules the alarms.
        scope.launch {
            notebook.contents.filterNotNull().collect { syncReminders(it.ideas) }
        }
        scope.launch {
            notebook.contents.filterNotNull().map { it.settings.appearance }.distinctUntilChanged().collect(::applyAppearance)
        }
        scope.launch { claude.load() }
        scope.launch { gitHub.load() }
        syncConfiguration?.let { configuration ->
            val visibility = AppVisibility().also(::registerActivityLifecycleCallbacks)
            scope.launch {
                val vault = KeystoreVault(noBackupFilesDir.toOkioPath(), keystoreCipher(SYNC_KEY_ALIAS))
                val sync = startSync(configuration, notebook, filesDir.toOkioPath(), vault, browser, scope)
                startedSync.value = SyncAccess(sync, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
                visibility.visible.collect(sync::setVisible)
            }
        }
    }

    /** False, doing nothing, when [link] is not the answer to a sign-in or this build does not synchronize. */
    internal fun receiveAuthCallback(link: String?) = syncConfiguration != null && authCallback.receive(link)

    fun syncReminders(ideas: List<Idea>) = reminderAlarms.sync(ideas)

    private fun keystoreCipher(alias: String) = KeyCipher({ keystoreKey(alias) }, { forgetKeystoreKey(alias) })
}
