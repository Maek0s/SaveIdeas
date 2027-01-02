package com.maek0s.saveideas.widget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.maek0s.saveideas.SaveIdeasApplication
import com.maek0s.saveideas.reminder.requestReminderPermission
import com.maek0s.saveideas.ui.QuickCaptureApp
import com.maek0s.saveideas.voice.SpeechDictation

class QuickCaptureActivity : ComponentActivity() {
    private var dictation: SpeechDictation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SaveIdeasApplication
        val dictation = SpeechDictation.on(this).also { dictation = it }
        val dictate = dictation != null && intent.getBooleanExtra(DICTATE, false)
        setContent {
            QuickCaptureApp(
                app.notebook, onFinish = ::finishAndRemoveTask, onReminderChosen = ::requestReminderPermission,
                dictation = dictation, dictateOnOpen = dictate,
                development = app.development,
            )
        }
    }

    /** The widget was pressed with the editor still open: what is said goes to the idea that it has. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(DICTATE, false)) dictation?.start()
    }

    companion object {
        private const val DICTATE = "com.maek0s.saveideas.dictate"

        /** With [dictate] it starts by listening. */
        fun intent(context: Context, dictate: Boolean): Intent = Intent(context, QuickCaptureActivity::class.java)
            .putExtra(DICTATE, dictate)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
