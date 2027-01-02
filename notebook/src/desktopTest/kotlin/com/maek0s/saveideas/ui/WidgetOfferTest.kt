package com.maek0s.saveideas.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.ConnectorSettings
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaForConnector
import com.maek0s.saveideas.application.IdeaNotebook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow

/** An idea saved from the widget is offered for development, as one saved from the app. */
@OptIn(ExperimentalTestApi::class)
class WidgetOfferTest {
    @Test
    fun anIdeaSavedFromTheWidgetCanBeSent() = runDesktopComposeUiTest(400, 700) {
        val notebook = IdeaNotebook(MemoryRepository())
        val connected = object : ConnectorSettings {
            override val address = MutableStateFlow<String?>("https://example.invalid")
            override suspend fun save(address: String, key: String) = Unit
            override suspend fun clear() = Unit
        }
        val sent = mutableListOf<IdeaForConnector>()
        val development = IdeaDevelopment(
            notebook, { sent += it; "https://claude.ai/code/session_test" }, connected,
            CoroutineScope(Dispatchers.Unconfined),
        )
        var closed = false
        setContent { QuickCaptureApp(notebook, { closed = true }, development = development) }
        fun press(label: String) {
            onNode(hasText(label) and hasClickAction()).performClick()
            waitForIdle()
        }

        onNode(hasContentDescription("Título (obligatorio)")).performTextInput("Luz")
        press("Guardar idea")
        press("Enviar a desarrollo")

        assertEquals("Luz", sent.single().title)
        assertEquals(true, closed)
    }
}
