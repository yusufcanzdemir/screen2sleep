package com.screen2sleep.ui

import android.graphics.Paint
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.screen2sleep.R
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.Steadiness
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.NightMark
import com.screen2sleep.sleep.RingCount
import com.screen2sleep.sleep.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/** Brand blue (Samsung-style), the ring colours, and the words for how steady bedtimes were lately. */
object RingsLook {
    val brand = Color(0xFF1428A0)
    val brandLight = Color(0xFF2453D6)

    /** Outside in: screen, bedtime, wake-up. The same colours as the app icon. */
    val ringColors = listOf(Color.White, Color(0xFF9DBBFF), Color(0xFF5B86F2))

    @StringRes
    fun title(s: Steadiness): Int =
        when (s) {
            Steadiness.STEADY -> R.string.rings_steady
            Steadiness.MIXED -> R.string.rings_mixed
            Steadiness.DRIFTING -> R.string.rings_drifting
            Steadiness.UNKNOWN -> R.string.rings_unknown
        }

    @StringRes
    fun line(s: Steadiness): Int =
        when (s) {
            Steadiness.STEADY -> R.string.rings_steady_line
            Steadiness.MIXED -> R.string.rings_mixed_line
            Steadiness.DRIFTING -> R.string.rings_drifting_line
            Steadiness.UNKNOWN -> R.string.rings_unknown_line
        }

    /** The three rings of a week, outside in; empty rings while it loads. */
    fun counts(week: Stats?): List<RingCount> = week?.rings?.let { listOf(it.screen, it.bed, it.wake) } ?: List(3) { RingCount(0, 0) }

    fun shares(week: Stats?): List<Float?> = counts(week).map { it.share }
}

/**
 * The sleep rings, drawn on a plain Android canvas so the in-app card and the launcher widget share one
 * drawing. Each ring fills over a faint track with its share of the last nights; a ring without data stays a
 * track. With no shares at all it draws the app icon's own shape.
 */
object RingsArt {
    private const val START = -90f
    private val ICON_SWEEPS = listOf(292f, 256f, 220f)
    private val RADII = listOf(1f, 0.722f, 0.444f)

    /** Outer radius including the stroke, as a multiple of [draw]'s radius; for fitting into a box. */
    const val EXTENT = 1.102f

    /** [radius] is the centre line of the outer ring; [shares] outside in, each 0..1 or null for no data. */
    fun draw(
        canvas: android.graphics.Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        shares: List<Float?>?,
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = radius * 0.204f; strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 3) {
            val r = radius * RADII[i]
            val box = RectF(cx - r, cy - r, cx + r, cy + r)
            val color = RingsLook.ringColors[i].toArgb()
            val sweep =
                if (shares == null) {
                    ICON_SWEEPS[i]
                } else {
                    p.color = color and 0x00FFFFFF or 0x33000000
                    canvas.drawArc(box, 0f, 360f, false, p)
                    val s = shares.getOrNull(i)
                    if (s == null || s <= 0f) 0f else (s.coerceAtMost(1f) * 360f).coerceAtLeast(6f)
                }
            if (sweep > 0f) {
                p.color = color
                canvas.drawArc(box, START, sweep, false, p)
            }
        }
        canvas.drawCircle(cx, cy, radius * 0.155f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
    }
}

/** The rings at [size]; [shares] null draws the icon shape (the app mark). */
@Composable
fun SleepRings(
    shares: List<Float?>?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val a by animateFloatAsState(shares?.getOrNull(0) ?: 0f, tween(900), label = "ring0")
    val b by animateFloatAsState(shares?.getOrNull(1) ?: 0f, tween(900), label = "ring1")
    val c by animateFloatAsState(shares?.getOrNull(2) ?: 0f, tween(900), label = "ring2")
    val shown = shares?.let { s -> listOf(a, b, c).mapIndexed { i, v -> if (s.getOrNull(i) == null) null else v } }
    Canvas(modifier.size(size)) {
        val r = min(this.size.width, this.size.height) / 2f / RingsArt.EXTENT
        drawIntoCanvas { RingsArt.draw(it.nativeCanvas, center.x, center.y, r, shown) }
    }
}

@Composable
private fun BrandBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.background(Brush.linearGradient(listOf(RingsLook.brandLight, RingsLook.brand), start = Offset.Zero, end = Offset.Infinite))) {
        content()
    }
}

private val ringNames = listOf(R.string.ring_screen, R.string.ring_bed, R.string.ring_wake)
private val ringDescs = listOf(R.string.ring_screen_desc, R.string.ring_bed_desc, R.string.ring_wake_desc)

@Composable
private fun ColorDot(
    color: Color,
    size: Dp = 8.dp,
) = Box(Modifier.size(size).clip(CircleShape).background(color))

@Composable
private fun countsDescription(week: Stats?): String {
    val c = RingsLook.counts(week)
    return stringResource(R.string.rings_counts_desc, c[0].text, c[1].text, c[2].text)
}

