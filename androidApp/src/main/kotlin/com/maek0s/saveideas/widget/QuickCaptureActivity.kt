package com.maek0s.saveideas.widget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.maek0s.saveideas.SaveIdeasApplication
import com.maek0s.saveideas.reminder.requestReminderPermission
import com.maek0s.saveideas.ui.QuickCaptureApp

class QuickCaptureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val notebook = (application as SaveIdeasApplication).notebook
        setContent {
            QuickCaptureApp(notebook, onFinish = ::finishAndRemoveTask, onReminderChosen = ::requestReminderPermission)
        }
    }
}
