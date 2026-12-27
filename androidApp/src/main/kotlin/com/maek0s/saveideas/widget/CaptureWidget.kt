package com.maek0s.saveideas.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.maek0s.saveideas.R

class CaptureWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        // The request code tells them apart: Android does not compare the extras.
        fun open(code: Int, dictate: Boolean) = PendingIntent.getActivity(
            context, code, QuickCaptureActivity.intent(context, dictate),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val view = RemoteViews(context.packageName, R.layout.capture_widget).apply {
            setOnClickPendingIntent(android.R.id.background, open(0, dictate = false))
            setOnClickPendingIntent(R.id.capture_widget_dictate, open(1, dictate = true))
        }
        manager.updateAppWidget(widgetIds, view)
    }
}
