package com.maek0s.saveideas.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.deliverReminders
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.infrastructure.JsonRemovalLog
import com.maek0s.saveideas.supabase.startSync
import com.maek0s.saveideas.supabase.syncConfiguration
import com.maek0s.saveideas.ui.SaveIdeasApp
import com.maek0s.saveideas.ui.SyncAccess
import java.awt.Dimension
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import javax.swing.JOptionPane
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.jetbrains.skia.Image

fun main() {
    val dataDirectory = System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let { Path.of(it, "SaveIdeas") }
        ?: Path.of(System.getProperty("user.home"), ".saveideas")
    Files.createDirectories(dataDirectory)
    FileChannel.open(dataDirectory.resolve("notebook.lock"), CREATE, WRITE).use { channel ->
        val lock = channel.tryLock()
        if (lock == null) {
            JOptionPane.showMessageDialog(null, "SaveIdeas ya está abierto.", "SaveIdeas", JOptionPane.INFORMATION_MESSAGE)
            return
        }
        lock.use {
            val directory = dataDirectory.toOkioPath()
            val configuration = syncConfiguration
            val notebook = IdeaNotebook(
                JsonIdeaRepository(directory),
                removals = configuration?.let { JsonRemovalLog(directory) },
            )
            val sync = configuration?.let {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                runBlocking { startSync(it, notebook, directory, WindowsVault(dataDirectory), LoopbackBrowser(), scope) }
            }
            val access = sync?.let { SyncAccess(it, CoroutineScope(SupervisorJob() + Dispatchers.Main)) }
            val icon = object {}.javaClass.getResourceAsStream("/saveideas.png")?.use {
                BitmapPainter(Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap())
            }
            application {
                val tray = rememberTrayState()
                if (icon != null) Tray(icon = icon, state = tray, tooltip = "SaveIdeas")
                // Windows only gets reminders while SaveIdeas is open; they appear as system notifications.
                LaunchedEffect(notebook) {
                    deliverReminders(notebook) { idea ->
                        tray.sendNotification(
                            Notification(idea.title, idea.details.ifBlank { "Retoma esta idea." }, Notification.Type.Info),
                        )
                    }
                }
                val windowState = rememberWindowState(width = 980.dp, height = 760.dp)
                LaunchedEffect(sync) {
                    if (sync != null) snapshotFlow { windowState.isMinimized }.collect { sync.setVisible(!it) }
                }
                Window(
                    onCloseRequest = ::exitApplication,
                    title = "SaveIdeas",
                    icon = icon,
                    state = windowState,
                ) {
                    window.minimumSize = Dimension(360, 480)
                    SaveIdeasApp(notebook, sync = access)
                }
            }
        }
    }
}
