package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import okio.Path.Companion.toOkioPath

class StartSyncTest {
    @Test
    fun theStoredSessionIsReadBeforeTheEngineStarts() = runBlocking<Unit> {
        val directory = Files.createTempDirectory("saveideas-test")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = MockWebServer()
        try {
            server.start()
            server.enqueue(sessionAnswer("1"))
            val vault = MemoryVault()
            SupabaseSession(server.configuration(), vault, FakeBrowser(), System::currentTimeMillis).signIn()
            val notebook = IdeaNotebook(JsonIdeaRepository(directory.toOkioPath()))

            val sync = startSync(server.configuration(), notebook, directory.toOkioPath(), vault, FakeBrowser(), scope)

            assertEquals(PERSON, sync.account.user.value)
            assertEquals(SyncStatus.Ready(null), sync.status.value)
        } finally {
            scope.cancel()
            server.shutdown()
            directory.toFile().deleteRecursively()
        }
    }
}
