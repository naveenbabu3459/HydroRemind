package com.example.hydroremind

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class WaterWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_DRINK = "com.example.hydroremind.ACTION_DRINK"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WaterWidget::class.java))
            for (id in ids) {
                updateAppWidget(context, manager, id)
            }
        }

        private fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
            val consumed = prefs.getInt("consumed_ml", 0)

            val views = RemoteViews(context.packageName, R.layout.water_widget)
            views.setTextViewText(R.id.appwidget_text, "$consumed / 2000 mL")

            val drinkIntent = Intent(context, WaterWidget::class.java).apply {
                action = ACTION_DRINK
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                0,
                drinkIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_widget_drink, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_DRINK) {
            val prefs = context.getSharedPreferences("hydro_prefs", Context.MODE_PRIVATE)
            val current = prefs.getInt("consumed_ml", 0)
            prefs.edit().putInt("consumed_ml", current + 250).apply()
            updateAllWidgets(context)
        }
    }
}
