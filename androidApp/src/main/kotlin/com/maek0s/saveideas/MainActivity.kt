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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.maek0s.saveideas.claude.isConversation
import com.maek0s.saveideas.reminder.requestReminderPermission
import com.maek0s.saveideas.ui.SaveIdeasApp

class MainActivity : ComponentActivity() {
    // Idea to open in the editor, set when the activity is started from a reminder notification.
    private var ideaToOpen by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) ideaToOpen = intent.getStringExtra(IDEA_ID)
        val app = application as SaveIdeasApplication
        setContent {
            SaveIdeasApp(
                notebook = app.notebook,
                openNewIdea = { categoryId, projectId ->
                    startActivity(NewIdeaActivity.intent(this@MainActivity, categoryId, projectId))
                },
                onReminderChosen = ::requestReminderPermission,
                openIdeaId = ideaToOpen,
                onIdeaOpened = { ideaToOpen = null },
                handleBack = { enabled, onBack -> BackHandler(enabled, onBack) },
                development = app.development,
                openConversation = ::openConversation,
                sync = app.sync.collectAsState().value,
                pullToSync = true,
                onDark = ::styleSystemBars,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        // Only starts it: the answer arrives in the background, whatever happens to this screen.
        (application as SaveIdeasApplication).development.proposals?.check()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(IDEA_ID)?.let { ideaToOpen = it }
    }

    companion object {
        private const val IDEA_ID = "com.maek0s.saveideas.ideaId"

        fun openIdea(context: Context, ideaId: String): Intent =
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
