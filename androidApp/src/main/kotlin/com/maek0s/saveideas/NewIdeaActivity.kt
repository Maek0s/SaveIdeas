package com.maek0s.saveideas

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.maek0s.saveideas.ui.NewIdeaApp

class NewIdeaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val notebook = (application as SaveIdeasApplication).notebook
        val categoryId = intent.getStringExtra(CATEGORY_ID)
        setContent {
            NewIdeaApp(notebook, categoryId, onFinish = ::finish) { enabled, onBack -> BackHandler(enabled, onBack) }
        }
    }

    companion object {
        private const val CATEGORY_ID = "com.maek0s.saveideas.categoryId"

        fun intent(context: Context, categoryId: String?): Intent =
            Intent(context, NewIdeaActivity::class.java).putExtra(CATEGORY_ID, categoryId)
    }
}
