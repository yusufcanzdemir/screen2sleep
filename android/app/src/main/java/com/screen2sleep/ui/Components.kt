package com.screen2sleep.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.screen2sleep.R
import com.screen2sleep.ui.theme.Palette

enum class Pose(
    @DrawableRes val res: Int,
    val description: String,
) {
    WAVE(R.drawable.yunus_wave, "Yunus el sallıyor"),
    THINKING(R.drawable.yunus_thinking, "Yunus düşünüyor"),
    CLOCK(R.drawable.yunus_clock, "Yunus saati gösteriyor"),
    SLEEPY(R.drawable.yunus_sleepy, "Yunus uykulu"),
    FLOAT(R.drawable.yunus_float, "Yunus yüzüyor"),
    HAPPY(R.drawable.yunus_happy, "Yunus gülümsüyor"),
}

@Composable
fun Mascot(
    pose: Pose,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Image(painterResource(pose.res), contentDescription = pose.description, modifier = modifier.size(size))
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = Palette.Ink,
                contentColor = Color.White,
                disabledContainerColor = Color(0xFFE6E1DA),
                disabledContentColor = Palette.Muted,
            ),
        modifier = modifier.fillMaxWidth().height(56.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Palette.Ink,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Palette.Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        modifier = modifier.heightIn(min = 48.dp),
    ) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Palette.Card)
                .border(1.dp, Palette.Line, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp),
        content = content,
    )
}

@Composable
fun RowDivider() = HorizontalDivider(color = Color(0xFFF0ECE6))

@Composable
fun ToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }
                .padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors =
                SwitchDefaults.colors(
                    checkedTrackColor = Palette.Ink,
                    checkedThumbColor = Color.White,
                    uncheckedTrackColor = Palette.TrackOff,
                    uncheckedThumbColor = Color.White,
                    uncheckedBorderColor = Palette.TrackOff,
                ),
        )
    }
}

/** A "label  [-] 23:45 [+]" row; [step] in minutes. */
@Composable
fun TimeStepper(
    label: String,
    minutes: Int,
    onChange: (Int) -> Unit,
    step: Int = 15,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        StepButton("−", "$label $step dakika erkene al") { onChange(minutes - step) }
        Text(
            clock(minutes),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 76.dp),
        )
        StepButton("+", "$label $step dakika ileri al") { onChange(minutes + step) }
    }
}

@Composable
fun CountStepper(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        StepButton("−", "$label azalt") { onChange(maxOf(0, value - 1)) }
        Text("$value", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(40.dp), textAlign = TextAlign.Center)
        StepButton("+", "$label artır") { onChange(minOf(20, value + 1)) }
    }
}

@Composable
private fun StepButton(
    symbol: String,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Palette.Chip)
                .clickable(onClickLabel = description, role = Role.Button, onClick = onClick),
    ) { Text(symbol, style = MaterialTheme.typography.titleLarge) }
}

@Composable
fun Choice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) Palette.Ink else Palette.Card)
                .border(1.dp, if (selected) Palette.Ink else Color(0xFFDDD7CF), RoundedCornerShape(999.dp))
                .clickable(role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 14.dp),
    ) {
        Text(label, color = if (selected) Color.White else Palette.Ink, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ScreenTitle(
    title: String,
    trailing: String? = null,
    color: Color = Palette.Ink,
) {
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = color, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodyMedium, color = color.copy(alpha = 0.75f))
    }
}

enum class Tab(
    val label: String,
) { HOME("Bu akşam"), WEEK("Hafta"), SETTINGS("Ayarlar") }

@Composable
fun BottomNav(
    current: Tab,
    onSelect: (Tab) -> Unit,
    color: Color = Palette.Ink,
    divider: Boolean = true,
) {
    Column {
        if (divider) HorizontalDivider(color = Palette.Line)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Tab.entries.forEach { tab ->
                val active = tab == current
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Tab) { onSelect(tab) },
                ) {
                    Text(
                        tab.label,
                        color = if (active) color else color.copy(alpha = 0.7f),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

/** "23:45" for minutes after 00:00 of the evening's date (values past 1440 wrap to the next morning). */
fun clock(minutes: Int): String {
    val m = ((minutes % 1440) + 1440) % 1440
    return "%02d:%02d".format(m / 60, m % 60)
}

fun Double.minutesText(): String = "${Math.round(this)} dk"

val ScreenPadding = Modifier.padding(horizontal = 24.dp)

val ColumnGap = Arrangement.spacedBy(16.dp)
