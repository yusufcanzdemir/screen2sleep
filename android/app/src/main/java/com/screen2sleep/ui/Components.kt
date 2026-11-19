package com.screen2sleep.ui

import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.screen2sleep.R
import com.screen2sleep.ui.theme.T
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------- brand

enum class Pose(
    @DrawableRes val res: Int,
    val description: String,
) {
    WAVE(R.drawable.yunus_wave, "Yunus"),
    THINKING(R.drawable.yunus_thinking, "Yunus"),
    CLOCK(R.drawable.yunus_clock, "Yunus"),
    SLEEPY(R.drawable.yunus_sleepy, "Yunus"),
    FLOAT(R.drawable.yunus_float, "Yunus"),
    HAPPY(R.drawable.yunus_happy, "Yunus"),
}

/** Yunus appears only as a brand mark: welcome, empty states, the rationale screen. */
@Composable
fun Mascot(
    pose: Pose,
    size: Dp,
    modifier: Modifier = Modifier,
) = Image(painterResource(pose.res), contentDescription = pose.description, modifier = modifier.size(size))

@Composable
fun AppMark(size: Dp) =
    Image(
        painterResource(R.mipmap.ic_launcher_foreground),
        contentDescription = "Screen2Sleep",
        modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.23f)),
    )

// ---------------------------------------------------------------- page structure

/** A scrolling page with a large title, like an iOS root screen. */
@Composable
fun LargeTitlePage(
    title: String,
    eyebrow: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(20.dp))
        if (eyebrow != null) {
            Text(eyebrow.uppercase(Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = T.secondary)
            Spacer(Modifier.height(2.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineLarge, color = T.label, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Spacer(Modifier.height(16.dp))
        content()
        Spacer(Modifier.height(32.dp))
    }
}

/** A modal page with an iOS-style navigation bar: cancel on the left, the title, an action on the right. */
@Composable
fun SheetPage(
    title: String,
    onCancel: () -> Unit,
    action: String? = null,
    actionEnabled: Boolean = true,
    onAction: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(T.bg).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp)) {
            TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterStart)) {
                Text(stringResource(R.string.cancel), color = T.accent, style = MaterialTheme.typography.bodyLarge)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = T.label, modifier = Modifier.align(Alignment.Center))
            if (action != null) {
                TextButton(onClick = onAction, enabled = actionEnabled, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Text(
                        action,
                        color = if (actionEnabled) T.accent else T.tertiary,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(8.dp))
            content()
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text.uppercase(Locale.getDefault()),
        style = MaterialTheme.typography.labelMedium,
        color = T.secondary,
        modifier = modifier.padding(start = 16.dp, top = 22.dp, bottom = 7.dp),
    )
}

@Composable
fun SectionFooter(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = T.secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp),
    )
}

/** Inset grouped card. Put rows inside; separators come from [Rows]. */
@Composable
fun Group(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(T.card),
        content = content,
    )
}

/** Rows of a [Group], separated by hairlines indented like iOS. */
@Composable
fun Rows(vararg rows: @Composable () -> Unit) {
    rows.forEachIndexed { i, row ->
        if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = T.separator)
        row()
    }
}

@Composable
fun ListRow(
    title: String,
    value: String? = null,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = T.accent,
    titleColor: Color = T.label,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, tint = T.secondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = T.secondary)
        }
        if (value != null) {
            Text(value, style = MaterialTheme.typography.bodyLarge, color = T.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke(this)
        if (chevron) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Chevron, null, tint = T.tertiary, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = T.accent,
    enabled: Boolean = true,
) {
    ListRow(title, subtitle = subtitle, icon = icon, iconTint = iconTint, onClick = if (enabled) ({ onChange(!checked) }) else null) {
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors =
                SwitchDefaults.colors(
                    checkedTrackColor = T.accent,
                    checkedThumbColor = Color.White,
                    checkedBorderColor = Color.Transparent,
                    uncheckedTrackColor = T.fill,
                    uncheckedThumbColor = Color.White,
                    uncheckedBorderColor = Color.Transparent,
                ),
        )
    }
}

/** "Yatış  [ 00:00 ]": tapping the pill opens a clock picker. [minutes] after 00:00 of the evening's date. */
@Composable
fun TimeRow(
    title: String,
    minutes: Int,
    onChange: (Int) -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = T.accent,
) {
    ListRow(title, subtitle = subtitle, icon = icon, iconTint = iconTint) { TimePill(title, minutes, onChange) }
}

