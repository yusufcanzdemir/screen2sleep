package com.screen2sleep.sleep

import android.content.Context
import android.content.pm.PackageManager
import androidx.work.WorkManager
import com.screen2sleep.core.modelb.ModelB
import com.screen2sleep.core.modelb.ModelBParams
import com.screen2sleep.core.modelb.NightSums
import com.screen2sleep.core.modelb.RegularityGroup
import com.screen2sleep.core.modelb.SleepCost
import com.screen2sleep.core.modelb.Slope
import com.screen2sleep.core.night.MeasuredNight
import com.screen2sleep.core.night.NightUse
import com.screen2sleep.core.night.Nights
import com.screen2sleep.core.night.Steadiness
import com.screen2sleep.core.session.SessionBuilder
import com.screen2sleep.core.usage.UsageEventTypes
import com.screen2sleep.core.usage.UsageSync
import com.screen2sleep.core.usage.toAppEvent
import com.screen2sleep.data.DiaryDao
import com.screen2sleep.data.DiaryEntry
import com.screen2sleep.data.NightArmDao
import com.screen2sleep.data.NudgeDao
import com.screen2sleep.data.UsageDao
import com.screen2sleep.health.HealthSleep
import com.screen2sleep.live.EveningScheduler
import com.screen2sleep.live.EveningService
import com.screen2sleep.settings.SettingsStore
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.usage.hasUsageAccess
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sqrt

/** One evening in the statistics. Null means no data for that night, never zero. */
data class NightStat(
    val night: Long,
    val pastMin: Double?,
    val asleepMin: Double?,
    val bedMin: Int?,
    /** Wake time, minutes after 00:00 of the evening's date (07:00 next morning = 1860); null without a diary or watch. */
    val wakeMin: Int? = null,
)

/** One sleep ring: nights that met its rule out of the nights we know. Nights without data are left out, not failed. */
data class RingCount(
    val hit: Int,
    val known: Int,
) {
    val share: Float? get() = if (known > 0) hit.toFloat() / known else null
    val text: String get() = if (known > 0) "$hit/$known" else "—"
}

/** One night in the ring history: true = the ring's rule held, false = it did not, null = no data. */
data class NightMark(
    val night: Long,
    val screen: Boolean?,
    val bed: Boolean?,
    val wake: Boolean?,
)

/**
 * The three sleep rings, outside in, from evening to morning: put the phone down by the bedtime, went to bed
 * near the target, got up near the planned wake time. The dot in the middle is the sleep itself.
 */
data class NightRings(
    val screen: RingCount,
    val bed: RingCount,
    val wake: RingCount,
    /** The same three rules night by night, oldest first, for the ring history. */
    val marks: List<NightMark> = emptyList(),
) {
    companion object {
        /** How far from the plan a bedtime or a wake time may be and still count. */
        const val PLAN_TOLERANCE_MIN = 30

        /**
         * The rings of [nights]: [onTime] of [withUse] nights with usage data for the screen ring; bedtime and
         * wake-up compared with the plan for that night. Plans are in the same frame as [NightStat] (minutes
         * after 00:00 of the evening's date, so a 07:00 wake is 1860). Nights without a time are left out.
         */
        fun of(
            nights: List<NightStat>,
            onTime: Int,
            withUse: Int,
            bedPlan: (Long) -> Int,
            wakePlan: (Long) -> Int,
        ): NightRings {
            fun near(
                actual: Int?,
                plan: Int,
            ): Boolean? = actual?.let { abs(it - plan) <= PLAN_TOLERANCE_MIN }
            val marks =
                nights.map { n ->
                    NightMark(n.night, n.pastMin?.let { it <= Stats.ON_TIME_MIN }, near(n.bedMin, bedPlan(n.night)), near(n.wakeMin, wakePlan(n.night)))
                }

            fun count(pick: (NightMark) -> Boolean?): RingCount {
                val known = marks.mapNotNull(pick)
                return RingCount(known.count { it }, known.size)
            }
            return NightRings(
                screen = RingCount(onTime, withUse),
                bed = count { it.bed },
                wake = count { it.wake },
                marks = marks,
            )
        }
    }
}

