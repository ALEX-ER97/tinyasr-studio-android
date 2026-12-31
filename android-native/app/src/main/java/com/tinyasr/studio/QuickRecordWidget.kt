package com.tinyasr.studio

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * 4×1 Home Screen Quick-Record Widget (opens TinyASR Studio straight into live recording).
 */
class QuickRecordWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_WIDGET_RECORD
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context, 2001, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        for (id in appWidgetIds) {
            val rv = RemoteViews(context.packageName, R.layout.widget_quick_record)
            rv.setOnClickPendingIntent(R.id.widget_root, pi)
            manager.updateAppWidget(id, rv)
        }
    }
}

/**
 * 1×1 Compact Home Screen Quick-Record Icon Widget.
 */
class QuickRecordWidgetSmall : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_WIDGET_RECORD
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context, 2002, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        for (id in appWidgetIds) {
            val rv = RemoteViews(context.packageName, R.layout.widget_quick_record_small)
            rv.setOnClickPendingIntent(R.id.widget_small_root, pi)
            manager.updateAppWidget(id, rv)
        }
    }
}
