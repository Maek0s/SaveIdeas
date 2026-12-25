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

class NewIdeaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as SaveIdeasApplication
        val categoryId = intent.getStringExtra(CATEGORY_ID)
        val projectId = intent.getStringExtra(PROJECT_ID)
        setContent {
            NewIdeaApp(
                app.notebook, categoryId, projectId, onFinish = ::finish,
                handleBack = { enabled, onBack -> BackHandler(enabled, onBack) },
                onReminderChosen = ::requestReminderPermission,
                development = app.development,
                openConversation = ::openConversation,
                sync = app.sync.collectAsState().value,
            )
        }
    }

    companion object {
        private const val CATEGORY_ID = "com.maek0s.saveideas.categoryId"
        private const val PROJECT_ID = "com.maek0s.saveideas.projectId"

        fun intent(context: Context, categoryId: String?, projectId: String?): Intent =
            Intent(context, NewIdeaActivity::class.java)
                .putExtra(CATEGORY_ID, categoryId)
                .putExtra(PROJECT_ID, projectId)
    }
}