/** The person's Model B slope, the regularity group it started from, and the weekday wake spread behind it. */
data class PersonalSlope(
    val group: RegularityGroup,
    val slope: Slope,
    val nights: Int,
    /** SD of wake time on mornings before a weekday; null with fewer than two such mornings. */
    val wakeSdMin: Double?,
    val weekdayMornings: Int,
)

/** Everything the statistics and home screens show for the last [days] nights. */
data class Stats(
    val days: Int,
    val nights: List<NightStat>,
    val onTimeNights: Int,
    val nightsWithData: Int,
    val avgPastMin: Double?,
    val prevAvgPastMin: Double?,
    val totalPastMin: Double,
    val perApp: List<Pair<String, Double>>,
    val sleepCost: SleepCost?,
    val slope: Slope,
    val learnedNights: Int,
    val avgAsleepMin: Double?,
    val avgBedMin: Double?,
    val nudgesShown: Int,
    val nudgesFollowed: Int,
    /** Minutes past bedtime by 15-minute clock slot (minute of day / 15), evening first, gaps filled with 0. */
    val perSlot: List<Pair<Int, Double>> = emptyList(),
    /** Minutes past bedtime by Model A app category, largest first; empty unless asked for. */
    val perCategory: List<Pair<String, Double>> = emptyList(),
    val personal: PersonalSlope? = null,
    val rings: NightRings = NightRings(RingCount(0, 0), RingCount(0, 0), RingCount(0, 0)),
) {
    companion object {
        /** A night counts as on time when no more than this was used past the bedtime. */
        const val ON_TIME_MIN = 5.0
    }
}

/** What the morning diary opens with; times in minutes after 00:00 of the evening's date. */
data class DiaryDraft(
    val night: Long,
    val inBedMin: Int,
    val trySleepMin: Int,
    /** Planned bedtime: the earlier answer, else the plan in force when the night was randomized, else today's plan. */
    val plannedMin: Int,
    val wakeMin: Int,
    val wakeFromPhone: Boolean,
    val bedFromPhone: Boolean,
    val existing: DiaryEntry?,
    val fromWatch: Boolean = false,
)

/**
 * Everything the screens read. Nights without usage data are left out, never counted as zero use, and every
 * number comes from this phone only.
 */
