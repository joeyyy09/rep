package app.rep.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rep.RepApp
import app.rep.data.Settings
import app.rep.domain.DayNames
import app.rep.domain.fmtKg
import app.rep.health.DayValue
import app.rep.health.HealthAccess
import app.rep.health.HealthLogic
import app.rep.health.HealthTrends
import app.rep.health.HealthType
import app.rep.health.Reading
import app.rep.ui.health.ConnectRow
import app.rep.ui.health.OnResume
import app.rep.ui.health.WeightOffer
import app.rep.ui.health.rememberHealthActions
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun ProgressScreen() {
    val app = RepApp.instance
    val scope = rememberCoroutineScope()
    val settings by app.prefs.settings.collectAsState(null)
    val access by app.health.access.collectAsState()
    val trends by app.health.trends.collectAsState()
    val latest by app.health.latestWeight.collectAsState()
    val actions = rememberHealthActions { app.health.refreshTrends() }
    OnResume { app.health.refreshTrends() }
    val s = settings ?: return
    ProgressContent(s, access, trends, latest, actions.connect) { scope.launch { app.health.useWeight(it) } }
}

@Composable
fun ProgressContent(s: Settings, access: HealthAccess?, trends: HealthTrends?, latest: Reading?, onConnect: () -> Unit, onUse: (Reading) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(24.dp)
        Text("Progress", style = RepType.Display, color = RepColors.Ink)
        VSpace(16.dp)
        if (access != null) ConnectRow(access, onConnect, onDismiss = null)
        if (access != null && access.connected && !access.reading)
            Text("Health is connected, but nothing is allowed. Settings → Health → Connect.", style = RepType.Body, color = RepColors.Muted)
        if (access != null && access.reading && trends != null) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val on = access.granted
            if (HealthType.STEPS in on) TrendCard(
                "Steps", "a day, last 7 days", trends.steps, trends.today, HealthLogic.averageFullDays(trends.steps, trends.today) ?: HealthLogic.average(trends.steps),
            ) { "%,d".format(it.roundToInt()) }
            if (HealthType.SLEEP in on) TrendCard("Sleep", "a night, last 7 nights", trends.sleep, trends.today, HealthLogic.average(trends.sleep)) {
                HealthLogic.durationText(Duration.ofMinutes(it.toLong()))
            }
            if (HealthType.RESTING in on) TrendCard("Resting heart rate", "average, last 7 days", trends.resting, trends.today, HealthLogic.average(trends.resting), line = true) {
                "${it.roundToInt()} bpm"
            }
            if (HealthType.WEIGHT in on) TrendCard(
                "Bodyweight", "latest · goal ${fmtKg(s.goal)} kg", trends.weight, trends.today, trends.weight.lastOrNull { it.value != null }?.value, line = true, goal = s.goal,
                footer = { WeightOffer(s, latest, onUse = onUse) },
            ) { "${fmtKg(HealthLogic.kg(it))} kg" }
        }
        VSpace(20.dp)
        Text("Strength charts and history come later. Every set you log now is already saved for them.", style = RepType.Body, color = RepColors.Muted)
        VSpace(24.dp)
    }
}

