package com.maek0s.saveideas.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A send of an idea to development and the conversation where it continued. */
@Serializable
data class IdeaSubmission(val conversationUrl: String, val sentAt: Long)

/** When an idea was finished and, if a proposal finished it, where that proposal is. */
@Serializable
data class IdeaCompletion(val completedAt: Long, val proposalUrl: String? = null)

/** What Claude answered about an idea, in the proposal at [proposalUrl]; [receivedAt] is when it was first read. */
@Serializable
data class ClaudeAnswer(val text: String, val proposalUrl: String, val receivedAt: Long)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Idea(
    val id: String,
    val title: String,
    val details: String,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val categoryIds: List<String> = emptyList(),
    val projectId: String? = null,
    /** Epoch millis when the user wants to be reminded of this idea; null when there is no reminder. */
    val remindAt: Long? = null,
    val submission: IdeaSubmission? = null,
    /** Epoch millis when a send started whose result is not known; null otherwise. */
    val unconfirmedSendAt: Long? = null,
    /** Null while the idea is still pending. */
    val completion: IdeaCompletion? = null,
    /** Epoch millis when a completed idea was last taken back; null if it never was. */
    val reopenedAt: Long? = null,
    /** The user still has to finish writing it. Stored only when true, so it does not change other notebooks. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val unfinished: Boolean = false,
    /** What is known of its development since it was sent. Stored only when there is, for earlier versions. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val progress: IdeaProgress? = null,
    /** The latest answer of Claude. Stored only when there is, for earlier versions. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val answer: ClaudeAnswer? = null,
    // Keep previously stored labels when an existing idea is rewritten.
    @SerialName("tags") internal val legacyTags: List<String> = emptyList(),
)

data class IdeaDraft(
    val title: String,
    val details: String,
    val categoryIds: List<String> = emptyList(),
    val projectId: String? = null,
    val remindAt: Long? = null,
    val unfinished: Boolean = false,
)

/** What an editor shows of the idea. */
internal fun Idea.asDraft() = IdeaDraft(title, details, categoryIds, projectId, remindAt, unfinished)

/** Project filter for the notebook: every idea, only ideas without a project, or one project. */
sealed interface ProjectFilter {
    data object All : ProjectFilter
    data object Unassigned : ProjectFilter
    data class Only(val projectId: String) : ProjectFilter
}

private val accentGroups = mapOf(
    'a' to "áàâäãå",
    'e' to "éèêë",
    'i' to "íìîï",
    'o' to "óòôöõ",
    'u' to "úùûü",
)

internal fun String.searchKey(): String = lowercase().map { char ->
    accentGroups.entries.firstOrNull { char in it.value }?.key ?: char
}.joinToString("")

fun filterIdeas(
    ideas: List<Idea>,
    query: String,
    favoritesOnly: Boolean,
    categoryId: String? = null,
    project: ProjectFilter = ProjectFilter.All,
    completed: Boolean = false,
    unfinishedOnly: Boolean = false,
    sentOnly: Boolean = false,
): List<Idea> {
    val terms = query.searchKey().split(Regex("\\s+")).filter(String::isNotEmpty)
    return ideas.asSequence()
        .filter { (it.completion != null) == completed }
        .filter { !favoritesOnly || it.favorite }
        .filter { !unfinishedOnly || it.unfinished }
        .filter { !sentOnly || it.inDevelopment }
        .filter { categoryId == null || categoryId in it.categoryIds }
        .filter { idea ->
            when (project) {
                ProjectFilter.All -> true
                ProjectFilter.Unassigned -> idea.projectId == null
                is ProjectFilter.Only -> idea.projectId == project.projectId
            }
        }
        .filter { idea ->
            if (terms.isEmpty()) return@filter true
            val searchable = "${idea.title} ${idea.details}".searchKey()
            terms.all(searchable::contains)
        }
        .sortedByDescending { it.completion?.completedAt ?: it.updatedAt }
        // Among the sent ones, those that wait for the user go first.
        .sortedByDescending { sentOnly && it.needsUser }
        .toList()
}

/** The ideas of one project; [project] is null for those that have none. */
data class ProjectGroup(val project: IdeaProject?, val ideas: List<Idea>)

/**
 * [ideas] divided by project, in the order of [projects] and with those without one at the end. Each group keeps the
 * order of [ideas], and the projects without any are left out.
 */
fun groupByProject(ideas: List<Idea>, projects: List<IdeaProject>): List<ProjectGroup> {
    val known = projects.mapTo(mutableSetOf(), IdeaProject::id)
    val byProject = ideas.groupBy { idea -> idea.projectId?.takeIf(known::contains) }
    return (projects + null).mapNotNull { project -> byProject[project?.id]?.let { ProjectGroup(project, it) } }
}
