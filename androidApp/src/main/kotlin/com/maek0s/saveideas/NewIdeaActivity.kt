package com.maek0s.saveideas

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import com.maek0s.saveideas.reminder.requestReminderPermission
import com.maek0s.saveideas.ui.NewIdeaApp
import com.maek0s.saveideas.voice.SpeechDictation

class NewIdeaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as SaveIdeasApplication
        val categoryId = intent.getStringExtra(CATEGORY_ID)
        val projectId = intent.getStringExtra(PROJECT_ID)
        val dictation = SpeechDictation.on(this)
        val dictate = intent.getBooleanExtra(DICTATE, false)
        setContent {
            NewIdeaApp(
                app.notebook, categoryId, projectId, onFinish = ::finish,
                handleBack = { enabled, onBack -> BackHandler(enabled, onBack) },
                onReminderChosen = ::requestReminderPermission,
                development = app.development,
                sync = app.sync.collectAsState().value,
                onDark = ::styleSystemBars,
                dictation = dictation,
                dictateOnOpen = dictate,
            )
        }
    }

    companion object {
        private const val CATEGORY_ID = "com.maek0s.saveideas.categoryId"
        private const val PROJECT_ID = "com.maek0s.saveideas.projectId"
        private const val DICTATE = "com.maek0s.saveideas.dictate"

        /** With [dictate] it starts by listening. */
        fun intent(context: Context, categoryId: String?, projectId: String?, dictate: Boolean = false): Intent =
            Intent(context, NewIdeaActivity::class.java)
                .putExtra(CATEGORY_ID, categoryId)
                .putExtra(PROJECT_ID, projectId)
                .putExtra(DICTATE, dictate)
    }
}
