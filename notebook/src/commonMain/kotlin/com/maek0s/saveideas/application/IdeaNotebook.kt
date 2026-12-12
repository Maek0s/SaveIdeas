package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.categoryName
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface IdeaRepository {
    suspend fun load(): NotebookContents
    suspend fun replace(contents: NotebookContents)
}

@OptIn(ExperimentalUuidApi::class)
class IdeaNotebook(
    private val repository: IdeaRepository,
    private val timestamp: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val lock = Mutex()
    private val savedContents = MutableStateFlow<NotebookContents?>(null)
    val contents = savedContents.asStateFlow()

    suspend fun load(): NotebookContents = lock.withLock {
        repository.load().also { savedContents.value = it }
    }

    suspend fun save(draft: IdeaDraft, id: String?): List<Idea> {
        val title = draft.title.trim()
        require(title.isNotEmpty()) { "El título es obligatorio." }
        val details = draft.details.trim()
        return update { contents ->
            val now = timestamp()
            val categoryIds = draft.categoryIds.distinct()
            val knownIds = contents.categories.mapTo(mutableSetOf(), IdeaCategory::id)
            check(knownIds.containsAll(categoryIds))
            val ideas = if (id == null) {
                contents.ideas + Idea(
                    id = Uuid.random().toString(),
                    title = title,
                    details = details,
                    favorite = false,
                    createdAt = now,
                    updatedAt = now,
                    categoryIds = categoryIds,
                )
            } else {
                check(contents.ideas.any { it.id == id })
                contents.ideas.map { idea ->
                    if (idea.id == id) idea.copy(
                        title = title, details = details, updatedAt = now, categoryIds = categoryIds,
                    ) else idea
                }
            }
            contents.copy(ideas = ideas)
        }.ideas
    }

    suspend fun toggleFavorite(id: String) = update { contents ->
        contents.copy(ideas = contents.ideas.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
    }

    suspend fun delete(id: String) = update { contents ->
        contents.copy(ideas = contents.ideas.filterNot { it.id == id })
    }

    suspend fun createCategory(input: String): IdeaCategory {
        val id = Uuid.random().toString()
        val contents = update {
            val name = categoryName(input, it.categories)
            it.copy(categories = it.categories + IdeaCategory(id, name))
        }
        return contents.categories.last()
    }

    suspend fun renameCategory(id: String, input: String): NotebookContents = update { contents ->
        check(contents.categories.any { it.id == id })
        val name = categoryName(input, contents.categories.filterNot { it.id == id })
        contents.copy(categories = contents.categories.map { if (it.id == id) it.copy(name = name) else it })
    }

    suspend fun deleteCategory(id: String): NotebookContents = update { contents ->
        contents.copy(
            categories = contents.categories.filterNot { it.id == id },
            ideas = contents.ideas.map { idea ->
                if (id in idea.categoryIds) idea.copy(categoryIds = idea.categoryIds - id) else idea
            },
        )
    }

    private suspend fun update(change: (NotebookContents) -> NotebookContents): NotebookContents = lock.withLock {
        change(repository.load()).also {
            repository.replace(it)
            savedContents.value = it
        }
    }
}
