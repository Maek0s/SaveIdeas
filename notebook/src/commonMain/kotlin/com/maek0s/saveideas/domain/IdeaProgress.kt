package com.maek0s.saveideas.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** Where the development of a sent idea is; before any of these it has only been sent. */
@Serializable
enum class DevelopmentStage(val needsUser: Boolean) {
    /** Its changes are being checked. */
    Checking(false),
    /** Its proposal has not moved for a while. */
    Stalled(true),
    /** Nothing has arrived since it was sent. */
    Silent(true),
    /** Whoever develops it asked for the user. */
    Blocked(true),
    /** Its changes were accepted and the user still has to try them. */
    Testing(true),
}

/** Something that only the user can try. */
@Serializable
data class ManualCheck(val text: String, val done: Boolean = false)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class IdeaProgress(
    val stage: DevelopmentStage,
    val proposalUrl: String? = null,
    /** What was asked of the user, in their words; only when [DevelopmentStage.Blocked]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val reason: String? = null,
    /** Kept while another proposal corrects the first one, so that what was tried is not lost. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val checks: List<ManualCheck> = emptyList(),
)

/** Whether its development waits for the user. */
val Idea.needsUser: Boolean get() = completion == null && progress?.stage?.needsUser == true

/** Whether it was handed over and is not finished. */
val Idea.inDevelopment: Boolean get() = completion == null && submission != null

/** Completes an accepted idea once everything was tried; [now] is when. */
internal fun Idea.completedIfTested(now: Long): Idea {
    val tested = progress?.takeIf { it.stage == DevelopmentStage.Testing && it.checks.all(ManualCheck::done) }
    return if (completion != null || tested == null) this else completed(IdeaCompletion(now, tested.proposalUrl))
}

/** A completed idea has neither reminder, state nor development. */
internal fun Idea.completed(completion: IdeaCompletion) =
    copy(completion = completion, remindAt = null, unfinished = false, progress = null)
