package com.screen2sleep.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import com.screen2sleep.Screen2SleepApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The small (2x2) launcher widget: only the rings of the last 7 nights and their three counts. */
class RingsSmallWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        val pending = goAsync()
        val app = context.applicationContext as Screen2SleepApp
        app.scope.launch(Dispatchers.IO) {
            try {
                RingsWidget.updateSmall(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }
}
