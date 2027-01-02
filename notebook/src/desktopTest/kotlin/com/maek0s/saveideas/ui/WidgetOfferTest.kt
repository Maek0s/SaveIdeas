package com.maek0s.saveideas.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.ConnectorSettings
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaForConnector
import com.maek0s.saveideas.application.IdeaNotebook
import java.awt.event.KeyEvent as AwtKeyEvent
import javax.swing.JPanel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow

/** An idea saved from the widget is offered for development, as one saved from the app. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class WidgetOfferTest {
    @Test
    fun anIdeaSavedFromTheWidgetCanBeSent() {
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
        var time = 0L
        val scene = ImageComposeScene(400, 700) { QuickCaptureApp(notebook, { closed = true }, development = development) }
        fun frames() = repeat(20) { scene.render(time); time += 16_000_000 }
        fun press(x: Float, y: Float) {
            for (type in listOf(PointerEventType.Press, PointerEventType.Release)) {
                scene.sendPointerEvent(type, Offset(x, y))
                frames()
            }
        }
        try {
            frames()
            val typed = AwtKeyEvent(JPanel(), AwtKeyEvent.KEY_TYPED, 0, 0, AwtKeyEvent.VK_UNDEFINED, 'L')
            scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, 'L'.code, nativeEvent = typed))
            frames()
            press(317f, 526f)
            // "Enviar a desarrollo", in the dialog that follows.
            press(256f, 436f)
        } finally {
            scene.close()
        }
        assertEquals("L", sent.single().title)
        assertEquals(true, closed)
    }
}