class SleepRepository(
    private val context: Context,
    private val usageDao: UsageDao,
    private val diaryDao: DiaryDao,
    private val nudgeDao: NudgeDao,
    private val nightArmDao: NightArmDao,
    private val settings: SettingsStore,
    private val usageSync: UsageSync,
    private val health: HealthSleep,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val modelB: ModelB by lazy {
        ModelB(ModelBParams.parse(context.assets.open("params/model_b.json").bufferedReader().readText()))
    }

    /**
     * Screen2Sleep itself, the home screen, the system UI and the permission screens Screen2Sleep opens
     * (Android's permission dialogs, Health Connect): never counted as use and never predicted.
     */
    val systemApps: Set<String> by lazy {
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        setOf(context.packageName, "com.android.systemui") + PERMISSION_SCREENS +
            context.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }
    }

    suspend fun refresh() {
        if (hasUsageAccess(context)) usageSync.sync()
    }

    fun today(): Long = Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate().toEpochDay()

    /** The evening a moment belongs to: before noon it is still last night. */
    fun eveningNight(ms: Long): Long {
        val t = Instant.ofEpochMilli(ms).atZone(zone())
        val day = t.toLocalDate().toEpochDay()
        return if (t.hour < 12) day - 1 else day
    }

    /** Epoch ms of [minutes] after 00:00 of the evening [night] (minutes may pass 1440 into the next day). */
    fun at(
        night: Long,
        minutes: Int,
    ): Long =
        LocalDate
            .ofEpochDay(night)
            .atStartOfDay(zone())
            .plusMinutes(minutes.toLong())
            .toInstant()
            .toEpochMilli()

    suspend fun recentNights(
        s: UserSettings,
        count: Int = 7,
    ): List<NightUse> {
        val today = today()
        return (today - count until today).mapNotNull { night ->
            val target = at(night, s.bedtimeFor(night))
            val end = maxOf(at(night, NIGHT_END_MIN), target + 60 * 60_000L)
            val windows = usageDao.okWindows(target, end).map { it.start to it.end }
            if (!Nights.covered(windows, target, end)) return@mapNotNull null
            val events =
                usageDao
                    .eventsBetween(target - LOOKBACK_MS, end)
                    .mapNotNull { it.toRaw().toAppEvent() }
            val sessions = SessionBuilder.build(events).filterNot { it.app in s.excludedApps || it.app in systemApps }
            Nights.usePastBedtime(night, sessions, target, end, zone(), slotMin = SLOT_MIN)
        }
    }

    suspend fun steadiness(s: UserSettings): Steadiness = Nights.steadiness(recentNights(s))

    suspend fun lastNight(s: UserSettings): NightUse? = recentNights(s, count = 1).firstOrNull()

    /** Nights measured by a watch through Health Connect, if the person turned it on; empty otherwise. */
    suspend fun watchNights(
        s: UserSettings,
        days: Int = 90,
    ): List<MeasuredNight> {
        if (!s.healthConnect) return emptyList()
        val to = now()
        return runCatching { health.nights(to - days * 86_400_000L, to) }.getOrDefault(emptyList())
    }

    /**
     * The person's own slope and the group prior it started from, learned from every night we know:
     * a watch night when there is one (Model B was trained on wearable sleep), else the morning diary.
     */
    suspend fun personalSlope(s: UserSettings): PersonalSlope {
        val byNight = HashMap<Long, Triple<Double, Double, Double>>() // bed, asleep, wake
        diaryDao.all().forEach { byNight[it.night] = Triple(it.inBedMin.toDouble(), it.asleepMin.toDouble(), it.wakeMin.toDouble()) }
        watchNights(s).forEach { byNight[it.night] = Triple(it.bedMin.toDouble(), it.asleepMin, it.wakeMin.toDouble()) }
        val nights = byNight.entries.filter { modelB.isValidNight(it.value.second) }.sortedBy { it.key }
        var sums = NightSums.EMPTY
        nights.forEach { sums = modelB.addNight(sums, it.value.first, it.value.second) }
        val weekdayWakes =
            nights
                .filter { LocalDate.ofEpochDay(it.key + 1).dayOfWeek !in WEEKEND }
                .map { it.value.third }
        val wakeSd = sd(weekdayWakes)
        val group = modelB.groupFor(wakeSd, weekdayWakes.size, s.fixedWeekdayWake)
        return PersonalSlope(group, modelB.slope(sums, group), nights.size, wakeSd, weekdayWakes.size)
    }

    /** [categoryOf] (Model A's app category) also fills [Stats.perCategory]; the home screen leaves it out. */
    suspend fun stats(
        s: UserSettings,
        days: Int,
        categoryOf: ((String) -> String)? = null,
    ): Stats {
        val all = recentNights(s, count = days * 2)
        val from = today() - days
        val cur = all.filter { it.night >= from }
        val prev = all.filter { it.night < from }
        val use = cur.associateBy { it.night }
        val slept = HashMap<Long, Triple<Double, Int, Int>>() // asleep, bed, wake
        diaryDao.all().forEach { slept[it.night] = Triple(it.asleepMin.toDouble(), it.inBedMin, it.wakeMin) }
        watchNights(s, days + 1).forEach { slept[it.night] = Triple(it.asleepMin, it.bedMin, it.wakeMin) }
        val nights =
            (from until today()).map { n ->
                val sl = slept[n]?.takeIf { modelB.isValidNight(it.first) }
                NightStat(n, use[n]?.totalMin, sl?.first, sl?.second, sl?.third)
            }
        val onTime = cur.count { it.totalMin <= Stats.ON_TIME_MIN }
        val rings = NightRings.of(nights, onTime, cur.size, bedPlan = { s.bedtimeFor(it) }, wakePlan = { s.wakeFor(it) + 1440 })
        val perApp = HashMap<String, Double>()
        cur.forEach { n -> n.minutesPerApp.forEach { (app, m) -> perApp.merge(app, m, Double::plus) } }
        val total = perApp.values.sum()
        val personal = personalSlope(s)
        val slope = personal.slope
        val learned = personal.nights
        val perSlot = HashMap<Int, Double>()
        cur.forEach { n -> n.minutesPerSlot.forEach { (k, m) -> perSlot.merge(k, m, Double::plus) } }
        val perCategory = HashMap<String, Double>()
        if (categoryOf != null) perApp.forEach { (app, m) -> perCategory.merge(categoryOf(app), m, Double::plus) }
        val nudges = nudgeDao.shownSince(from)
        val sessions =
            if (nudges.isEmpty()) {
                emptyList()
            } else {
                SessionBuilder.build(usageDao.eventsBetween(at(from - 1, 0), now()).mapNotNull { it.toRaw().toAppEvent() })
            }
        val followed =
            nudges.count { n ->
                sessions
                    .firstOrNull { it.app == n.app && it.startMs == n.sessionStartMs && !it.censored }
                    ?.let { it.endMs - n.shownMs <= 10 * 60_000L } == true
            }
        return Stats(
            days = days,
            nights = nights,
            onTimeNights = onTime,
            nightsWithData = cur.size,
            avgPastMin = cur.map { it.totalMin }.takeIf { it.isNotEmpty() }?.average(),
            prevAvgPastMin = prev.map { it.totalMin }.takeIf { it.size >= 3 }?.average(),
            totalPastMin = total,
            perApp = perApp.entries.sortedByDescending { it.value }.filter { it.value >= 1.0 }.map { label(it.key) to it.value },
            sleepCost = if (cur.isEmpty()) null else modelB.sleepCost(total, total, slope),
            slope = slope,
            learnedNights = learned,
            avgAsleepMin = nights.mapNotNull { it.asleepMin }.takeIf { it.isNotEmpty() }?.average(),
            avgBedMin = nights.mapNotNull { it.bedMin?.toDouble() }.takeIf { it.isNotEmpty() }?.average(),
            nudgesShown = nudges.size,
            nudgesFollowed = followed,
            perSlot = slotsInOrder(perSlot),
            perCategory = perCategory.entries.sortedByDescending { it.value }.filter { it.value >= 1.0 }.map { it.key to it.value },
            personal = personal,
            rings = rings,
        )
    }

    /** Last night's diary, opened with the phone's guesses: first unlock this morning, last use last night. */
    suspend fun diaryDraft(s: UserSettings): DiaryDraft {
        val night = today() - 1
        val existing = diaryDao.forNight(night)
        val events = usageDao.eventsBetween(at(night, EVENING_FROM_MIN), at(night, MORNING_TO_MIN))
        val morningFrom = at(night, WAKE_SEARCH_FROM_MIN)
        val firstUse =
            events.firstOrNull {
                it.timestampMs >= morningFrom && it.eventType == UsageEventTypes.ACTIVITY_RESUMED
            }
        val lastUse =
            events
                .filter { it.timestampMs < morningFrom && it.eventType == UsageEventTypes.ACTIVITY_PAUSED }
                .maxByOrNull { it.timestampMs }
        val watch = watchNights(s, days = 2).firstOrNull { it.night == night }
        val wake = watch?.wakeMin ?: firstUse?.let { minutesAfter(night, it.timestampMs) } ?: (s.wakeFor(night) + 1440)
        val bed = watch?.bedMin ?: lastUse?.let { minutesAfter(night, it.timestampMs) } ?: s.bedtimeFor(night)
        return DiaryDraft(
            night = night,
            inBedMin = existing?.inBedMin ?: bed,
            trySleepMin = existing?.trySleepMin ?: bed,
            plannedMin = existing?.plannedMin ?: nightArmDao.forNight(night)?.plannedBedMin ?: s.bedtimeFor(night),
            wakeMin = existing?.wakeMin ?: wake,
            wakeFromPhone = firstUse != null,
            bedFromPhone = lastUse != null,
            existing = existing,
            fromWatch = watch != null,
        )
    }

    suspend fun needsDiary(): Boolean {
        val hour = Instant.ofEpochMilli(now()).atZone(zone()).hour
        return hour in 4..13 && diaryDao.forNight(today() - 1) == null
    }

    suspend fun saveDiary(entry: DiaryEntry) = diaryDao.save(entry)

    /**
     * "If the minutes you spent past bedtime last week had been sleep": Model B's cost of the average delay,
     * with the person's own slope. Null when the delay is small or there is not enough data.
     */
    fun insight(week: Stats): SleepCost? {
        val avg = week.avgPastMin ?: return null
        if (week.nightsWithData < 3 || avg < INSIGHT_MIN_DELAY) return null
        return modelB.sleepCost(avg, avg, week.slope).takeIf { it.highMin >= 1.0 }
    }

    /** Apps seen in the last two weeks, for the "leave out" list; this app, launchers and system UI are skipped. */
    suspend fun recentApps(ignored: (String) -> Boolean): List<String> =
        usageDao.recentPackages(now() - 14 * 86_400_000L).filterNot(ignored).filter(::userFacing)

    /** An app with an icon on the home screen, or one no longer installed; skips system parts like the wallpaper picker. */
    private fun userFacing(pkg: String): Boolean {
        val pm = context.packageManager
        val installed = runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess
        return !installed || pm.getLaunchIntentForPackage(pkg) != null
    }

    /** Deletes raw usage events and read logs older than the retention period; diaries and reminders stay. */
    suspend fun purgeOld(s: UserSettings) {
        val cutoff = at(today() - s.retentionDays, 0)
        usageDao.purgeBefore(cutoff)
    }

    /** Copies what the OS still keeps from before Screen2Sleep started (Android keeps about 7–10 days). */
    suspend fun importHistory(days: Int = 10) {
        if (hasUsageAccess(context)) usageSync.backfill(days * 86_400_000L)
    }

    /** One-tap delete: usage events, read log, diaries, nudges, settings, the personal offsets and all jobs. */
    suspend fun deleteAll() {
        context.stopService(android.content.Intent(context, EveningService::class.java))
        EveningScheduler.cancel(context)
        WorkManager.getInstance(context).cancelAllWork()
        usageDao.deleteAll()
        diaryDao.deleteAll()
        nudgeDao.deleteAll()
        nightArmDao.deleteAll()
        settings.clear()
    }

    fun label(packageName: String): String =
        try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            KNOWN_LABELS[packageName] ?: packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }

    private fun minutesAfter(
        night: Long,
        ms: Long,
    ): Int = ((ms - at(night, 0)) / 60_000L).toInt()

    /** Slots from the first to the last with use, evening first (noon-based order), empty ones in between as 0. */
    private fun slotsInOrder(m: Map<Int, Double>): List<Pair<Int, Double>> {
        val perDay = 1440 / SLOT_MIN
        val order = { k: Int -> (k + perDay / 2) % perDay }
        val used = m.filterValues { it >= 0.5 }.keys.map(order)
        if (used.isEmpty()) return emptyList()
        return (used.min()..used.max()).map { o -> ((o + perDay / 2) % perDay).let { k -> k to (m[k] ?: 0.0) } }
    }

    private fun sd(xs: List<Double>): Double? {
        if (xs.size < 2) return null
        val m = xs.average()
        return sqrt(xs.sumOf { (it - m) * (it - m) } / (xs.size - 1))
    }

    companion object {
        /** A night's window ends at 05:00 the next morning. */
        const val NIGHT_END_MIN = 29 * 60
        const val EVENING_FROM_MIN = 18 * 60
        const val WAKE_SEARCH_FROM_MIN = 28 * 60

        private val PERMISSION_SCREENS =
            setOf(
                "com.google.android.permissioncontroller",
                "com.android.permissioncontroller",
                "com.google.android.healthconnect.controller",
                "com.android.healthconnect.controller",
                "com.google.android.apps.healthdata",
            )
        const val MORNING_TO_MIN = 36 * 60
        private const val LOOKBACK_MS = 3 * 60 * 60_000L
        private const val INSIGHT_MIN_DELAY = 10.0
        const val SLOT_MIN = 15
        private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        /** Names for common apps when the package is not installed (e.g. after a reinstall). */
        private val KNOWN_LABELS =
            mapOf(
                "com.instagram.android" to "Instagram",
                "com.zhiliaoapp.musically" to "TikTok",
                "com.ss.android.ugc.trill" to "TikTok",
                "com.google.android.youtube" to "YouTube",
                "com.whatsapp" to "WhatsApp",
                "com.twitter.android" to "X",
                "com.snapchat.android" to "Snapchat",
                "com.netflix.mediaclient" to "Netflix",
                "com.spotify.music" to "Spotify",
                "com.reddit.frontpage" to "Reddit",
                "org.telegram.messenger" to "Telegram",
            )
    }
}
