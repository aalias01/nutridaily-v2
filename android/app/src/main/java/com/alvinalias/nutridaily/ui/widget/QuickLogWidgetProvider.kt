package com.alvinalias.nutridaily.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.alvinalias.nutridaily.R
import com.alvinalias.nutridaily.ui.MainActivity

/**
 * Home-screen Quick Log widget giving one-tap entry to My Foods / Staples, Log with AI, and Insights.
 */
class QuickLogWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "com.alvinalias.nutridaily.EXTRA_OPEN_TAB"
        const val TAB_MY_FOODS = "my_foods"
        const val TAB_LOG_AI = "log_ai"
        const val TAB_INSIGHTS = "insights"

        internal fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_log)
            views.setOnClickPendingIntent(
                R.id.widget_btn_foods,
                launchTabPendingIntent(context, TAB_MY_FOODS, requestCode = 101)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_log_ai,
                launchTabPendingIntent(context, TAB_LOG_AI, requestCode = 102)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_insights,
                launchTabPendingIntent(context, TAB_INSIGHTS, requestCode = 103)
            )
            return views
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context))
        }

        private fun launchTabPendingIntent(
            context: Context,
            tab: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, tab)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
