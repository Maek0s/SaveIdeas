package com.maek0s.saveideas

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.maek0s.saveideas.claude.isConversation
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.inDevelopment
import com.maek0s.saveideas.reminder.openExactAlarmSettings
import com.maek0s.saveideas.reminder.openNotificationSettings
import com.maek0s.saveideas.reminder.remindsOnTime
import com.maek0s.saveideas.reminder.requestReminderPermission
import com.maek0s.saveideas.reminder.showsNotifications
import com.maek0s.saveideas.ui.SaveIdeasApp
import com.maek0s.saveideas.voice.SpeechDictation
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    // Idea to open in the editor, set when the activity is started from a reminder notification.
    private var ideaToOpen by mutableStateOf<String?>(null)
    // Whether to show the development of that idea instead, as its notifications do.
    private var showDevelopment by mutableStateOf(false)
    private var showsNotifications by mutableStateOf(true)
    private var remindsOnTime by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) open(intent)
        val app = application as SaveIdeasApplication
        showsNotifications = showsNotifications()
        remindsOnTime = remindsOnTime()
        val dictation = SpeechDictation.on(this)
        setContent {
            LaunchedEffect(Unit) {
                app.notebook.contents.first { contents -> contents?.ideas.orEmpty().any(Idea::inDevelopment) }
                requestDevelopmentPermission()
            }
            SaveIdeasApp(
                notebook = app.notebook,
                openNewIdea = { categoryId, projectId ->
                    startActivity(NewIdeaActivity.intent(this@MainActivity, categoryId, projectId))
                },
                onReminderChosen = ::requestReminderPermission,
                openIdeaId = ideaToOpen,
                openDevelopment = showDevelopment,
                onIdeaOpened = { ideaToOpen = null },
                handleBack = { enabled, onBack -> BackHandler(enabled, onBack) },
                development = app.development,
                openConversation = ::openConversation,
                sync = app.sync.collectAsState().value,
                pullToSync = true,
                onDark = ::styleSystemBars,
                turnOnNotifications = if (showsNotifications) null else ::openNotificationSettings,
                allowExactReminders = if (remindsOnTime) null else ::openExactAlarmSettings,
                dictation = dictation,
                openDictatedIdea = if (dictation == null) null else { categoryId, projectId ->
                    startActivity(NewIdeaActivity.intent(this@MainActivity, categoryId, projectId, dictate = true))
                },
            )
        }
    }

    /** Also when coming back from the settings or from the permission dialog. */
    override fun onResume() {
        super.onResume()
        val (shown, onTime) = showsNotifications to remindsOnTime
        showsNotifications = showsNotifications()
        remindsOnTime = remindsOnTime()
        if (showsNotifications && !shown || remindsOnTime && !onTime) {
            // The reminders that could not be seen are shown now, and the rest get an exact alarm if they can.
            val app = application as SaveIdeasApplication
            app.notebook.contents.value?.let { app.syncReminders(it.ideas) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    private fun open(intent: Intent) {
        val ideaId = intent.getStringExtra(IDEA_ID) ?: return
        showDevelopment = intent.getBooleanExtra(DEVELOPMENT, false)
        ideaToOpen = ideaId
    }

    /** Only once: without it, what waits for the user can still be seen in the list. */
    private fun requestDevelopmentPermission() {
        val preferences = getPreferences(MODE_PRIVATE)
        if (preferences.getBoolean(PERMISSION_ASKED, false)) return
        preferences.edit().putBoolean(PERMISSION_ASKED, true).apply()
        requestReminderPermission()
    }

    companion object {
        private const val IDEA_ID = "com.maek0s.saveideas.ideaId"
        private const val DEVELOPMENT = "com.maek0s.saveideas.development"
        private const val PERMISSION_ASKED = "developmentPermissionAsked"

        /** Shows the development of an idea or, without [ideaId], the list. */
        fun openDevelopment(context: Context, ideaId: String?): Intent =
            openIdea(context, ideaId).putExtra(DEVELOPMENT, true)

        fun openIdea(context: Context, ideaId: String?): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(IDEA_ID, ideaId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

/** Opens a saved conversation; anything that is not a Claude page is ignored. */
internal fun Activity.openConversation(url: String) {
    if (!isConversation(url)) return
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "No hay ninguna app que pueda abrir la conversación.", Toast.LENGTH_LONG).show()
    }
}
