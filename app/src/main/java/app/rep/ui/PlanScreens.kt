package app.rep.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rep.RepApp
import app.rep.data.Exercise
import app.rep.data.PlanItem
import app.rep.domain.DayNames
import app.rep.domain.TimeModel
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.launch

private fun minutesFor(items: List<PlanItem>, ex: Map<String, Exercise>) =
    TimeModel.minutes(items.map { TimeModel.Item(it.sets, it.restSec, ex[it.exerciseId]?.unilateral == true) })

@Composable
fun PlanScreen(onDay: (Long) -> Unit, onSettings: () -> Unit) {
    val app = RepApp.instance
    val days by app.db.plan().days().collectAsState(emptyList())
    val items by app.db.plan().allItems().collectAsState(emptyList())
    val exercises by app.db.exercises().all().collectAsState(emptyList())
    val settings by app.prefs.settings.collectAsState(null)
    val context = LocalContext.current
    rememberPerms() // re-check on resume
    val missing = permsMissing(context)
    val ex = exercises.associateBy { it.id }
    val s = settings ?: return

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(24.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Plan", style = RepType.Display, color = RepColors.Ink)
                Text("The week · tap a day to edit", style = RepType.Body, color = RepColors.Muted)
            }
            Box {
                RoundIconButton(Icons.Default.Settings, if (missing > 0) "Settings, $missing to fix" else "Settings", onClick = onSettings)
                if (missing > 0) Box(Modifier.align(Alignment.TopEnd).clip(Pill).background(RepColors.Danger).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("$missing to fix", style = RepType.Label, color = RepColors.Ink)
                }
            }
        }
        VSpace(16.dp)
        days.forEach { d ->
            val list = items.filter { it.planDayId == d.id }
            val training = d.weekday in s.trainingDays && d.kind != "rest"
            val mins = minutesFor(list, ex)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(RepColors.Surface)
                    .clickable(enabled = d.kind != "rest") { onDay(d.id) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).border(3.dp, RepColors.forKind(d.kind), CircleShape), contentAlignment = Alignment.Center) {
                    Text(DayNames.letters[d.weekday - 1], style = RepType.BodyStrong, color = RepColors.Ink)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("${DayNames.short(d.weekday)} · ${d.name}", style = RepType.BodyStrong, color = RepColors.Ink)
                    Text(
                        if (d.kind == "rest") "Walk · pepper chicken batch"
                        else "${list.sumOf { it.sets }} sets · $mins min · ends ${TimeModel.endText(s.gymStartMin, mins).removeSuffix(" PM")}" +
                            if (!training) " · not a training day" else "",
                        style = RepType.Small, color = RepColors.Muted,
                    )
                }
            }
        }
        VSpace(8.dp)
        Text("Full sets shown. Weeks 1–2 run 2 working sets per exercise.", style = RepType.Small, color = RepColors.Muted)
        VSpace(24.dp)
    }
}

