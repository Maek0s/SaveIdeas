package com.maek0s.saveideas.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.maek0s.saveideas.R

class CaptureWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        val capture = Intent(context, QuickCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val action = PendingIntent.getActivity(context, 0, capture, PendingIntent.FLAG_IMMUTABLE)
        val view = RemoteViews(context.packageName, R.layout.capture_widget).apply {
            setOnClickPendingIntent(android.R.id.background, action)
        }
        manager.updateAppWidget(widgetIds, view)
    }
}
