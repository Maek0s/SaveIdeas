package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.ClaudeAnswer
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaProgress
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.domain.completed

private const val HOUR = 3_600_000L

/** The checks of a proposal take less than half an hour, so by then something has stopped. */
internal const val STALLED_AFTER = 2 * HOUR

/** A development usually proposes its changes well before. */
internal const val SILENT_AFTER = 3 * HOUR

private const val BACKGROUND_LIMIT = 72 * HOUR

/** Only a proposal accepted after this moment finishes the idea; null when no proposal can finish it. */
internal fun Idea.awaitingProposalSince(): Long? {
    if (completion != null || submission == null && unconfirmedSendAt == null) return null
    return listOfNotNull(submission?.sentAt, unconfirmedSendAt, reopenedAt).max()
}

/** Whether to ask about the idea while the app is closed: older or accepted ones wait until it is opened. */
fun Idea.watchedAt(now: Long): Boolean {
    val since = awaitingProposalSince() ?: return false
    return progress?.stage != DevelopmentStage.Testing && now - since < BACKGROUND_LIMIT
}

/** The idea as its [own] proposals leave it at [now]; all of them must be there. */
internal fun Idea.following(own: List<Proposal>, now: Long): Idea {
    val since = awaitingProposalSince() ?: return this
    val open = own.filter(Proposal::open)
    val accepted = own.filter { it.mergedAt != null && it.mergedAt > since }
    val heard = hearing(open + accepted, now)
    val latest = accepted.maxByOrNull { it.mergedAt ?: since }
    val known = progress?.checks.orEmpty()
    return when {
        open.isNotEmpty() -> heard.copy(progress = progressOf(open, known, now))
        latest != null -> {
            val checks = accepted.flatMap(Proposal::checks).withDone(known)
            if (checks.all(ManualCheck::done)) {
                // GitHub sets mergedAt: with this clock behind, reopening could look earlier than the acceptance it undoes.
                heard.completed(IdeaCompletion(maxOf(now, latest.mergedAt ?: now), latest.url))
            } else heard.copy(progress = IdeaProgress(DevelopmentStage.Testing, latest.url, checks = checks))
        }
        // The source leaves out old proposals, but what was accepted stays accepted.
        progress?.stage == DevelopmentStage.Testing -> heard
        // Taken back by the user, or never known to have arrived: silence says nothing.
        submission?.sentAt != since || now - since < SILENT_AFTER -> heard.copy(progress = null)
        else -> heard.copy(progress = IdeaProgress(DevelopmentStage.Silent))
    }
}

/** With the latest answer among [proposals]; the same one keeps when it was first read. */
private fun Idea.hearing(proposals: List<Proposal>, now: Long): Idea {
    val latest = proposals.filter { it.answer != null }.maxByOrNull { it.updatedAt ?: it.mergedAt ?: 0 } ?: return this
    val text = latest.answer ?: return this
    return if (text == answer?.text) this else copy(answer = ClaudeAnswer(text, latest.url, now))
}

private fun progressOf(open: List<Proposal>, known: List<ManualCheck>, now: Long): IdeaProgress {
    val blocked = open.find { it.attention != null }
    if (blocked != null) {
        return IdeaProgress(DevelopmentStage.Blocked, blocked.url, blocked.attention?.ifEmpty { null }, known)
    }
    val latest = open.maxBy { it.updatedAt ?: now }
    val stalled = now - (latest.updatedAt ?: now) >= STALLED_AFTER
    return IdeaProgress(if (stalled) DevelopmentStage.Stalled else DevelopmentStage.Checking, latest.url, checks = known)
}

/** One of each text, done if it is in any place. */
private fun List<ManualCheck>.withDone(known: List<ManualCheck>): List<ManualCheck> {
    val done = (this + known).filter(ManualCheck::done).mapTo(mutableSetOf(), ManualCheck::text)
    return map(ManualCheck::text).distinct().map { ManualCheck(it, it in done) }
}
