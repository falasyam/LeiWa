package com.falasyam.leiwa.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.falasyam.leiwa.MainActivity
import com.falasyam.leiwa.R

/**
 * Home Screen Widget providing 1-tap shortcuts to launch LeiWa directly
 * into PRO, LEITZ LOOK, M-D (Screen-Off), or VIDEO mode.
 */
class LeiWaAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_leiwa_shortcuts)
            views.setOnClickPendingIntent(R.id.btn_widget_pro, launchModeIntent(context, "PRO", 101))
            views.setOnClickPendingIntent(R.id.btn_widget_look, launchModeIntent(context, "LEITZ_LOOK", 102))
            views.setOnClickPendingIntent(R.id.btn_widget_video, launchModeIntent(context, "VIDEO", 103))
            views.setOnClickPendingIntent(R.id.btn_widget_photo, launchModeIntent(context, "FOTO", 104))
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun launchModeIntent(context: Context, mode: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("leiwa_mode", mode)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
