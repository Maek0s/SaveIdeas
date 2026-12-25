package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import okio.Path.Companion.toOkioPath

class StartSyncTest {
    private val directory = Files.createTempDirectory("saveideas-test")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = MockWebServer()
    private val vault = MemoryVault()

    @BeforeTest
    fun startServer() = server.start()

    @AfterTest
    fun stop() {
        scope.cancel()
        server.shutdown()
        directory.toFile().deleteRecursively()
    }

    private suspend fun start(): NotebookSync {
        val notebook = IdeaNotebook(JsonIdeaRepository(directory.toOkioPath()))
        return startSync(server.configuration(), notebook, directory.toOkioPath(), vault, FakeBrowser(), scope)
    }

    private fun takePath(): String? = server.takeRequest(2, TimeUnit.SECONDS)?.path

    @Test
    fun theStoredSessionIsReadBeforeTheEngineStarts() = runBlocking<Unit> {
        server.enqueue(sessionAnswer("1"))
        SupabaseSession(server.configuration(), vault, FakeBrowser(), System::currentTimeMillis).signIn()

        val sync = start()

        assertEquals(PERSON, sync.account.user.value)
        assertEquals(SyncStatus.Ready(null), sync.status.value)
    }

    @Test
    fun aScreenThatClosesDuringTheExchangeDoesNotStopTheSignIn() = runBlocking<Unit> {
        server.enqueue(sessionAnswer("1").setHeadersDelay(300, TimeUnit.MILLISECONDS))
        val sync = start()
        val screen = scope.launch { sync.signIn() }
        assertEquals("/auth/v1/token?grant_type=pkce", takePath())

        screen.cancelAndJoin()

        assertEquals(PERSON, sync.account.user.value)
        assertEquals("/rest/v1/rpc/sync_items", takePath())
        assertFalse(sync.signInFailed.value)
    }
}
