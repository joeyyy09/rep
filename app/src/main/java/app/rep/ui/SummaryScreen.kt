package app.rep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rep.RepApp
import app.rep.domain.DayNames
import app.rep.domain.Summary
import app.rep.health.HealthType
import app.rep.health.HeartStats
import app.rep.ui.health.OnResume
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import java.text.NumberFormat
import java.time.LocalDate

@Composable
fun SummaryScreen(sid: Long, onDone: () -> Unit) {
    val app = RepApp.instance
    var s by remember { mutableStateOf<Summary?>(null) }
    LaunchedEffect(sid) { s = app.repo.summary(sid) }
    val sum = s ?: return
    var heart by remember { mutableStateOf<HeartStats?>(null) }
    val access by app.health.access.collectAsState()
    // A watch syncs minutes or hours after the session, so look again every time this screen comes back.
    OnResume(sum.session.id) {
        app.sendWorkout(sid)
        heart = app.health.sessionHeart(sum.session)
    }
    val date = LocalDate.ofEpochDay(sum.session.date)
    Column(Modifier.fillMaxSize().background(RepColors.Ground).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.padding(top = 32.dp))
            Text("${DayNames.long(date.dayOfWeek.value)} · ${sum.day?.name ?: ""} · Week ${sum.session.week}", style = RepType.Body, color = RepColors.Muted)
            Text("Session done", style = RepType.Display, color = RepColors.Ink)
            VSpace(16.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("${sum.minutes}", "min", "Time", Modifier.weight(1f))
                Stat("${sum.workingSets}", "", "Working sets", Modifier.weight(1f))
                Stat(NumberFormat.getIntegerInstance().format(sum.kgLifted.toLong()), "", "kg lifted", Modifier.weight(1f))
            }
            val h = heart
            if (h != null) {
                VSpace(10.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("${h.avg}", "bpm", "Average heart rate", Modifier.weight(1f))
                    Stat("${h.peak}", "bpm", "Peak heart rate", Modifier.weight(1f))
                }
            } else if (access?.reading == true && HealthType.HEART in access!!.granted && sum.session.date >= LocalDate.now().toEpochDay() - 1) {
                VSpace(10.dp)
                Text("Heart rate appears here after your watch syncs.", style = RepType.Small, color = RepColors.Muted)
            }
            VSpace(16.dp)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(RepColors.Surface)
                    .border(1.dp, RepColors.Ember, RoundedCornerShape(20.dp)).padding(16.dp),
            ) {
                Icon(if (sum.baseline) Icons.Default.MonitorHeart else Icons.Default.EmojiEvents, null, tint = RepColors.Ember)
                Spacer(Modifier.width(14.dp))
                Column {
                    if (sum.baseline) {
                        Text("Baseline set · ${sum.exercisesLogged} exercise${if (sum.exercisesLogged == 1) "" else "s"} logged", style = RepType.BodyStrong, color = RepColors.Ink)
                        Text("Every number from tonight is your starting point. Records start counting next session.", style = RepType.Small, color = RepColors.Muted)
                    } else if (sum.records.isNotEmpty()) {
                        Text("${sum.records.size} new record${if (sum.records.size > 1) "s" else ""}", style = RepType.BodyStrong, color = RepColors.Ink)
                        Text(sum.records.joinToString(" · "), style = RepType.Small, color = RepColors.Muted)
                    } else {
                        Text("${sum.exercisesLogged} exercise${if (sum.exercisesLogged == 1) "" else "s"} logged", style = RepType.BodyStrong, color = RepColors.Ink)
                        Text("No new records tonight. Consistency is what builds it.", style = RepType.Small, color = RepColors.Muted)
                    }
                }
            }
            VSpace(16.dp)
            if (sum.next.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(RepColors.Surface).padding(16.dp)) {
                Text("Next time", style = RepType.BodyStrong, color = RepColors.Ink)
                VSpace(8.dp)
                sum.next.forEach { n ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text("${n.name} · ", style = RepType.Body, color = RepColors.Ink2)
                        Text(n.day, style = RepType.Body, color = RepColors.Muted, modifier = Modifier.weight(1f))
                        Text(n.change, style = RepType.BodyStrong, color = if (n.up) RepColors.Ember else RepColors.Ink2, textAlign = TextAlign.End)
                    }
                }
                if (sum.session.week <= 2) {
                    VSpace(6.dp)
                    Text("Weeks 1–2 are ramp-in: 2 working sets each. Week 3 goes to full sets.", style = RepType.Small, color = RepColors.Muted)
                }
            }
            VSpace(24.dp)
        }
        Text("Have your after-gym snack, then get some sleep.", style = RepType.Body, color = RepColors.Ink2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        Box(Modifier.padding(20.dp)) { PrimaryButton("Done", Modifier.fillMaxWidth(), onClick = onDone) }
    }
}

@Composable
private fun Stat(value: String, unit: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(RepColors.Surface).padding(14.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = RepType.Title, color = RepColors.Ink)
            if (unit.isNotEmpty()) Text(" $unit", style = RepType.BodyStrong, color = RepColors.Ink)
        }
        Text(label, style = RepType.Small, color = RepColors.Muted)
    }
}
