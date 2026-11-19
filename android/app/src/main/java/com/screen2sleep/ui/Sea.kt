package com.screen2sleep.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.SeaDepth
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Sea colours and how deep Yunus swims: deep when bedtimes held over the last nights, near the surface when not. */
object SeaLook {
    fun colors(d: SeaDepth): List<Color> =
        when (d) {
            SeaDepth.DEEP -> listOf(Color(0xFF1E3A82), Color(0xFF0C1A45), Color(0xFF040A1F))
            SeaDepth.MID, SeaDepth.UNKNOWN -> listOf(Color(0xFF3B78C2), Color(0xFF1F4C8F), Color(0xFF102A57))
            SeaDepth.SURFACE -> listOf(Color(0xFF8CCBEE), Color(0xFF4E95D2), Color(0xFF235A9C))
        }

    /** Vertical centre of Yunus as a fraction of the sea's height. */
    fun depth(d: SeaDepth): Float =
        when (d) {
            SeaDepth.DEEP -> 0.70f
            SeaDepth.MID, SeaDepth.UNKNOWN -> 0.50f
            SeaDepth.SURFACE -> 0.30f
        }

    fun title(d: SeaDepth): String =
        when (d) {
            SeaDepth.DEEP -> "Derin ve sakin"
            SeaDepth.MID -> "Orta derinlik"
            SeaDepth.SURFACE -> "Yüzeye yakın"
            SeaDepth.UNKNOWN -> "Seni tanıyor"
        }

    fun line(d: SeaDepth): String =
        when (d) {
            SeaDepth.DEEP -> "Son gecelerde yatış saatine sadık kaldın."
            SeaDepth.MID -> "Son gecelerde yatış saati bazen kaydı."
            SeaDepth.SURFACE -> "Son gecelerde yatış saati sık kaydı."
            SeaDepth.UNKNOWN -> "Birkaç gece sonra derinliğini bulur."
        }
}

@Composable
private fun SeaBackground(
    depth: SeaDepth,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = SeaLook.colors(depth)
    val a by animateColorAsState(c[0], tween(900), label = "seaA")
    val b by animateColorAsState(c[1], tween(900), label = "seaB")
    val d by animateColorAsState(c[2], tween(900), label = "seaC")
    Box(modifier.background(Brush.verticalGradient(listOf(a, b, d)))) {
        // A few still bubbles, drawn once; no particle animation, to stay calm.
        Canvas(Modifier.fillMaxSize()) {
            val ring = Color.White.copy(alpha = 0.16f)
            listOf(0.12f to 0.78f, 0.86f to 0.62f, 0.78f to 0.28f, 0.22f to 0.40f, 0.55f to 0.88f).forEachIndexed { i, (x, y) ->
                drawCircle(ring, radius = (3 + i % 3 * 2).dp.toPx(), center = Offset(size.width * x, size.height * y), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
        }
        content()
    }
}

/** Yunus swimming at the sea's depth, gently bobbing. */
@Composable
private fun SwimmingYunus(
    depth: SeaDepth,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    xFraction: Float = 0.5f,
) {
    val bob by rememberInfiniteTransition(label = "bob").animateFloat(-4f, 4f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "bobY")
    val target by animateFloatAsState(SeaLook.depth(depth), tween(1200), label = "depth")
    BoxWithConstraints(modifier.fillMaxSize()) {
        Mascot(
            Pose.FLOAT,
            size,
            Modifier.offset(x = maxWidth * xFraction - size / 2, y = maxHeight * target - size / 2 + bob.dp),
        )
    }
}

/** Home-screen card (and the look of the launcher widget): the sea, Yunus, and three small numbers. */
@Composable
fun SeaCard(
    depth: SeaDepth,
    week: Stats?,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val white = Color.White
    val soft = Color.White.copy(alpha = 0.72f)
    SeaBackground(
        depth,
        Modifier
            .fillMaxWidth()
            .height(if (compact) 168.dp else 320.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClickLabel = "Yunus'un denizini aç", onClick = onClick)
            .semantics { contentDescription = "Yunus'un denizi: ${SeaLook.title(depth)}" },
    ) {
        SwimmingYunus(depth, 118.dp, xFraction = 0.72f)
        Column(Modifier.padding(16.dp).fillMaxSize()) {
            Text("YUNUS", style = MaterialTheme.typography.labelMedium, color = soft)
            Text(SeaLook.title(depth), style = MaterialTheme.typography.titleLarge, color = white)
            Spacer(Modifier.weight(1f))
            Row {
                SmallStat(week?.let { "${it.onTimeNights}/${it.nightsWithData}" } ?: "—", "zamanında")
                Spacer(Modifier.size(18.dp))
                SmallStat(week?.avgPastMin?.roundToInt()?.let { "$it dk" } ?: "—", "ort. gecikme")
                Spacer(Modifier.size(18.dp))
                SmallStat(week?.nights?.lastOrNull()?.pastMin?.roundToInt()?.let { "$it dk" } ?: "—", "dün")
            }
        }
    }
}

@Composable
private fun SmallStat(
    value: String,
    label: String,
) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
    }
}

/** Full-screen "Yunus'un denizi", opened from the card or the launcher widget. */
@Composable
fun SeaScreen(
    settings: UserSettings,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val data by produceState<Pair<SeaDepth, Stats>?>(null, settings) {
        value = withContext(Dispatchers.IO) { app.sleep.depth(settings) to app.sleep.stats(settings, 7) }
    }
    val depth = data?.first ?: SeaDepth.UNKNOWN
    val week = data?.second
    val white = Color.White
    val soft = Color.White.copy(alpha = 0.72f)
    SeaBackground(depth, Modifier.fillMaxSize()) {
        SwimmingYunus(depth, 230.dp)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("YUNUS'UN DENİZİ", style = MaterialTheme.typography.labelMedium, color = soft, modifier = Modifier.weight(1f))
                IconButton(onClose) { Icon(Icons.Close, "Kapat", tint = white) }
            }
            Text(SeaLook.title(depth), style = MaterialTheme.typography.headlineLarge, color = white)
            Text(SeaLook.line(depth), style = MaterialTheme.typography.bodyLarge, color = soft)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.12f)).padding(16.dp),
            ) {
                BigStat(week?.let { "${it.onTimeNights}/${it.nightsWithData}" } ?: "—", "zamanında", Modifier.weight(1f))
                BigStat(week?.avgPastMin?.roundToInt()?.toString() ?: "—", "ort. gecikme, dk", Modifier.weight(1f))
                BigStat(
                    week?.sleepCost?.takeIf { it.highMin >= 1 }?.let { "≈${it.highMin.roundToInt()}" } ?: "0",
                    "uyku kaybı, dk",
                    Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Derinlik son 7 gecenin ortası: yatış saatinden sonraki kullanım azaldıkça Yunus dibe iner. Bir geç gece onu yukarı çıkarmaz.",
                style = MaterialTheme.typography.bodySmall,
                color = soft,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BigStat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.displaySmall, color = Color.White)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
    }
}
