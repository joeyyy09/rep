package app.rep.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rep.data.Exercise
import app.rep.data.LoadType
import app.rep.data.SetLog
import app.rep.data.Settings
import app.rep.domain.fmtKg
import app.rep.domain.plateLine
import app.rep.ui.CloseButton
import app.rep.ui.OutlineButton
import app.rep.ui.Pill
import app.rep.ui.PrimaryButton
import app.rep.ui.Segmented
import app.rep.ui.StepBtn
import app.rep.ui.VSpace
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType

/** Tap a weight or reps: value in big type, 56 dp −/+ by the machine's step. No keyboard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepperSheet(item: ExerciseUi, set: SetLog, settings: Settings, onChange: (SetLog) -> Unit, onDismiss: () -> Unit) {
    val e = item.e
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = RepColors.Surface2) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).navigationBarsPadding()) {
            Text("Set ${set.idx + 1} · ${e.shortName}", style = RepType.Heading, color = RepColors.Ink)
            VSpace(16.dp)
            if (e.loadType != LoadType.BODYWEIGHT) {
                BigStepper(
                    label = if (e.loadType == LoadType.PLATES || e.perSide) "Weight (kg per side)" else "Weight (kg)",
                    value = fmtKg(set.kg),
                    onMinus = { onChange(set.copy(kg = (set.kg - e.step).coerceAtLeast(0.0))) },
                    onPlus = { onChange(set.copy(kg = set.kg + e.step)) },
                )
                if (e.loadType == LoadType.PLATES) Text(plateLine(set.kg, settings.smallestPlate, settings.sledKg), style = RepType.Small, color = RepColors.Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                VSpace(16.dp)
            }
            BigStepper(
                label = "Reps", value = "${set.reps}",
                onMinus = { onChange(set.copy(reps = (set.reps - 1).coerceAtLeast(0))) },
                onPlus = { onChange(set.copy(reps = set.reps + 1)) },
            )
            VSpace(20.dp)
            PrimaryButton("Done", Modifier.fillMaxWidth(), onClick = onDismiss)
            VSpace(16.dp)
        }
    }
}

@Composable
private fun BigStepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = RepType.Small, color = RepColors.Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).border(1.dp, RepColors.Stroke, CircleShape)) { StepBtn("−", "Less $label", onMinus, size = 56.dp) }
            Text(value, style = RepType.BigNumber, color = RepColors.Ink, textAlign = TextAlign.Center, modifier = Modifier.width(160.dp))
            Box(Modifier.size(56.dp).clip(CircleShape).border(1.dp, RepColors.Stroke, CircleShape)) { StepBtn("+", "More $label", onPlus, size = 56.dp) }
        }
    }
}

/** Machine taken / Hurts: three alternatives for the same muscles. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwapSheet(
    item: ExerciseUi, initialReason: Int, all: List<Exercise>, onDismiss: () -> Unit,
    onPostpone: () -> Unit, onSwap: (id: String, replaceInPlan: Boolean, pain: Boolean) -> Unit,
) {
    var reason by remember { mutableIntStateOf(initialReason) }
    val byId = all.associateBy { it.id }
    val alts = item.e.swaps.split(",").mapNotNull { byId[it] }.filter { it.available }.take(3)
    var pick by remember { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = RepColors.Surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Swap ${item.e.shortName.lowercase()}", style = RepType.Title, color = RepColors.Ink)
                    Text("Same muscles: ${item.e.muscles.lowercase()}", style = RepType.Body, color = RepColors.Muted)
                }
                CloseButton(onDismiss)
            }
            VSpace(16.dp)
            Segmented(listOf("Machine taken", "Hurts (joint)"), reason) { reason = it }
            VSpace(16.dp)
            if (alts.isEmpty()) Text("No other machine for these muscles is marked as available.", style = RepType.Body, color = RepColors.Muted)
            alts.forEachIndexed { i, a ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(RepColors.Surface2)
                        .border(1.dp, if (i == pick) RepColors.Ember else Color.Transparent, RoundedCornerShape(18.dp))
                        .clickable { pick = i }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = RepType.BodyStrong, color = RepColors.Ink)
                        Text(a.muscles, style = RepType.Small, color = RepColors.Muted)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(SessionVM.weightText(a, a.startKg), style = RepType.Number, color = RepColors.Ink)
                        Text("start", style = RepType.Small, color = RepColors.Muted)
                    }
                }
            }
            VSpace(8.dp)
            if (reason == 1) {
                Text("${item.e.shortName} gets a pain flag: no weight increases until you clear it in Plan. It never clears by itself.",
                    style = RepType.Small, color = RepColors.EmberText)
            } else {
                Text(
                    "Or come back to ${item.e.shortName.lowercase()} after the next exercise.",
                    style = RepType.Body, color = RepColors.Muted,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onPostpone).padding(vertical = 12.dp),
                )
            }
            VSpace(16.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton("Just today", Modifier.weight(1f), enabled = alts.isNotEmpty()) { onSwap(alts[pick].id, false, reason == 1) }
                OutlineButton("Replace in plan", Modifier.weight(1f)) { if (alts.isNotEmpty()) onSwap(alts[pick].id, true, reason == 1) }
            }
            VSpace(16.dp)
        }
    }
}

/** How-to sheet: setup, numbered steps, feel, breathing, mistakes, his own machine setting. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HowToSheet(item: ExerciseUi, onDismiss: () -> Unit, onSaveSetting: (String) -> Unit, onReplaceVideo: () -> Unit) {
    val e = item.e
    var editing by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = RepColors.Surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(e.name, style = RepType.Title, color = RepColors.Ink)
            Text(e.muscles, style = RepType.Body, color = RepColors.Muted)
            VSpace(20.dp)
            Text("Set up the machine", style = RepType.Heading, color = RepColors.Ink)
            VSpace(6.dp)
            Text(e.setup, style = RepType.Body, color = RepColors.Ink2)
            VSpace(12.dp)
            Row(Modifier.fillMaxWidth().clip(Pill).background(RepColors.Surface2).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text("My setting", style = RepType.Small, color = RepColors.Muted)
                    Text(item.setting.ifBlank { "Not saved yet" }, style = RepType.BodyStrong, color = RepColors.Ink)
                }
                TextButton(onClick = { editing = true }, modifier = Modifier.height(56.dp)) { Text("Edit", color = RepColors.Ember) }
            }
            VSpace(20.dp)
            Text("Do the rep", style = RepType.Heading, color = RepColors.Ink)
            VSpace(6.dp)
            e.steps.split("\n").filter { it.isNotBlank() }.forEachIndexed { i, s ->
                Row(Modifier.padding(vertical = 5.dp)) {
                    Text("${i + 1}", style = RepType.BodyStrong, color = RepColors.Ember, modifier = Modifier.width(24.dp))
                    Text(s, style = RepType.Body, color = RepColors.Ink2)
                }
            }
            VSpace(16.dp)
            Text("Feel it in", style = RepType.Small, color = RepColors.Muted)
            Text(e.feel, style = RepType.Body, color = RepColors.Ink)
            VSpace(10.dp)
            Text("Breathing", style = RepType.Small, color = RepColors.Muted)
            Text(e.breathing, style = RepType.Body, color = RepColors.Ink)
            VSpace(20.dp)
            Text("Common mistakes", style = RepType.Heading, color = RepColors.Ink)
            VSpace(6.dp)
            e.mistakes.split("\n").filter { it.isNotBlank() }.forEach { m ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text("•", style = RepType.Body, color = RepColors.Ember, modifier = Modifier.width(18.dp))
                    Text(m, style = RepType.Body, color = RepColors.Ink2)
                }
            }
            VSpace(20.dp)
            OutlineButton("Replace video", Modifier.fillMaxWidth(), onClick = onReplaceVideo)
            VSpace(24.dp)
        }
    }
    if (editing) {
        TextDialog("My setting", item.setting, "Seat 4 · handles at nipple line", onDismiss = { editing = false }) {
            onSaveSetting(it); editing = false
        }
    }
}

@Composable
fun TextDialog(title: String, initial: String, hint: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RepColors.Surface2,
        title = { Text(title, style = RepType.Heading) },
        text = { OutlinedTextField(text, { text = it }, placeholder = { Text(hint) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(text.trim()) }) { Text("Save", color = RepColors.Ember) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = RepColors.Ink) } },
    )
}

@Composable
fun ReplaceVideoDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val id = parseYouTubeId(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RepColors.Surface2,
        title = { Text("Replace video", style = RepType.Heading) },
        text = {
            Column {
                Text("Paste a YouTube link. Recording your own clip comes in a later update.", style = RepType.Small, color = RepColors.Muted)
                VSpace(8.dp)
                OutlinedTextField(text, { text = it }, placeholder = { Text("https://youtu.be/…") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = id != null, onClick = { id?.let(onSave) }) { Text("Use this video", color = if (id != null) RepColors.Ember else RepColors.Muted) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = RepColors.Ink) } },
    )
}

/** Trim the loop to the demo part: set start / end from where the video is now. */
@Composable
fun LoopDialog(start: Int, end: Int, now: Int, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    var s by remember { mutableIntStateOf(start) }
    var e by remember { mutableIntStateOf(end) }
    fun t(x: Int) = if (x <= 0) "end" else "%d:%02d".format(x / 60, x % 60)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RepColors.Surface2,
        title = { Text("Loop the demo part", style = RepType.Heading) },
        text = {
            Column {
                Text("Video is at ${"%d:%02d".format(now / 60, now % 60)}.", style = RepType.Small, color = RepColors.Muted)
                VSpace(12.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Start ${"%d:%02d".format(s / 60, s % 60)}", style = RepType.BodyStrong, modifier = Modifier.weight(1f))
                    StepBtn("−", "Start earlier", { s = (s - 1).coerceAtLeast(0) }, style = RepType.Heading)
                    StepBtn("+", "Start later", { s += 1 }, style = RepType.Heading)
                    TextButton(onClick = { s = now }) { Text("Now", color = RepColors.Ember) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("End ${t(e)}", style = RepType.BodyStrong, modifier = Modifier.weight(1f))
                    StepBtn("−", "End earlier", { e = (e - 1).coerceAtLeast(0) }, style = RepType.Heading)
                    StepBtn("+", "End later", { e += 1 }, style = RepType.Heading)
                    TextButton(onClick = { e = now }) { Text("Now", color = RepColors.Ember) }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { s = 0; e = 0 }) { Text("Whole video", color = RepColors.Ink) }
            }
        },
        confirmButton = { TextButton(enabled = e == 0 || e > s, onClick = { onSave(s, e) }) { Text("Save", color = RepColors.Ember) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = RepColors.Ink) } },
    )
}
