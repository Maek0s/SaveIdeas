package com.maek0s.saveideas.desktop

import com.maek0s.saveideas.application.sync.SignInFailed
import com.maek0s.saveideas.supabase.AuthAnswer
import com.maek0s.saveideas.supabase.GoogleBrowser
import com.maek0s.saveideas.supabase.authAnswerIn
import com.maek0s.saveideas.supabase.awaitCode
import java.awt.Desktop
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.UUID
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred

private const val SIGN_IN_LIMIT = 3 * 60_000L
private const val CONNECTION_LIMIT = 10_000

/** Room for the cookies that other programs of this device left for the same address. */
private const val REQUEST_LIMIT = 65_536
private const val MAX_CONNECTIONS = 32
private const val END_OF_REQUEST = "\r\n\r\n"

/** Opens the browser of the system, which comes back to a port of this device open only while [authorize] waits. */
internal class LoopbackBrowser(
    private val limitMillis: Long = SIGN_IN_LIMIT,
    private val connectionMillis: Int = CONNECTION_LIMIT,
    private val openBrowser: (URI) -> Unit = { Desktop.getDesktop().browse(it) },
) : GoogleBrowser {
    override suspend fun authorize(address: (redirectTo: String) -> String): String {
        val server = try {
            LoopbackServer(connectionMillis)
        } catch (_: IOException) {
            throw SignInFailed("No se ha podido preparar el acceso. Vuelve a intentarlo.")
        }
        return server.use {
            val page = URI(address(it.address))
            // Apart: Windows may take long to open it, and that must not delay the cancellation.
            thread(isDaemon = true, name = "open-browser") {
                try {
                    openBrowser(page)
                } catch (_: Exception) {
                    it.answer.completeExceptionally(SignInFailed("No se ha podido abrir el navegador."))
                }
            }
            it.answer.awaitCode(limitMillis)
        }
    }
}

/** Listens in 127.0.0.1 until the browser brings [answer]. Each connection has its thread, so none blocks another. */
internal class LoopbackServer(private val connectionMillis: Int) : Closeable {
    private val socket = ServerSocket(0, 50, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    private val host = "127.0.0.1:${socket.localPort}"
    private val path = "/auth-callback/${UUID.randomUUID()}"
    private val connections = ArrayDeque<Socket>()

    val address = "http://$host$path"
    val answer = CompletableDeferred<AuthAnswer>()

    init {
        thread(isDaemon = true, name = "sign-in") { accept() }
    }

    private fun accept() {
        try {
            while (true) {
                val connection = socket.accept()
                keep(connection)
                thread(isDaemon = true, name = "sign-in-connection") {
                    attend(connection)
                    synchronized(connections) { connections.remove(connection) }
                }
            }
        } catch (_: IOException) {
            // Without effect when it was closed, because nobody waits any more.
            answer.completeExceptionally(SignInFailed("El acceso se ha interrumpido. Vuelve a intentarlo."))
        }
    }

    /** Closes the oldest one when there are too many: the browser is more likely to be the last. */
    private fun keep(connection: Socket) = synchronized(connections) {
        if (connections.size == MAX_CONNECTIONS) connections.removeFirst().close()
        connections.addLast(connection)
        if (socket.isClosed) connection.close()
    }

    override fun close() {
        socket.close()
        synchronized(connections) { connections.forEach(Socket::close) }
    }

    fun attend(connection: Socket) {
        val received = try {
            connection.use {
                val request = it.readRequest()
                val received = request?.let(::answerIn)
                try {
                    it.respond(received)
                } catch (_: IOException) {
                    // The browser left without its page; what it brought still counts.
                }
                received
            }
        } catch (_: IOException) {
            null
        }
        if (received != null) answer.complete(received)
    }

    /** Null when it is too long or ends halfway; throws when it takes too long. */
    private fun Socket.readRequest(): String? {
        val end = System.nanoTime() + connectionMillis * 1_000_000L
        val bytes = ByteArray(REQUEST_LIMIT)
        var size = 0
        while (size < bytes.size) {
            soTimeout = ((end - System.nanoTime()) / 1_000_000).toInt().coerceAtLeast(1)
            val read = getInputStream().read(bytes, size, bytes.size - size)
            if (read == -1) return null
            size += read
            val tail = (size - read - END_OF_REQUEST.length + 1).coerceAtLeast(0)
            if (END_OF_REQUEST in String(bytes, tail, size - tail, Charsets.ISO_8859_1)) {
                return String(bytes, 0, size, Charsets.ISO_8859_1).substringBefore(END_OF_REQUEST)
            }
        }
        return null
    }

    private fun answerIn(request: String): AuthAnswer? {
        val lines = request.split("\r\n")
        val (method, target) = lines.first().split(' ').takeIf { it.size == 3 } ?: return null
        val hosts = lines.drop(1).filter { it.substringBefore(':').equals("Host", ignoreCase = true) }
        // Another host is a page that made its own name point to this device.
        if (method != "GET" || hosts.singleOrNull()?.substringAfter(':')?.trim() != host) return null
        if (target.substringBefore('?') != path) return null
        return authAnswerIn(target.substringAfter('?', ""))
    }

    private fun Socket.respond(received: AuthAnswer?) {
        val (status, text) = when (received) {
            is AuthAnswer.Code -> "200 OK" to "Vuelve a SaveIdeas. Ya puedes cerrar esta ventana."
            AuthAnswer.Refused -> "200 OK" to "Google no ha autorizado el acceso. Ya puedes cerrar esta ventana."
            null -> "400 Bad Request" to "Esta dirección no es válida."
        }
        val page = """
            <!DOCTYPE html>
            <html lang="es">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width">
            <title>SaveIdeas</title>
            <style>:root { color-scheme: light dark } body { font: 1.1rem system-ui; margin: 20vh auto; max-width: 28rem; padding: 0 1rem }</style>
            </head>
            <body><h1>SaveIdeas</h1><p>$text</p></body>
            </html>
        """.trimIndent().encodeToByteArray()
        val head = listOf(
            "HTTP/1.1 $status",
            "Content-Type: text/html; charset=utf-8",
            "Content-Length: ${page.size}",
            "Cache-Control: no-store",
            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'",
            "Referrer-Policy: no-referrer",
            "Connection: close",
        ).joinToString("\r\n", postfix = END_OF_REQUEST)
        getOutputStream().write(head.encodeToByteArray() + page)
    }
}