/** Home-screen card (and the look of the launcher widget): the rings and one count per ring. */
@Composable
fun RingsCard(
    steadiness: Steadiness,
    week: Stats?,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val white = Color.White
    val soft = Color.White.copy(alpha = 0.72f)
    val openLabel = stringResource(R.string.rings_open)
    val desc = stringResource(R.string.rings_desc, stringResource(RingsLook.title(steadiness))) + ". " + countsDescription(week)
    val counts = RingsLook.counts(week)
    BrandBackground(
        Modifier
            .fillMaxWidth()
            .height(if (compact) 168.dp else 320.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onClick)
            .semantics { contentDescription = desc },
    ) {
        Box(Modifier.fillMaxSize().padding(end = 18.dp), contentAlignment = Alignment.CenterEnd) {
            SleepRings(RingsLook.shares(week), 108.dp)
        }
        Column(Modifier.padding(16.dp).fillMaxSize()) {
            Text(stringResource(R.string.rings_header).uppercase(java.util.Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = soft)
            Text(stringResource(RingsLook.title(steadiness)), style = MaterialTheme.typography.titleLarge, color = white)
            Spacer(Modifier.weight(1f))
            Row {
                for (i in 0 until 3) {
                    if (i > 0) Spacer(Modifier.size(18.dp))
                    Column {
                        Text(counts[i].text, style = MaterialTheme.typography.titleLarge, color = white)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(RingsLook.ringColors[i], 7.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(ringNames[i]), style = MaterialTheme.typography.labelSmall, color = soft)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The rings night by night on brand blue: one row per ring, one dot per night (oldest left). A filled dot is a
 * night the ring's rule held, a hollow one a night it did not, a faint speck a night without data.
 */
@Composable
fun RingHistory(marks: List<NightMark>) {
    if (marks.isEmpty()) return
    val soft = Color.White.copy(alpha = 0.72f)
    val picks: List<(NightMark) -> Boolean?> = listOf({ it.screen }, { it.bed }, { it.wake })
    BrandBackground(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
        Column(Modifier.padding(16.dp)) {
            for (i in 0 until 3) {
                if (i > 0) Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(ringNames[i]), style = MaterialTheme.typography.labelMedium, color = soft, modifier = Modifier.width(64.dp))
                    val color = RingsLook.ringColors[i]
                    Canvas(Modifier.weight(1f).height(14.dp)) {
                        val step = size.width / marks.size
                        val r = minOf(step * 0.34f, 6.dp.toPx())
                        marks.forEachIndexed { k, m ->
                            val c = Offset(step * (k + 0.5f), size.height / 2)
                            when (picks[i](m)) {
                                true -> drawCircle(color, r, c)
                                false -> drawCircle(color.copy(alpha = 0.6f), r - 0.75.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                                null -> drawCircle(Color.White.copy(alpha = 0.22f), r * 0.35f, c)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row {
                Spacer(Modifier.width(64.dp))
                val first = java.time.LocalDate.ofEpochDay(marks.first().night)
                val last = java.time.LocalDate.ofEpochDay(marks.last().night)
                val f = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.getDefault())
                Text(first.format(f), style = MaterialTheme.typography.labelSmall, color = soft, modifier = Modifier.weight(1f))
                Text(last.format(f), style = MaterialTheme.typography.labelSmall, color = soft)
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.ring_history_legend), style = MaterialTheme.typography.labelSmall, color = soft)
        }
    }
}

/** Full-screen sleep rings, opened from the card or the launcher widget: each ring named and explained. */
@Composable
fun RingsScreen(
    settings: UserSettings,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val data by produceState<Pair<Steadiness, Stats>?>(null, settings) {
        value = withContext(Dispatchers.IO) { app.sleep.steadiness(settings) to app.sleep.stats(settings, 7) }
    }
    val steadiness = data?.first ?: Steadiness.UNKNOWN
    val week = data?.second
    val counts = RingsLook.counts(week)
    val white = Color.White
    val soft = Color.White.copy(alpha = 0.72f)
    val panel = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.12f))
    BrandBackground(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.rings_header).uppercase(java.util.Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = soft, modifier = Modifier.weight(1f))
                IconButton(onClose) { Icon(Icons.Close, stringResource(R.string.close), tint = white) }
            }
            Text(stringResource(RingsLook.title(steadiness)), style = MaterialTheme.typography.headlineLarge, color = white)
            Text(stringResource(RingsLook.line(steadiness)), style = MaterialTheme.typography.bodyLarge, color = soft)
            Box(
                Modifier.fillMaxWidth().padding(vertical = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                SleepRings(RingsLook.shares(week), 220.dp)
            }
            Column(panel.padding(vertical = 4.dp)) {
                for (i in 0 until 3) {
                    if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 40.dp).height(0.5.dp).background(Color.White.copy(alpha = 0.18f)))
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(RingsLook.ringColors[i], 12.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(ringNames[i]), style = MaterialTheme.typography.titleMedium, color = white)
                            Text(
                                stringResource(if (week != null && counts[i].known == 0 && i > 0) R.string.ring_no_data else ringDescs[i]),
                                style = MaterialTheme.typography.bodySmall,
                                color = soft,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(counts[i].text, style = MaterialTheme.typography.titleLarge, color = white)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(panel.padding(16.dp)) {
                Text(stringResource(R.string.rings_how_title), style = MaterialTheme.typography.titleMedium, color = white)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.rings_how), style = MaterialTheme.typography.bodyMedium, color = soft)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
