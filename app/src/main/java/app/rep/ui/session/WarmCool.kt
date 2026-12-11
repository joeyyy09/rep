package app.rep.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.rep.data.LoadType
import app.rep.data.Move
import app.rep.domain.fmtKg
import app.rep.ui.BackButton
import app.rep.ui.Pill
import app.rep.ui.PrimaryButton
import app.rep.ui.Ring
import app.rep.ui.RoundTick
import app.rep.ui.SectionLabel
import app.rep.ui.VSpace
import app.rep.ui.mmss
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.delay

/** 3-segment indicator: warm-up, exercises, cool-down. */
@Composable
private fun Phases(active: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { i ->
            Box(Modifier.width(32.dp).height(4.dp).clip(Pill).background(if (i <= active) RepColors.Ember else RepColors.Surface3))
        }
    }
}

@Composable
private fun Header(title: String, phase: Int, onBack: () -> Unit, right: String?, onRight: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BackButton(onBack)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = RepType.Small, color = RepColors.Muted)
            VSpace(6.dp)
            Phases(phase)
        }
        if (right != null) Text(right, style = RepType.BodyStrong, color = RepColors.Ember,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRight).padding(12.dp))
        else Spacer(Modifier.width(48.dp))
    }
}

/** A countdown that ticks itself at 0:00. */
@Composable
private fun TimerCard(move: Move, total: Int, sideNote: (Int) -> String, done: Boolean, color: Color, onDone: () -> Unit) {
    var left by rememberSaveable(move.name) { mutableIntStateOf(total) }
    var running by rememberSaveable(move.name) { mutableStateOf(false) }
    LaunchedEffect(running, move.name) {
        while (running && left > 0) { delay(1000); left-- }
        if (left <= 0 && running) { running = false; onDone() }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(RepColors.Surface).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
            Ring(if (done) 1f else left / total.toFloat(), Modifier.fillMaxSize(), stroke = 8.dp, color = color)
            Text(mmss(if (done) 0 else left), style = RepType.Heading, color = RepColors.Ink)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("${move.name} · ${move.amount}", style = RepType.BodyStrong, color = RepColors.Ink)
            Text(sideNote(left), style = RepType.Small, color = RepColors.Muted)
            VSpace(8.dp)
            if (!done) Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).background(RepColors.Surface3)
                    .clickable { running = !running }.padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (running) "Pause" else if (left < total) "Resume" else "Start", style = RepType.BodyStrong, color = RepColors.Ink) }
        }
    }
}

@Composable
private fun MoveRow(m: Move, done: Boolean, color: Color, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundTick(done, color, "Mark ${m.name} done", onToggle)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(buildAnnotatedString {
                append(m.name)
                withStyle(SpanStyle(color = RepColors.Ember)) { append("  ${m.amount}") }
            }, style = RepType.BodyStrong, color = if (done) RepColors.Muted else RepColors.Ink)
            Text(m.how, style = RepType.Small, color = RepColors.Muted)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(RepColors.Line))
}

@Composable
fun WarmupScreen(ui: SessionUi, onBack: () -> Unit, onStart: () -> Unit) {
    val moves = ui.warmup
    val cardio = moves.firstOrNull { it.seconds > 0 }
    val mobility = moves.filter { it !== cardio }
    val first = ui.items.firstOrNull()
    val done = rememberSaveable(saver = listSaver()) { MutableList(mobility.size) { false }.toMutableStateList() }
    var cardioDone by rememberSaveable { mutableStateOf(false) }
    val ws = rememberSaveable(saver = listSaver()) { mutableStateListOf(false, false) }
    val total = (if (cardio != null) 1 else 0) + mobility.size + if (first != null) 2 else 0
    val n = (if (cardioDone) 1 else 0) + done.count { it } + ws.count { it }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            VSpace(8.dp)
            Header(ui.day?.name ?: "", 0, onBack, "Skip", onStart)
            VSpace(16.dp)
            Text("Warm-up", style = RepType.Display, color = RepColors.Ink)
            Text("$n of $total done · about 10 min", style = RepType.Body, color = RepColors.Muted)
            VSpace(16.dp)
            if (cardio != null) TimerCard(cardio, cardio.seconds, { "Ticks itself at 0:00." }, cardioDone, RepColors.Ember) { cardioDone = true }
            SectionLabel("Mobility")
            mobility.forEachIndexed { i, m -> MoveRow(m, done[i], RepColors.Ember) { done[i] = !done[i] } }
            if (first != null) {
                val e = first.e
                SectionLabel("Warm-up sets · ${e.name.lowercase()} · don't count toward progress")
                val half = app.rep.domain.roundDownToStep(first.se.targetKg / 2, e.step.takeIf { it > 0 } ?: 2.5)
                val cards = if (e.loadType == LoadType.BODYWEIGHT) listOf("Easy × 6" to "Slow, half range", "Easy × 6" to "Full range")
                else listOf(
                    "Empty × 12" to if (e.loadType == LoadType.PLATES) "Empty sled" else "Pin at the top plate",
                    "${SessionVM.weightText(e, half)} × 8" to "Half of today's ${fmtKg(first.se.targetKg)}",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    cards.forEachIndexed { i, (t, s) ->
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                                .background(if (ws[i]) RepColors.EmberSoft else RepColors.Surface)
                                .border(1.dp, if (ws[i]) RepColors.Ember else RepColors.Stroke, RoundedCornerShape(18.dp))
                                .clickable { ws[i] = !ws[i] }.padding(16.dp),
                        ) {
                            Text(t, style = RepType.Heading, color = RepColors.Ink)
                            Text(s, style = RepType.Small, color = RepColors.Muted)
                        }
                    }
                }
            }
            // Room so the last cards never sit under the button.
            VSpace(24.dp)
        }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            PrimaryButton("Start ${first?.e?.shortName?.lowercase() ?: "session"}", Modifier.fillMaxWidth(), onClick = onStart)
        }
    }
}

@Composable
fun CoolDownScreen(ui: SessionUi, onBack: () -> Unit, onFinish: () -> Unit) {
    val moves = ui.cooldown
    val done = rememberSaveable(saver = listSaver()) { MutableList(moves.size) { false }.toMutableStateList() }
    val current = done.indexOfFirst { !it }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            VSpace(8.dp)
            Header(ui.day?.name ?: "", 2, onBack, "Skip", onFinish)
            VSpace(16.dp)
            Text("Cool-down", style = RepType.Display, color = RepColors.Ink)
            Text("${done.count { it }} of ${moves.size} done · about 3 min", style = RepType.Body, color = RepColors.Muted)
            VSpace(16.dp)
            if (current >= 0) {
                val m = moves[current]
                val each = m.seconds.coerceAtLeast(30)
                val total = if (m.perSide) each * 2 else each
                val side = if (m.amount.contains("leg")) "leg" else "side"
                TimerCard(m, total, { left ->
                    if (!m.perSide) "Ticks itself at 0:00."
                    else if (left > each) "Left $side now, then right. Ticks itself when both finish." else "Right $side now."
                }, false, RepColors.Rest) { done[current] = true }
            }
            VSpace(8.dp)
            moves.forEachIndexed { i, m -> MoveRow(m, done[i], RepColors.Rest) { done[i] = !done[i] } }
            VSpace(24.dp)
        }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            PrimaryButton("Finish session", Modifier.fillMaxWidth(), onClick = onFinish)
        }
    }
}

private fun listSaver() = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Boolean>, Boolean>(
    save = { it.toList() }, restore = { it.toMutableStateList() },
)
