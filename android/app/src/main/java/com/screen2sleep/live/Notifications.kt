package com.screen2sleep.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.screen2sleep.MainActivity
import com.screen2sleep.R
import com.screen2sleep.data.NudgeAction
import com.screen2sleep.ui.clock
import com.screen2sleep.ui.notificationsAllowed
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Yunus's messages. Wording follows the project rules: ranges, hedged, the person decides. */
object Notifications {
    private const val CHANNEL_NUDGE = "yunus_nudges"
    private const val CHANNEL_EVENING = "evening_mode"
    private const val CHANNEL_MORNING = "morning_diary"
    const val EVENING_ID = 1
    private const val PROMPT_ID = 2
    private const val MORNING_ID = 3
    private const val NUDGE_BASE_ID = 1000

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_NUDGE, "Yunus'un mesajları", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Yatış saatinden önce, gecede en fazla 2 hatırlatma."
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_EVENING, "Akşam modu", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Akşam modu açıkken görünen sessiz bildirim."
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MORNING, "Sabah günlüğü", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Kalkıştan yarım saat sonra, günlük boşsa tek bir hatırlatma."
            },
        )
    }

    private fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun action(
        context: Context,
        nudgeId: Long,
        action: String,
        label: String,
    ): NotificationCompat.Action {
        val intent =
            Intent(context, NudgeActionReceiver::class.java)
                .setAction(action)
                .putExtra(NudgeActionReceiver.EXTRA_ID, nudgeId)
        val pi = PendingIntent.getBroadcast(context, (nudgeId * 10 + action.hashCode() % 10).toInt(), intent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action(0, label, pi)
    }

    fun nudgeText(
        p: LivePrediction,
        nowMs: Long,
    ): Pair<String, String> {
        val (low, high) = p.remainingMin(nowMs)
        val bed = Instant.ofEpochMilli(p.bedtimeMs).atZone(ZoneId.systemDefault()).toLocalTime()
        val title = "Bu oturum genelde ${range(low, high)} daha sürüyor"
        val cost = p.cost
        val costText =
            if (cost.highMin >= 1) {
                "; senin gecelerinde bu yaklaşık ${range(cost.lowMin, cost.highMin)} daha az uyku demek"
            } else {
                ""
            }
        val body =
            "${p.label} ${p.elapsedMin.roundToInt()} dakikadır açık ve yatış saatin ${clock(bed.hour * 60 + bed.minute)}. " +
                "Böyle devam edersen biraz geçebilirsin$costText. Kısa bir mola ister misin?"
        return title to body
    }

    /** "10–25 dk", or "7 dk'ya kadar" when the low end rounds to zero (a "0–7" range reads oddly). */
    fun range(
        low: Double,
        high: Double,
    ): String {
        val lo = low.roundToInt()
        val hi = maxOf(high.roundToInt(), 1)
        return when {
            lo < 1 -> "$hi dk'ya kadar"
            lo >= hi -> "yaklaşık $hi dk"
            else -> "$lo–$hi dk"
        }
    }

    fun postNudge(
        context: Context,
        nudgeId: Long,
        p: LivePrediction,
        nowMs: Long,
    ) {
        if (!notificationsAllowed(context)) return
        val (title, body) = nudgeText(p, nowMs)
        post(context, nudgeId, title, body)
    }

    /** For the pilot diagnostics screen: shows what a nudge looks like without waiting for an evening. */
    fun postSample(context: Context) {
        if (!notificationsAllowed(context)) return
        post(
            context,
            0,
            "Bu oturum genelde 10–25 dk daha sürüyor",
            "Instagram 15 dakikadır açık ve yatış saatin 00:00. Böyle devam edersen biraz geçebilirsin; senin " +
                "gecelerinde bu yaklaşık 1–9 dk daha az uyku demek. Kısa bir mola ister misin?",
        )
    }

    private fun post(
        context: Context,
        nudgeId: Long,
        title: String,
        body: String,
    ) {
        val n =
            NotificationCompat
                .Builder(context, CHANNEL_NUDGE)
                .setSmallIcon(R.drawable.ic_stat_yunus)
                .setLargeIcon(BitmapFactory.decodeResource(context.resources, R.drawable.yunus_clock))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setSubText("Yunus")
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .addAction(action(context, nudgeId, NudgeAction.OK, "Tamam"))
                .addAction(action(context, nudgeId, NudgeAction.IMPORTANT, "Bu önemli"))
                .addAction(action(context, nudgeId, NudgeAction.SILENCE, "Bu gece sus"))
                .build()
        notify(context, nudgeIdToNotification(nudgeId), n)
    }

    fun nudgeIdToNotification(nudgeId: Long): Int = NUDGE_BASE_ID + (nudgeId % 100_000).toInt()

    fun eveningOngoing(
        context: Context,
        bedtimeMin: Int,
    ): Notification {
        val stop =
            PendingIntent.getService(
                context,
                1,
                Intent(context, EveningService::class.java).setAction(EveningService.ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat
            .Builder(context, CHANNEL_EVENING)
            .setSmallIcon(R.drawable.ic_stat_yunus)
            .setContentTitle("Akşam modu açık")
            .setContentText("Yatış saatine (${clock(bedtimeMin)}) kadar yanındayım.")
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .addAction(NotificationCompat.Action(0, "Durdur", stop))
            .build()
    }

    fun postMorning(context: Context) {
        if (!notificationsAllowed(context)) return
        val open =
            PendingIntent.getActivity(
                context,
                3,
                Intent(context, MainActivity::class.java)
                    .putExtra(LaunchRequests.EXTRA_OPEN, LaunchRequests.OPEN_DIARY)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val n =
            NotificationCompat
                .Builder(context, CHANNEL_MORNING)
                .setSmallIcon(R.drawable.ic_stat_yunus)
                .setLargeIcon(BitmapFactory.decodeResource(context.resources, R.drawable.yunus_sleepy))
                .setContentTitle("Günaydın!")
                .setContentText("Dün geceyi 30 saniyede anlatır mısın?")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        notify(context, MORNING_ID, n)
    }

    /** Android 12+ may refuse to start the evening mode in the background; then one tap starts it. */
    fun promptEvening(context: Context) {
        if (!notificationsAllowed(context)) return
        val start =
            PendingIntent.getForegroundService(
                context,
                2,
                Intent(context, EveningService::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val n =
            NotificationCompat
                .Builder(context, CHANNEL_EVENING)
                .setSmallIcon(R.drawable.ic_stat_yunus)
                .setContentTitle("Akşam modu başlasın mı?")
                .setContentText("Yatış saatine bir saat var. Dokun, yanında olayım.")
                .setContentIntent(start)
                .setAutoCancel(true)
                .addAction(NotificationCompat.Action(0, "Başlat", start))
                .build()
        notify(context, PROMPT_ID, n)
    }

    fun cancel(
        context: Context,
        id: Int,
    ) = NotificationManagerCompat.from(context).cancel(id)

    @Suppress("MissingPermission") // checked by notificationsAllowed()
    private fun notify(
        context: Context,
        id: Int,
        n: Notification,
    ) {
        if (notificationsAllowed(context)) NotificationManagerCompat.from(context).notify(id, n)
    }
}