/** One measure over the last days: a headline number, then bars or a line. Tap a day to read its value. Days without data stay empty. */
@Composable
private fun TrendCard(
    title: String, sub: String, days: List<DayValue>, today: LocalDate, headline: Double?,
    line: Boolean = false, goal: Double? = null, footer: @Composable () -> Unit = {}, format: (Double) -> String,
) {
    var picked by remember(days) { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(RepColors.Surface).padding(16.dp)) {
        Text(title, style = RepType.BodyStrong, color = RepColors.Ink)
        if (headline == null) {
            Text("No data in the last ${days.size} days", style = RepType.Small, color = RepColors.Muted)
            return@Column
        }
        VSpace(4.dp)
        val p = picked?.let { days[it] }
        Row {
            Text(if (p == null) format(headline) else p.value?.let(format) ?: "No data", style = RepType.Title, color = RepColors.Ink, modifier = Modifier.alignByBaseline())
            Text("  " + if (p == null) sub else if (p.date == today) "today" else dayText(p.date), style = RepType.Small, color = RepColors.Muted, modifier = Modifier.alignByBaseline())
        }
        VSpace(12.dp)
        val spoken = "$title. " + days.filter { it.value != null }.joinToString(". ") { "${dayText(it.date)}: ${format(it.value!!)}" }
        Plot(days, picked, line, goal, Modifier.semantics { contentDescription = spoken }) { picked = if (picked == it) null else it }
        VSpace(6.dp)
        if (days.size <= 7) Row(Modifier.fillMaxWidth()) {
            days.forEach {
                Text(DayNames.letters[it.date.dayOfWeek.value - 1], style = RepType.Small, color = if (it.date == today) RepColors.Ink else RepColors.Muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(dayText(days.first().date), style = RepType.Small, color = RepColors.Muted)
            Text("Today", style = RepType.Small, color = RepColors.Muted)
        }
        footer()
    }
}

private fun dayText(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE d MMM"))

@Composable
private fun Plot(days: List<DayValue>, picked: Int?, line: Boolean, goal: Double?, modifier: Modifier, onPick: (Int) -> Unit) {
    val values = days.mapNotNull { it.value }
    Canvas(
        modifier.fillMaxWidth().height(96.dp).pointerInput(days) {
            detectTapGestures { onPick((it.x / size.width * days.size).toInt().coerceIn(0, days.lastIndex)) }
        }
    ) {
        val slot = size.width / days.size
        fun x(i: Int) = slot * (i + 0.5f)
        fun tone(i: Int) = if (picked == null || picked == i) RepColors.Ember else RepColors.Ember.copy(alpha = 0.4f)
        if (!line) {
            // Bars start at zero so their heights compare honestly.
            val top = values.max()
            val w = minOf(slot * 0.5f, 24.dp.toPx())
            drawLine(RepColors.Line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            days.forEachIndexed { i, d ->
                val v = d.value ?: return@forEachIndexed
                val h = (v / top * size.height).toFloat().coerceAtLeast(2.dp.toPx())
                val r = CornerRadius(minOf(4.dp.toPx(), h))
                drawPath(Path().apply {
                    addRoundRect(RoundRect(Rect(x(i) - w / 2, size.height - h, x(i) + w / 2, size.height), topLeft = r, topRight = r))
                }, tone(i))
            }
        } else {
            val all = values + listOfNotNull(goal)
            // At least 2 units of range, so a tiny wobble doesn't look like a swing.
            val pad = maxOf(1.0, (all.max() - all.min()) * 0.15)
            val lo = all.min() - pad; val hi = all.max() + pad
            fun y(v: Double) = ((hi - v) / (hi - lo) * size.height).toFloat()
            if (goal != null) drawLine(RepColors.Stroke, Offset(0f, y(goal)), Offset(size.width, y(goal)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
            val pts = days.withIndex().filter { it.value.value != null }.map { it.index to Offset(x(it.index), y(it.value.value!!)) }
            val path = Path().apply { pts.forEachIndexed { k, (_, o) -> if (k == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
            drawPath(path, RepColors.Ember.copy(alpha = if (picked == null) 1f else 0.4f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (picked != null) drawLine(RepColors.Line, Offset(x(picked), 0f), Offset(x(picked), size.height), 1.dp.toPx())
            pts.forEachIndexed { k, (i, o) ->
                // Every dot in a week; in a month only the last and the picked one.
                if (days.size <= 7 || k == pts.lastIndex || i == picked) {
                    drawCircle(RepColors.Surface, 6.dp.toPx(), o)
                    drawCircle(tone(i), 4.dp.toPx(), o)
                }
            }
        }
    }
}