/** A tappable "00:30" that opens a clock picker. */
@Composable
fun TimePill(
    title: String,
    minutes: Int,
    onChange: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(T.fill)
            .clickable(onClickLabel = stringResource(R.string.a11y_change, title), role = Role.Button) { open = true }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(clock(minutes), style = MaterialTheme.typography.bodyLarge, color = T.label) }
    if (open) {
        ClockDialog(title, minutes, onDismiss = { open = false }) { m ->
            open = false
            onChange(m)
        }
    }
}

/** Keeps the day offset of [initial] (e.g. 00:30 the next morning stays 1470), only the clock changes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClockDialog(
    title: String,
    initial: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    val m = ((initial % 1440) + 1440) % 1440
    val state = rememberTimePickerState(m / 60, m % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = T.cardRaised,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, color = T.label) },
        text = {
            TimePicker(
                state,
                colors =
                    TimePickerDefaults.colors(
                        clockDialColor = T.fill,
                        selectorColor = T.accent,
                        timeSelectorSelectedContainerColor = T.accent.copy(alpha = 0.25f),
                        timeSelectorUnselectedContainerColor = T.fill,
                        timeSelectorSelectedContentColor = T.label,
                        timeSelectorUnselectedContentColor = T.label,
                    ),
            )
        },
        confirmButton = {
            TextButton({ onPick(initial - m + state.hour * 60 + state.minute) }) { Text(stringResource(R.string.ok), color = T.accent) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = T.accent) } },
    )
}

@Composable
fun StepperRow(
    title: String,
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange = 0..20,
) {
    ListRow(title) {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).background(T.fill), verticalAlignment = Alignment.CenterVertically) {
            StepCell("−", stringResource(R.string.a11y_decrease, title), value > range.first) { onChange(value - 1) }
            Text("$value", style = MaterialTheme.typography.bodyLarge, color = T.label, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
            StepCell("+", stringResource(R.string.a11y_increase, title), value < range.last) { onChange(value + 1) }
        }
    }
}

@Composable
private fun StepCell(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(width = 44.dp, height = 34.dp).clickable(enabled = enabled, onClickLabel = description, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(symbol, style = MaterialTheme.typography.titleLarge, color = if (enabled) T.label else T.tertiary) }
}

/** iOS segmented control. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(T.fill).padding(2.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (on) (if (T.isDark) Color(0xFF636366) else Color.White) else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelect(i) },
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    color = T.label,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (enabled) T.accent else T.fill)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) T.onAccent else T.tertiary) }
}

@Composable
fun PlainButton(
    text: String,
    onClick: () -> Unit,
    color: Color = T.accent,
    modifier: Modifier = Modifier,
) {
    TextButton(onClick, modifier) { Text(text, style = MaterialTheme.typography.bodyLarge, color = color) }
}

// ---------------------------------------------------------------- numbers

/** A big number with its unit and a caption: "12 dk / ort. gecikme". */
@Composable
fun Metric(
    value: String,
    unit: String?,
    caption: String,
    modifier: Modifier = Modifier,
    valueColor: Color = T.label,
    note: String? = null,
    noteColor: Color = T.secondary,
) {
    Column(modifier) {
        Text(caption, style = MaterialTheme.typography.labelMedium, color = T.secondary, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.displaySmall, color = valueColor, maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(3.dp))
                Text(unit, style = MaterialTheme.typography.bodyMedium, color = T.secondary, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
        if (note != null) {
            Spacer(Modifier.height(2.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = noteColor, maxLines = 2)
        }
    }
}

/** A grid of [Metric] tiles, two per row. */
@Composable
fun MetricGrid(tiles: List<@Composable (Modifier) -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { tile ->
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(T.card).padding(14.dp)) { tile(Modifier) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Bars of minutes past bedtime per night. A night without data is drawn as a small hollow mark, never as zero;
 * a night within [goodMax] uses the calm colour.
 */
@Composable
fun NightBars(
    values: List<Double?>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    goodMax: Double = 5.0,
    height: Dp = 140.dp,
) {
    // A round top for the scale: 30, 60, 90 … so the side labels read cleanly.
    val max = (Math.ceil(maxOf(30.0, values.filterNotNull().maxOrNull() ?: 0.0) / 30.0) * 30.0)
    val grow by animateFloatAsState(1f, label = "bars")
    val bar = T.warm
    val calm = T.good
    val faint = T.tertiary
    val grid = T.separator
    val noData = stringResource(R.string.no_data)
    val desc = values.zip(labels).joinToString { (v, l) -> "$l: " + (v?.let { "${it.roundToInt()} ${minUnit()}" } ?: noData) }
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = T.tertiary)
    val axisWidth = 30.dp
    Column(modifier.semantics { contentDescription = desc }) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val n = values.size.coerceAtLeast(1)
            val top = 6.dp.toPx()
            val plot = size.height - top
            val plotWidth = size.width - axisWidth.toPx()
            val slot = plotWidth / n
            val w = (slot * if (n > 14) 0.62f else 0.5f).coerceAtMost(28.dp.toPx())
            listOf(0.0, 0.5, 1.0).forEach { f ->
                val y = top + plot * (1 - f.toFloat())
                drawLine(grid, Offset(0f, y), Offset(plotWidth, y), strokeWidth = 0.5.dp.toPx())
                val label = (max * f).roundToInt().toString() + if (f == 1.0) " ${minUnit()}" else ""
                val t = measurer.measure(label, axisStyle)
                drawText(t, topLeft = Offset(plotWidth + 6.dp.toPx(), (y - t.size.height / 2f).coerceIn(0f, size.height - t.size.height)))
            }
            values.forEachIndexed { i, v ->
                val x = slot * i + (slot - w) / 2
                if (v == null) {
                    drawCircle(faint, radius = 2.5.dp.toPx(), center = Offset(x + w / 2, size.height - 4.dp.toPx()))
                } else {
                    val h = maxOf(3.dp.toPx(), (v / max).toFloat() * plot * grow)
                    drawRoundRect(
                        if (v <= goodMax) calm else bar,
                        topLeft = Offset(x, size.height - h),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        // Day labels centred under their bar; drawn, not laid out, so "22" under a thin 30-day bar is not clipped.
        val labelStyle = MaterialTheme.typography.labelSmall.copy(color = T.secondary)
        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            val slot = (size.width - axisWidth.toPx()) / labels.size.coerceAtLeast(1)
            labels.forEachIndexed { i, l ->
                if (l.isEmpty()) return@forEachIndexed
                val t = measurer.measure(l, labelStyle)
                drawText(t, topLeft = Offset(slot * i + slot / 2 - t.size.width / 2f, 0f))
            }
        }
    }
}

/** A thin horizontal share bar, for "which apps". */
@Composable
fun ShareBar(
    fraction: Float,
    color: Color = T.warm,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(T.fill)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(6.dp).clip(CircleShape).background(color))
    }
}

// ---------------------------------------------------------------- tab bar

enum class Tab(
    @StringRes val label: Int,
    val icon: ImageVector,
) { HOME(R.string.tab_tonight, Icons.MoonFilled), STATS(R.string.tab_stats, Icons.Chart), SETTINGS(R.string.tab_settings, Icons.Settings) }

@Composable
fun TabBar(
    current: Tab,
    onSelect: (Tab) -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(if (T.isDark) Color(0xF2121212) else Color(0xF2F9F9F9))) {
        HorizontalDivider(thickness = 0.5.dp, color = T.separator)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 6.dp, bottom = 4.dp)) {
            Tab.entries.forEach { tab ->
                val on = tab == current
                val tint = if (on) T.accent else T.secondary
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f).clickable(role = Role.Tab) { onSelect(tab) }.padding(vertical = 2.dp),
                ) {
                    val label = stringResource(tab.label)
                    Icon(tab.icon, label, tint = tint, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- formatting

/** "23:45" for minutes after 00:00 of the evening's date (values past 1440 wrap to the next morning). */
fun clock(minutes: Int): String {
    val m = ((minutes % 1440) + 1440) % 1440
    return "%02d:%02d".format(m / 60, m % 60)
}

fun clock(minutes: Double): String = clock(minutes.roundToInt())

/** True when the app runs in English (values-en); Turkish is the default language. */
fun isEnglish(): Boolean = Locale.getDefault().language == "en"

/** "dk" / "min", for numbers formatted outside Compose. */
fun minUnit(): String = if (isEnglish()) "min" else "dk"

fun hourUnit(): String = if (isEnglish()) "h" else "sa"

/** "7 sa 05 dk" / "45 dk" (English: "7 h 05 min"). */
fun duration(min: Double): String {
    val m = min.roundToInt()
    return if (m >= 60) "${m / 60} ${hourUnit()} %02d ${minUnit()}".format(m % 60) else "$m ${minUnit()}"
}

fun Double.minutesText(): String = "${Math.round(this)} ${minUnit()}"

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))
