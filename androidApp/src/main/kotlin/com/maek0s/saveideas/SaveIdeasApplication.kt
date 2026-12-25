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
import com.maek0s.saveideas.claude.forgetKeystoreKey
import com.maek0s.saveideas.claude.keystoreKey
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.github.GitHubKey
import com.maek0s.saveideas.github.GitHubProposals
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.reminder.ReminderAlarms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath

class SaveIdeasApplication : Application() {
    val notebook by lazy { IdeaNotebook(JsonIdeaRepository(filesDir.toOkioPath())) }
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

    override fun onCreate() {
        super.onCreate()
        // Every saved change (from the app, the widget or a delivered reminder) reschedules the alarms.
        scope.launch {
            notebook.contents.filterNotNull().collect { syncReminders(it.ideas) }
        }
        scope.launch { claude.load() }
        scope.launch { gitHub.load() }
    }

    fun syncReminders(ideas: List<Idea>) = reminderAlarms.sync(ideas)

    private fun keystoreCipher(alias: String) = KeyCipher({ keystoreKey(alias) }, { forgetKeystoreKey(alias) })
}
