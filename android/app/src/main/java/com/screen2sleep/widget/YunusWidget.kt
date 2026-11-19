package com.screen2sleep.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.screen2sleep.MainActivity
import com.screen2sleep.R
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.SeaDepth
import com.screen2sleep.live.LaunchRequests
import com.screen2sleep.ui.SeaLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Launcher widget "Yunus": the same sea as the in-app card, with Yunus at the depth of the last 7 nights and
 * three small numbers. Tapping it opens Yunus's sea in the app. All data comes from the phone.
 */
class YunusWidget : AppWidgetProvider() {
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
        /** Redraw every placed widget; cheap no-op when there is none. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, YunusWidget::class.java))
            if (ids.isEmpty()) return
            val app = context.applicationContext as Screen2SleepApp
            app.scope.launch(Dispatchers.IO) { runCatching { update(context, manager, ids) } }
        }

        private suspend fun update(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
        ) {
            val app = context.applicationContext as Screen2SleepApp
            val s = app.settings.current()
            val depth = if (s.onboarded) runCatching { app.sleep.depth(s) }.getOrDefault(SeaDepth.UNKNOWN) else SeaDepth.UNKNOWN
            val week = if (s.onboarded) runCatching { app.sleep.stats(s, 7) }.getOrNull() else null
            val sea = drawSea(context, depth)
            val open =
                PendingIntent.getActivity(
                    context,
                    10,
                    Intent(context, MainActivity::class.java)
                        .putExtra(LaunchRequests.EXTRA_OPEN, LaunchRequests.OPEN_SEA)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val views =
                RemoteViews(context.packageName, R.layout.widget_yunus).apply {
                    setImageViewBitmap(R.id.sea, sea)
                    setTextViewText(R.id.title, context.getString(SeaLook.title(depth)))
                    setTextViewText(R.id.onTime, week?.let { "${it.onTimeNights}/${it.nightsWithData}" } ?: "—")
                    setTextViewText(R.id.avg, week?.avgPastMin?.roundToInt()?.let { "$it ${context.getString(R.string.unit_min)}" } ?: "—")
                    setTextViewText(R.id.last, week?.nights?.lastOrNull()?.pastMin?.roundToInt()?.let { "$it ${context.getString(R.string.unit_min)}" } ?: "—")
                    setContentDescription(R.id.root, "Yunus: " + context.getString(SeaLook.title(depth)))
                    setOnClickPendingIntent(R.id.root, open)
                }
            manager.updateAppWidget(ids, views)
        }

        /** The sea as a rounded bitmap: gradient, a few bubbles and Yunus at his depth (right side). */
        private fun drawSea(
            context: Context,
            depth: SeaDepth,
        ): Bitmap {
            val d = context.resources.displayMetrics.density
            val w = (320 * d).toInt().coerceAtMost(960)
            val h = (150 * d).toInt().coerceAtMost(450)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val r = 20 * d
            c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Path.Direction.CW) })
            val colors = SeaLook.colors(depth).map { it.toArgb() }.toIntArray()
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), colors, null, Shader.TileMode.CLAMP) })
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d; color = 0x29FFFFFF }
            listOf(0.08f to 0.75f, 0.92f to 0.6f, 0.83f to 0.2f, 0.5f to 0.9f).forEachIndexed { i, (x, y) -> c.drawCircle(w * x, h * y, (3 + i % 3 * 2) * d, ring) }
            BitmapFactory.decodeResource(context.resources, R.drawable.yunus_float)?.let { y ->
                val size = (h * 0.78f).toInt()
                val cx = w * 0.74f
                val cy = h * SeaLook.depth(depth)
                c.drawBitmap(y, null, RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            return bmp
        }
    }
}