@Composable
fun PlanDayScreen(dayId: Long, onBack: () -> Unit) {
    val app = RepApp.instance
    val scope = rememberCoroutineScope()
    val days by app.db.plan().days().collectAsState(emptyList())
    val stored by app.db.plan().items(dayId).collectAsState(null)
    val exercises by app.db.exercises().all().collectAsState(emptyList())
    val pain by app.db.state().pain().collectAsState(emptyList())
    val settings by app.prefs.settings.collectAsState(null)
    val ex = exercises.associateBy { it.id }
    val day = days.firstOrNull { it.id == dayId } ?: return
    val list = stored ?: return
    var open by remember { mutableStateOf(0) }
    var library by remember { mutableStateOf<PlanItem?>(null) } // item to swap, or a new one to add
    var adding by remember { mutableStateOf(false) }

    fun save(newList: List<PlanItem>) = scope.launch { app.repo.saveItems(newList) }
    fun update(i: Int, f: (PlanItem) -> PlanItem) = save(list.toMutableList().also { it[i] = f(it[i]) })

    val mins = minutesFor(list, ex)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
        item {
            VSpace(16.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackButton(onBack)
                Spacer(Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(day.name, style = RepType.Title, color = RepColors.forKind(day.kind))
                        Text(" · ${DayNames.long(day.weekday)}s", style = RepType.Heading, color = RepColors.Muted)
                    }
                    val over = if (mins > TimeModel.CAP_MIN) " · over the 55 min cap" else ""
                    Text("${list.size} exercises · ${list.sumOf { it.sets }} sets · $mins min · ends ${TimeModel.endText(settings?.gymStartMin ?: 1320, mins)}$over",
                        style = RepType.Small, color = if (over.isEmpty()) RepColors.Muted else RepColors.EmberText)
                }
            }
            VSpace(12.dp)
        }
        items(list.size, key = { list[it].id }) { i ->
            val it = list[i]
            val e = ex[it.exerciseId]
            val flagged = pain.any { p -> p.exerciseId == it.exerciseId }
            val isOpen = open == i
            Column(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(RepColors.Surface)
                    .border(1.dp, if (isOpen) RepColors.Ember else Color.Transparent, RoundedCornerShape(18.dp)),
            ) {
                Row(Modifier.fillMaxWidth().clickable { open = if (isOpen) -1 else i }.padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Box(Modifier.size(40.dp).clickable(enabled = i > 0) { save(list.toMutableList().also { l -> val t = l[i - 1]; l[i - 1] = l[i]; l[i] = t }); open = i - 1 }
                            .semantics { contentDescription = "Move ${e?.name} up" }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.KeyboardArrowUp, null, tint = if (i > 0) RepColors.Muted else RepColors.Surface3)
                        }
                        Box(Modifier.size(40.dp).clickable(enabled = i < list.lastIndex) { save(list.toMutableList().also { l -> val t = l[i + 1]; l[i + 1] = l[i]; l[i] = t }); open = i + 1 }
                            .semantics { contentDescription = "Move ${e?.name} down" }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.KeyboardArrowDown, null, tint = if (i < list.lastIndex) RepColors.Muted else RepColors.Surface3)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(e?.name ?: it.exerciseId, style = RepType.BodyStrong, color = RepColors.Ink)
                        Text("${it.sets} × ${it.repLo}–${it.repHi}${if (e?.unilateral == true) " per side" else ""} · rest ${restText(it.restSec)}", style = RepType.Small, color = RepColors.Muted)
                    }
                    if (flagged) Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x40E5484D)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text("PAIN", style = RepType.Label, color = Color(0xFFFF9C9F))
                    }
                }
                if (isOpen) Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stepper("Sets", "${it.sets}", { update(i) { p -> p.copy(sets = (p.sets - 1).coerceAtLeast(1)) } }, { update(i) { p -> p.copy(sets = (p.sets + 1).coerceAtMost(6)) } }, Modifier.weight(1f))
                        Stepper("Reps", "${it.repLo}–${it.repHi}", { update(i) { p -> if (p.repLo > 1) p.copy(repLo = p.repLo - 1, repHi = p.repHi - 1) else p } }, { update(i) { p -> p.copy(repLo = p.repLo + 1, repHi = p.repHi + 1) } }, Modifier.weight(1f))
                        Stepper("Rest", restText(it.restSec), { update(i) { p -> p.copy(restSec = (p.restSec - 30).coerceAtLeast(30)) } }, { update(i) { p -> p.copy(restSec = (p.restSec + 30).coerceAtMost(180)) } }, Modifier.weight(1f))
                    }
                    VSpace(10.dp)
                    OutlineButton("Swap from library", Modifier.fillMaxWidth()) { library = it }
                    if (flagged) {
                        VSpace(8.dp)
                        OutlineButton("Clear pain flag", Modifier.fillMaxWidth()) { scope.launch { app.repo.clearPain(it.exerciseId) } }
                    }
                    VSpace(8.dp)
                    Text("Remove from ${day.name}", style = RepType.BodyStrong, color = RepColors.Danger,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { app.db.plan().deleteItem(it) }; open = -1 }.padding(12.dp))
                }
            }
        }
        item {
            VSpace(8.dp)
            Box(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, RepColors.Stroke, RoundedCornerShape(18.dp))
                    .clickable { adding = true }, contentAlignment = Alignment.Center,
            ) { Text("+ Add exercise from library", style = RepType.BodyStrong, color = RepColors.Ink) }
            VSpace(8.dp)
            Text("Library = a list filtered to the same muscles. Changes apply from the next ${DayNames.long(day.weekday)}; logs keep their history.",
                style = RepType.Small, color = RepColors.Muted)
            VSpace(32.dp)
        }
    }

    val target = library
    if (target != null || adding) {
        val base = target?.let { ex[it.exerciseId] }
        val same = base?.swaps?.split(",")?.mapNotNull { ex[it] } ?: emptyList()
        val rest = exercises.filter { it.id != base?.id && it !in same && it.available }
        LibraryDialog(
            title = if (base != null) "Swap ${base.shortName.lowercase()}" else "Add an exercise",
            first = same.filter { it.available }, rest = rest,
            onDismiss = { library = null; adding = false },
        ) { chosen ->
            if (target != null) {
                val idx = list.indexOfFirst { it.id == target.id }
                if (idx >= 0) update(idx) { it.copy(exerciseId = chosen.id) }
            } else scope.launch {
                app.db.plan().insertItem(PlanItem(planDayId = dayId, exerciseId = chosen.id, ord = list.size, sets = 3, repLo = 10, repHi = 12, restSec = 60))
            }
            library = null; adding = false
        }
    }
}

@Composable
private fun LibraryDialog(title: String, first: List<Exercise>, rest: List<Exercise>, onDismiss: () -> Unit, onPick: (Exercise) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RepColors.Surface2,
        title = { Text(title, style = RepType.Heading) },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                if (first.isNotEmpty()) item { Text("Same muscles", style = RepType.Label, color = RepColors.Muted, modifier = Modifier.padding(vertical = 6.dp)) }
                items(first) { LibRow(it, onPick) }
                item { Text(if (first.isEmpty()) "All machines" else "Everything else", style = RepType.Label, color = RepColors.Muted, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)) }
                items(rest) { LibRow(it, onPick) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = RepColors.Ink) } },
    )
}

@Composable
private fun LibRow(e: Exercise, onPick: (Exercise) -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable { onPick(e) }.padding(horizontal = 8.dp, vertical = 8.dp)) {
        Text(e.name, style = RepType.BodyStrong, color = RepColors.Ink)
        Text(e.muscles, style = RepType.Small, color = RepColors.Muted)
    }
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(RepColors.Line))
