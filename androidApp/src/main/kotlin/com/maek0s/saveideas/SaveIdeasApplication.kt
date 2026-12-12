package com.maek0s.saveideas

import android.app.Application
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import okio.Path.Companion.toOkioPath

class SaveIdeasApplication : Application() {
    val notebook by lazy { IdeaNotebook(JsonIdeaRepository(filesDir.toOkioPath())) }
}
