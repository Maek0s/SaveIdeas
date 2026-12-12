package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.parseTags
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface IdeaRepository {
    suspend fun list(): List<Idea>
    suspend fun replace(ideas: List<Idea>)
}

class IdeaNotebook(
    private val repository: IdeaRepository,
    private val timestamp: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val lock = Mutex()

    suspend fun list(): List<Idea> = lock.withLock { repository.list() }

    @OptIn(ExperimentalUuidApi::class)
    suspend fun save(draft: IdeaDraft, id: String?): List<Idea> {
        val title = draft.title.trim()
        require(title.isNotEmpty()) { "El título es obligatorio." }
        val details = draft.details.trim()
        val tags = parseTags(draft.tags)
        return update { ideas ->
            val now = timestamp()
            if (id == null) {
                ideas + Idea(Uuid.random().toString(), title, details, tags, false, now, now)
            } else {
                check(ideas.any { it.id == id })
                ideas.map {
                    if (it.id == id) it.copy(title = title, details = details, tags = tags, updatedAt = now) else it
                }
            }
        }
    }

    suspend fun toggleFavorite(id: String): List<Idea> =
        update { ideas -> ideas.map { if (it.id == id) it.copy(favorite = !it.favorite) else it } }

    suspend fun delete(id: String): List<Idea> = update { list -> list.filterNot { it.id == id } }

    private suspend fun update(change: (List<Idea>) -> List<Idea>): List<Idea> = lock.withLock {
        change(repository.list()).also { repository.replace(it) }
    }
}
