package com.maek0s.saveideas.development

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.os.Build
import com.maek0s.saveideas.MainActivity
import com.maek0s.saveideas.R
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.needsUser
import com.maek0s.saveideas.ui.developmentLabel
import com.maek0s.saveideas.ui.developmentNotice
import com.maek0s.saveideas.ui.waitingSummary

private const val PREFERENCES = "development_notices"
private const val ANNOUNCED = "announced"
private const val IDEA_NOTICE = 1
private const val SUMMARY_NOTICE = 2
private const val ANSWER_NOTICE = 3
private const val ANSWERED = "answered"

/** What is said of an idea that waits for the user: the same news is told only once. */
internal fun newsOf(idea: Idea): String = "${idea.id}|${idea.progress?.stage}|${idea.progress?.proposalUrl.orEmpty()}"

/** Tells once each time the development of an idea starts to need the user. */
internal class DevelopmentNotices(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    /** With the app [visible] the user is already seeing it, so it only counts as told. */
    @Synchronized
    fun sync(ideas: List<Idea>, visible: Boolean) {
        tellAnswers(ideas)
        val waiting = ideas.filter(Idea::needsUser)
        val told = preferences.getStringSet(ANNOUNCED, emptySet()).orEmpty()
        val news = waiting.mapTo(mutableSetOf(), ::newsOf)
        if (news == told) return
        val waitingIds = waiting.mapTo(mutableSetOf(), Idea::id)
        for (id in told.map { it.substringBefore('|') } - waitingIds) manager.cancel(id, IDEA_NOTICE)
        if (!visible) waiting.filter { newsOf(it) !in told }.forEach(::show)
        preferences.edit().putStringSet(ANNOUNCED, news).apply()
    }

    /** Also with the app visible: an answer may belong to an idea that is not on screen. */
    private fun tellAnswers(ideas: List<Idea>) {
        val told = preferences.getStringSet(ANSWERED, emptySet()).orEmpty()
        fun newsOfAnswer(idea: Idea) = "${idea.id}|${idea.answer?.text.hashCode()}"
        val answered = ideas.filter { it.answer != null }
        val news = answered.mapTo(mutableSetOf(), ::newsOfAnswer)
        if (news == told) return
        for (idea in answered.filter { newsOfAnswer(it) !in told }) {
            val text = idea.answer?.text.orEmpty()
            val title = "Claude ha respondido: ${idea.title}"
            manager.notify(idea.id, ANSWER_NOTICE, notice("answers", "Respuestas de Claude", title, text, idea))
        }
        preferences.edit().putStringSet(ANSWERED, news).apply()
    }

    private fun show(idea: Idea) {
        val text = "${developmentLabel(idea)}. ${developmentNotice(idea).orEmpty()}"
        manager.notify(idea.id, IDEA_NOTICE, notice("development", "Ideas en desarrollo", idea.title, text, idea))
    }

    /** Shows everything that waits for the user, or nothing when nothing does. */
    fun showSummary(ideas: List<Idea>) {
        val summary = waitingSummary(ideas) ?: return manager.cancel(SUMMARY_NOTICE)
        val waiting = ideas.filter(Idea::needsUser)
        val text = waiting.joinToString("\n") { "${it.title}: ${developmentLabel(it).replaceFirstChar(Char::lowercase)}" }
        manager.notify(
            SUMMARY_NOTICE,
            notice("development_summary", "Resumen diario de pendientes", summary, text, waiting.singleOrNull()),
        )
    }

    /** Opens the development of [idea] or, without one, the list. */
    private fun notice(channel: String, channelName: String, title: String, text: String, idea: Idea?): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT))
            Notification.Builder(context, channel)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val open = PendingIntent.getActivity(
            context, 0,
            MainActivity.openDevelopment(context, idea?.id).setData(Uri.parse("saveideas://development/${idea?.id.orEmpty()}")),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return builder.setSmallIcon(R.drawable.notification_icon).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build()
    }
}
