package com.maek0s.saveideas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.maek0s.saveideas.ui.SaveIdeasApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val notebook = (application as SaveIdeasApplication).notebook
        setContent {
            SaveIdeasApp(
                notebook = notebook,
                openNewIdea = { categoryId -> startActivity(NewIdeaActivity.intent(this@MainActivity, categoryId)) },
                handleBack = { enabled, onBack -> BackHandler(enabled, onBack) },
            )
        }
    }
}
