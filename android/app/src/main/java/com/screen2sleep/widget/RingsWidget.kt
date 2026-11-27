package com.screen2sleep.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.RemoteViews
import com.screen2sleep.MainActivity
import com.screen2sleep.R
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.Steadiness
import com.screen2sleep.live.LaunchRequests
import com.screen2sleep.ui.RingsArt
import com.screen2sleep.ui.RingsLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Launcher widget "Uyku halkaları": the same card as in the app: the three rings of the last 7 nights (screen,
 * bedtime, wake-up) and one count per ring. Tapping it opens the rings in the app. All data comes from the phone.
 * The rings are their own square image next to the text, so no widget size can crop them.
 */
class RingsWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        val pending = goAsync()
        val app = context.applicationContext as Screen2SleepApp
        app.scope.launch(Dispatchers.IO) {
            try {
                update(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Redraw every placed widget, large and small; cheap no-op when there is none. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val large = manager.getAppWidgetIds(ComponentName(context, RingsWidget::class.java))
            val small = manager.getAppWidgetIds(ComponentName(context, RingsSmallWidget::class.java))
            if (large.isEmpty() && small.isEmpty()) return
            val app = context.applicationContext as Screen2SleepApp
            app.scope.launch(Dispatchers.IO) {
                if (large.isNotEmpty()) runCatching { update(context, manager, large) }
                if (small.isNotEmpty()) runCatching { updateSmall(context, manager, small) }
            }
        }

        /** The small (2x2) widget: the rings and one line with the three counts. */
        internal suspend fun updateSmall(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
        ) {
            val app = context.applicationContext as Screen2SleepApp
            val s = app.settings.current()
            val week = if (s.onboarded) runCatching { app.sleep.stats(s, 7) }.getOrNull() else null
            val counts = RingsLook.counts(week)
            val views =
                RemoteViews(context.packageName, R.layout.widget_rings_small).apply {
                    setImageViewBitmap(R.id.art, drawRings(context, RingsLook.shares(week)))
                    setTextViewText(R.id.counts, counts.joinToString("  ") { it.text })
                    setContentDescription(
                        R.id.root,
                        context.getString(R.string.widget_label) + ". " +
                            context.getString(R.string.rings_counts_desc, counts[0].text, counts[1].text, counts[2].text),
                    )
                    setOnClickPendingIntent(R.id.root, openRings(context))
                }
            manager.updateAppWidget(ids, views)
        }

        private fun openRings(context: Context): PendingIntent =
            PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java)
                    .putExtra(LaunchRequests.EXTRA_OPEN, LaunchRequests.OPEN_RINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        internal suspend fun update(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
        ) {
            val app = context.applicationContext as Screen2SleepApp
            val s = app.settings.current()
            val steadiness = if (s.onboarded) runCatching { app.sleep.steadiness(s) }.getOrDefault(Steadiness.UNKNOWN) else Steadiness.UNKNOWN
            val week = if (s.onboarded) runCatching { app.sleep.stats(s, 7) }.getOrNull() else null
            val art = drawRings(context, RingsLook.shares(week))
            val counts = RingsLook.counts(week)
            val open = openRings(context)
            val title = context.getString(RingsLook.title(steadiness))
            val views =
                RemoteViews(context.packageName, R.layout.widget_rings).apply {
                    setImageViewBitmap(R.id.art, art)
                    // Labels from the app's own context, so they follow the in-app language like the numbers do.
                    setTextViewText(R.id.label, context.getString(R.string.widget_label))
                    setTextViewText(R.id.ring_screen_label, context.getString(R.string.ring_screen))
                    setTextViewText(R.id.ring_bed_label, context.getString(R.string.ring_bed))
                    setTextViewText(R.id.ring_wake_label, context.getString(R.string.ring_wake))
                    setTextViewText(R.id.title, title)
                    setTextViewText(R.id.screen, counts[0].text)
                    setTextViewText(R.id.bed, counts[1].text)
                    setTextViewText(R.id.wake, counts[2].text)
                    setContentDescription(
                        R.id.root,
                        context.getString(R.string.rings_desc, title) + ". " +
                            context.getString(R.string.rings_counts_desc, counts[0].text, counts[1].text, counts[2].text),
                    )
                    setOnClickPendingIntent(R.id.root, open)
                }
            manager.updateAppWidget(ids, views)
        }

        /** The rings alone, as a square bitmap; the layout scales it to fit the widget's height. */
        private fun drawRings(
            context: Context,
            shares: List<Float?>,
        ): Bitmap {
            val side = (120 * context.resources.displayMetrics.density).toInt().coerceAtMost(480)
            val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            RingsArt.draw(Canvas(bmp), side / 2f, side / 2f, side / 2f / RingsArt.EXTENT, shares)
            return bmp
        }
    }
}
