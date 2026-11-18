package com.screen2sleep.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.screen2sleep.live.EveningService
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.NightUse
import com.screen2sleep.core.night.SeaDepth
import com.screen2sleep.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private class Sea(
    val colors: List<Color>,
    val text: Color,
    val card: Color,
    val dolphinFraction: Float,
    val line: String,
)

private fun sea(depth: SeaDepth): Sea =
    when (depth) {
        SeaDepth.DEEP ->
            Sea(
                listOf(Color(0xFF13306B), Color(0xFF0A1C46), Color(0xFF040C24)),
                Color(0xFFEEF4FF),
                Color(0x1AFFFFFF),
                0.60f,
                "Son gecelerde yatış saatine sadık kaldın. Denizin derinindeyim, her şey sakin.",
            )
        SeaDepth.MID ->
            Sea(
                listOf(Color(0xFF3F86C9), Color(0xFF1F5A9E), Color(0xFF123B73)),
                Color(0xFFF4F8FF),
                Color(0x24FFFFFF),
                0.44f,
                "Son gecelerde yatış saatini bazen geçtin. Bu gece biraz daha derine inelim mi?",
            )
        SeaDepth.SURFACE ->
            Sea(
                listOf(Color(0xFFDDF3FF), Color(0xFFA9DDF7), Color(0xFF6FB9E8)),
                Color(0xFF0E2440),
                Color(0x8CFFFFFF),
                0.30f,
                "Son gecelerde yatış saatini sık geçtin, yüzeye yakınım. Bu gece birlikte dalalım mı?",
            )
        SeaDepth.UNKNOWN ->
            Sea(
                listOf(Color(0xFF3F86C9), Color(0xFF1F5A9E), Color(0xFF123B73)),
                Color(0xFFF4F8FF),
                Color(0x24FFFFFF),
                0.44f,
                "Seni tanımam için birkaç gece lazım. O zamana kadar denizin ortasında yüzüyorum.",
            )
    }

private data class HomeData(
    val depth: SeaDepth,
    val lastNight: NightUse?,
    val needsDiary: Boolean,
)

@Composable
fun HomeTab(
    settings: UserSettings,
    onTab: (Tab) -> Unit,
    onDiary: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val data by produceState<HomeData?>(null, settings) {
        value =
            withContext(Dispatchers.IO) {
                runCatching { app.sleep.refresh() }
                HomeData(app.sleep.depth(settings), app.sleep.lastNight(settings), app.sleep.needsDiary())
            }
    }
    val s = sea(data?.depth ?: SeaDepth.UNKNOWN)
    val top by animateColorAsState(s.colors[0], tween(900), label = "seaTop")
    val mid by animateColorAsState(s.colors[1], tween(900), label = "seaMid")
    val bottom by animateColorAsState(s.colors[2], tween(900), label = "seaBottom")
    val text by animateColorAsState(s.text, tween(900), label = "seaText")
    val fraction by animateFloatAsState(s.dolphinFraction, tween(1200), label = "dolphinDepth")

    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, mid, bottom)))) {
        val dolphinSize = 230.dp
        Mascot(
            Pose.FLOAT,
            dolphinSize,
            Modifier.align(Alignment.TopCenter).offset(y = maxHeight * fraction - dolphinSize / 2),
        )
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                ScreenTitle("Bu akşam", "Yatış ${clock(settings.bedtimeMin)}", color = text)
                VSpace(14.dp)
                Text(if (data == null) " " else s.line, style = MaterialTheme.typography.bodyLarge, color = text)
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(horizontal = 20.dp)) {
                if (data?.needsDiary == true) {
                    GlassCard(s.card, Modifier.clickable(onClick = onDiary)) {
                        Text("Günaydın! Dün geceyi anlatır mısın?", color = text, style = MaterialTheme.typography.titleMedium)
                        Text("Sabah günlüğü, yaklaşık 30 saniye", color = text.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                    }
                    VSpace(10.dp)
                }
                val eveningOn by EveningService.running.collectAsState()
                val context = LocalContext.current
                GlassCard(s.card) {
                    Text(
                        if (eveningOn) "Akşam modu açık; yatış saatine kadar yanındayım." else eveningStatus(settings),
                        color = text,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    lastNightLine(data?.lastNight)?.let {
                        Text(it, color = text.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                    }
                    if (!eveningOn && inEveningWindow(settings)) {
                        VSpace(10.dp)
                        Text(
                            "Akşam modunu başlat",
                            color = text,
                            style = MaterialTheme.typography.titleMedium,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(text.copy(alpha = 0.15f))
                                    .clickable { EveningService.start(context) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
            VSpace(8.dp)
            BottomNav(Tab.HOME, onTab, color = text, divider = false)
        }
    }
}

@Composable
private fun GlassCard(
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(color)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) { content() }
}

private fun lastNightLine(n: NightUse?): String? =
    when {
        n == null -> null
        n.totalMin < 1 -> "Dün gece yatış saatinden sonra telefonu kullanmadın."
        else -> "Dün gece yatış saatinden sonra ${n.totalMin.minutesText()} telefondaydın."
    }

private fun eveningMinutes(now: LocalDateTime): Int {
    val minutes = now.hour * 60 + now.minute
    return if (minutes < 12 * 60) minutes + 1440 else minutes // after midnight belongs to last evening
}

private fun inEveningWindow(s: UserSettings): Boolean = eveningMinutes(LocalDateTime.now()) in s.eveningStartMin until s.bedtimeMin

/** Where tonight stands relative to the evening window; nothing is sent after the bedtime. */
private fun eveningStatus(s: UserSettings): String {
    val now = LocalDateTime.now()
    val minutes = eveningMinutes(now)
    val day = now.toLocalDate().format(DateTimeFormatter.ofPattern("EEEE", Locale("tr")))
    return when {
        minutes < s.eveningStartMin -> "Akşam modu ${clock(s.eveningStartMin)}'te başlıyor."
        minutes < s.bedtimeMin -> "Yatış saatine ${s.bedtimeMin - minutes} dk var."
        minutes < 29 * 60 -> "Yatış saatin geçti; bu saatten sonra sana yazmıyorum. İyi uykular."
        else -> "Günaydın! Bugün $day, akşam modu ${clock(s.eveningStartMin)}'te."
    }
}
