package com.maek0s.saveideas

import android.app.Application
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.ProposalCheck
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.application.watchedAt
import com.maek0s.saveideas.claude.CLAUDE_KEY_ALIAS
import com.maek0s.saveideas.claude.ClaudeConnection
import com.maek0s.saveideas.claude.ClaudeRoutine
import com.maek0s.saveideas.claude.GITHUB_KEY_ALIAS
import com.maek0s.saveideas.claude.KeyCipher
import com.maek0s.saveideas.claude.SYNC_KEY_ALIAS
import com.maek0s.saveideas.claude.forgetKeystoreKey
import com.maek0s.saveideas.claude.keystoreKey
import com.maek0s.saveideas.development.DailySummary
import com.maek0s.saveideas.development.DevelopmentNotices
import com.maek0s.saveideas.development.ProposalJob
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.github.GitHubKey
import com.maek0s.saveideas.github.GitHubProposals
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.infrastructure.JsonRemovalLog
import com.maek0s.saveideas.reminder.ReminderAlarms
import com.maek0s.saveideas.reminder.showReminder
import com.maek0s.saveideas.reminder.showsNotifications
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okio.Path.Companion.toOkioPath

class SaveIdeasApplication : Application() {
    val notebook by lazy {
        val directory = filesDir.toOkioPath()
        IdeaNotebook(
            JsonIdeaRepository(directory),
            removals = syncConfiguration?.let { JsonRemovalLog(directory) },
            onDeliveredElsewhere = { ideas -> if (showsNotifications()) ideas.forEach { showReminder(this, it) } },
        )
    }
    private val reminderAlarms by lazy { ReminderAlarms(this) }
    private val developmentNotices by lazy { DevelopmentNotices(this) }
    private val dailySummary by lazy { DailySummary(this) }
    private val visibility = AppVisibility()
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
        registerActivityLifecycleCallbacks(visibility)
        // Every saved change (from the app, the widget or a delivered reminder) reschedules the alarms.
        scope.launch {
            notebook.contents.filterNotNull().collect { syncReminders(it.ideas) }
        }
        scope.launch {
            notebook.contents.filterNotNull().map { it.settings.appearance }.distinctUntilChanged().collect(::applyAppearance)
        }
        scope.launch { claude.load() }
        scope.launch {
            gitHub.load()
            combine(notebook.contents.filterNotNull(), gitHub.saved) { contents, keySaved -> contents.ideas to keySaved }
                .collect { (ideas, keySaved) ->
                    tellDevelopment(ideas)
                    if (keySaved && ideas.any { it.watchedAt(System.currentTimeMillis()) }) ProposalJob.schedule(this@SaveIdeasApplication)
                }
        }
        scope.launch {
            // What Claude finishes is seen without leaving the app.
            visibility.visible.collectLatest { visible -> if (visible) development.proposals?.keepChecking() }
        }
        syncConfiguration?.let { configuration ->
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

    private fun tellDevelopment(ideas: List<Idea>) {
        developmentNotices.sync(ideas, visibility.visible.value)
        dailySummary.sync(ideas)
    }

    /** Asks about the sent ideas with the app closed; false when there is no need to ask again. */
    internal suspend fun checkDevelopment(): Boolean {
        fun watched(ideas: List<Idea>) = ideas.any { it.watchedAt(System.currentTimeMillis()) }
        val before = notebook.load()
        if (!watched(before.ideas)) return false
        development.proposals?.check()?.join()
        val after = notebook.contents.value ?: before
        tellDevelopment(after.ideas)
        // The process may be stopped as soon as this ends.
        if (after != before) syncWithDevices(20_000)
        return watched(after.ideas)
    }

    internal suspend fun showDailySummary() {
        dailySummary.delivered()
        notebook.load()
        // Something may have been tried in another device. A receiver has about ten seconds.
        syncWithDevices(6_000)
        val ideas = notebook.load().ideas
        developmentNotices.showSummary(ideas)
        dailySummary.sync(ideas)
    }

    /** Synchronizes once, if this build does and there is an account, waiting at most [limitMillis]. */
    private suspend fun syncWithDevices(limitMillis: Long) {
        if (syncConfiguration == null) return
        withTimeoutOrNull(limitMillis) {
            val sync = startedSync.filterNotNull().first().sync
            val before = sync.status.value
            if (before == SyncStatus.SignedOut) return@withTimeoutOrNull
            // The session may still be starting, and until then the request is lost.
            while (sync.status.value == before) {
                sync.syncNow()
                delay(250)
            }
            sync.status.first { it != SyncStatus.Working }
        }
    }

    private fun keystoreCipher(alias: String) = KeyCipher({ keystoreKey(alias) }, { forgetKeystoreKey(alias) })
}
