package com.screen2sleep.live

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.screen2sleep.MainActivity
import com.screen2sleep.R
import com.screen2sleep.data.NudgeAction
import com.screen2sleep.sleep.DiaryDraft
import com.screen2sleep.sleep.Stats
import com.screen2sleep.ui.clock
import com.screen2sleep.ui.notificationsAllowed
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** The app's reminders. Wording follows the project rules: ranges, hedged, the person decides. */
object Notifications {
    private const val CHANNEL_NUDGE = "evening_nudges"

    /** Channel id used by earlier builds; removed so the old name does not linger in system settings. */
    private const val OLD_CHANNEL_NUDGE = "yunus_nudges"
    private const val CHANNEL_EVENING = "evening_mode"
    private const val CHANNEL_MORNING = "morning_diary"
    private const val CHANNEL_WEEKLY = "weekly_summary"
    const val EVENING_ID = 1
    private const val PROMPT_ID = 2
    const val MORNING_ID = 3
    private const val WEEKLY_ID = 4
    private const val NUDGE_BASE_ID = 1000

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)

        fun channel(
            id: String,
            name: Int,
            desc: Int,
            importance: Int,
        ) = nm.createNotificationChannel(
            NotificationChannel(id, context.getString(name), importance).apply { description = context.getString(desc) },
        )
        nm.deleteNotificationChannel(OLD_CHANNEL_NUDGE)
        channel(CHANNEL_NUDGE, R.string.ch_nudge, R.string.ch_nudge_desc, NotificationManager.IMPORTANCE_DEFAULT)
        channel(CHANNEL_EVENING, R.string.ch_evening, R.string.ch_evening_desc, NotificationManager.IMPORTANCE_LOW)
        channel(CHANNEL_MORNING, R.string.ch_morning, R.string.ch_morning_desc, NotificationManager.IMPORTANCE_DEFAULT)
        channel(CHANNEL_WEEKLY, R.string.ch_weekly, R.string.ch_weekly_desc, NotificationManager.IMPORTANCE_LOW)
    }

    private fun openApp(
        context: Context,
        open: String? = null,
        code: Int = 0,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            code,
            Intent(context, MainActivity::class.java)
                .apply { open?.let { putExtra(LaunchRequests.EXTRA_OPEN, it) } }
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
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
        context: Context,
        p: LivePrediction,
        nowMs: Long,
    ): Pair<String, String> {
        val (low, high) = p.remainingMin(nowMs)
        val bed = Instant.ofEpochMilli(p.bedtimeMs).atZone(ZoneId.systemDefault()).toLocalTime()
        val toBed = maxOf(0, ((p.bedtimeMs - nowMs) / 60_000L).toInt())
        val title = context.getString(R.string.nudge_title, p.label, toBed)
        val cost = p.cost
        val costText = if (cost.highMin >= 1) " " + context.getString(R.string.nudge_cost, range(context, cost.lowMin, cost.highMin)) else ""
        val why = reasons(context, p.reasons)?.let { " " + context.getString(R.string.nudge_why, it) } ?: ""
        val body = context.getString(R.string.nudge_body, range(context, low, high), clock(bed.hour * 60 + bed.minute)) + costText + why
        return title to body
    }

    /** "10–25 dk", or "7 dk'ya kadar" when the low end rounds to zero (a "0–7" range reads oddly). */
    fun range(
        context: Context,
        low: Double,
        high: Double,
    ): String {
        val lo = low.roundToInt()
        val hi = maxOf(high.roundToInt(), 1)
        return when {
            lo < 1 -> context.getString(R.string.range_upto, hi)
            lo >= hi -> context.getString(R.string.range_about, hi)
            else -> context.getString(R.string.range_span, lo, hi)
        }
    }

    fun reasonText(
        context: Context,
        r: Reason,
    ): String =
        context.getString(
            when (r) {
                Reason.APP_HISTORY -> R.string.reason_app_history
                Reason.PAST_THIS_POINT -> R.string.reason_past_point
                Reason.ALREADY_LONG -> R.string.reason_already_long
                Reason.APP_KIND -> R.string.reason_app_kind
                Reason.LATE_HOUR -> R.string.reason_late
                Reason.BUSY_DAY -> R.string.reason_busy_day
                Reason.WEEKEND -> R.string.reason_weekend
                Reason.PERSONAL -> R.string.reason_personal
            },
        )

    /** "saat geç, bu uygulamadaki oturumların genelde uzun", or null when nothing stood out. */
    fun reasons(
        context: Context,
        rs: List<Reason>,
    ): String? = rs.takeIf { it.isNotEmpty() }?.joinToString(", ") { reasonText(context, it) }

    fun postNudge(
        context: Context,
        nudgeId: Long,
        p: LivePrediction,
        nowMs: Long,
    ) {
        if (!notificationsAllowed(context)) return
        val (title, body) = nudgeText(context, p, nowMs)
        post(context, nudgeId, title, body)
    }

    /** For the pilot diagnostics screen: shows what a nudge looks like without waiting for an evening. */
    fun postSample(context: Context) {
        if (!notificationsAllowed(context)) return
        post(
            context,
            0,
            context.getString(R.string.nudge_title, "Instagram", 8),
            context.getString(R.string.nudge_body, range(context, 10.0, 25.0), "00:00") + " " +
                context.getString(R.string.nudge_cost, range(context, 1.0, 9.0)) + " " +
                context.getString(R.string.nudge_why, reasons(context, listOf(Reason.LATE_HOUR, Reason.APP_HISTORY))),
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
                .setSmallIcon(R.drawable.ic_stat_rings)
                .setColor(context.getColor(R.color.brand))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setSubText(context.getString(R.string.tonight))
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .addAction(action(context, nudgeId, NudgeAction.OK, context.getString(R.string.nudge_ok)))
                .addAction(action(context, nudgeId, NudgeAction.IMPORTANT, context.getString(R.string.nudge_important)))
                .addAction(action(context, nudgeId, NudgeAction.SILENCE, context.getString(R.string.nudge_silence)))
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
            .setSmallIcon(R.drawable.ic_stat_rings)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle(context.getString(R.string.evening_on))
            .setContentText(context.getString(R.string.evening_bedtime, clock(bedtimeMin)))
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .addAction(NotificationCompat.Action(0, context.getString(R.string.stop), stop))
            .build()
    }

    /**
     * The morning diary prompt. When last night's bedtime and wake time were measured (phone use or a watch,
     * never the plan), it shows them and offers a one-tap save with a quality; otherwise it only opens the diary.
     */
    fun postMorning(
        context: Context,
        draft: DiaryDraft? = null,
    ) {
        if (!notificationsAllowed(context)) return
        val quick = draft?.takeIf { it.existing == null && (it.fromWatch || (it.bedFromPhone && it.wakeFromPhone)) }
        val body =
            quick?.let { context.getString(R.string.morning_quick_body, clock(it.inBedMin), clock(it.wakeMin)) }
                ?: context.getString(R.string.morning_body)
        val b =
            NotificationCompat
                .Builder(context, CHANNEL_MORNING)
                .setSmallIcon(R.drawable.ic_stat_rings)
                .setColor(context.getColor(R.color.brand))
                .setContentTitle(context.getString(R.string.morning_title))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(openApp(context, LaunchRequests.OPEN_DIARY, 3))
                .setAutoCancel(true)
        quick?.let { d ->
            listOf(4 to R.string.quality_good, 3 to R.string.quality_ok, 2 to R.string.quality_bad).forEach { (q, label) ->
                val intent =
                    Intent(context, DiaryQuickReceiver::class.java)
                        .setAction(DiaryQuickReceiver.ACTION)
                        .putExtra(DiaryQuickReceiver.EXTRA_NIGHT, d.night)
                        .putExtra(DiaryQuickReceiver.EXTRA_IN_BED, d.inBedMin)
                        .putExtra(DiaryQuickReceiver.EXTRA_WAKE, d.wakeMin)
                        .putExtra(DiaryQuickReceiver.EXTRA_QUALITY, q)
                val pi = PendingIntent.getBroadcast(context, 300 + q, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                b.addAction(NotificationCompat.Action(0, context.getString(label), pi))
            }
        }
        notify(context, MORNING_ID, b.build())
    }

    /** "5/7 gece zamanında · ort. gecikme 12 dk (önceki hafta 20 dk)". Tapping opens the statistics. */
    fun postWeekly(
        context: Context,
        week: Stats,
    ) {
        if (!notificationsAllowed(context)) return
        var body = context.getString(R.string.weekly_on_time, week.onTimeNights, week.nightsWithData)
        week.avgPastMin?.roundToInt()?.let { body += " · " + context.getString(R.string.weekly_avg, it) }
        week.prevAvgPastMin?.roundToInt()?.let { body += " " + context.getString(R.string.weekly_prev, it) }
        val n =
            NotificationCompat
                .Builder(context, CHANNEL_WEEKLY)
                .setSmallIcon(R.drawable.ic_stat_rings)
                .setColor(context.getColor(R.color.brand))
                .setContentTitle(context.getString(R.string.weekly_title))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(openApp(context, LaunchRequests.OPEN_STATS, 4))
                .setAutoCancel(true)
                .build()
        notify(context, WEEKLY_ID, n)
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
                .setSmallIcon(R.drawable.ic_stat_rings)
                .setColor(context.getColor(R.color.brand))
                .setContentTitle(context.getString(R.string.evening_prompt_title))
                .setContentText(context.getString(R.string.evening_prompt_body))
                .setContentIntent(start)
                .setAutoCancel(true)
                .addAction(NotificationCompat.Action(0, context.getString(R.string.start), start))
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
