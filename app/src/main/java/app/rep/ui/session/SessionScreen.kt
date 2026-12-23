package app.rep.ui.session

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rep.RepApp
import app.rep.data.LoadType
import app.rep.data.SetLog
import app.rep.domain.Rir
import app.rep.domain.fmtKg
import app.rep.domain.plateLine
import app.rep.session.RestController
import app.rep.ui.BottomBar
import app.rep.ui.Chip
import app.rep.ui.OutlineButton
import app.rep.ui.Pill
import app.rep.ui.PrimaryButton
import app.rep.ui.SetCheck
import app.rep.ui.VSpace
import app.rep.ui.restText
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.launch

@Composable
fun SessionScreen(sid: Long, onExit: () -> Unit, onSummary: (Long) -> Unit) {
    val vm: SessionVM = viewModel(key = "session-$sid") { SessionVM(sid) }
    val ui = vm.ui.collectAsState().value ?: run {
        Box(Modifier.fillMaxSize().background(RepColors.Ground)); return
    }
    val context = LocalContext.current
    val rest by vm.rest.collectAsState()
    val go by RestController.go.collectAsState()
    var restOpen by remember { mutableStateOf(true) }
    var confirmQuit by remember { mutableStateOf(false) }
    LaunchedEffect(rest?.endsAt) { if (rest != null) restOpen = true }

    val finish: () -> Unit = { vm.finish(context) { id -> if (id > 0) onSummary(id) else onExit() } }

    Box(Modifier.fillMaxSize().background(RepColors.Ground)) {
        when (ui.session.phase) {
            "warmup" -> WarmupScreen(ui, onBack = onExit, onStart = { vm.setPhase("train", 0) })
            "cooldown" -> CoolDownScreen(ui, onBack = { vm.setPhase("train") }, onFinish = finish)
            else -> TrainPager(ui, vm, onQuit = { confirmQuit = true }, onCoolDown = { vm.setPhase("cooldown") })
        }

        val r = rest
        if (r != null && restOpen) {
            RestScreen(r, onCollapse = { restOpen = false }, onAdjust = { RestController.adjust(context, it) },
                onSkip = { RestController.skip(context) })
        } else if (r != null) {
            RestPill(r) { restOpen = true }
        } else if (go != null && ui.session.phase == "train") {
            Box(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).fillMaxWidth().height(56.dp).clip(Pill)
                    .background(RepColors.Ember).clickable { RestController.clearGo() },
                contentAlignment = Alignment.Center,
            ) { Text("Go: $go", style = RepType.Heading, color = RepColors.Ground) }
        }
    }

    BackHandler(enabled = ui.session.phase == "train" && rest == null) { confirmQuit = true }
    BackHandler(enabled = rest != null && restOpen) { restOpen = false }

    if (confirmQuit) {
        AlertDialog(
            onDismissRequest = { confirmQuit = false },
            containerColor = RepColors.Surface2,
            title = { Text("End the session?", style = RepType.Heading) },
            text = { Text("Everything you've logged is saved. Exercises you didn't touch are skipped, not failed.", style = RepType.Body) },
            confirmButton = { TextButton(onClick = { confirmQuit = false; finish() }) { Text("Save and end", color = RepColors.Ember) } },
            dismissButton = { TextButton(onClick = { confirmQuit = false }) { Text("Keep going", color = RepColors.Ink) } },
        )
    }
}

@Composable
private fun TrainPager(ui: SessionUi, vm: SessionVM, onQuit: () -> Unit, onCoolDown: () -> Unit) {
    val items = ui.items
    if (items.isEmpty()) { onCoolDown(); return }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = ui.session.currentIdx.coerceIn(0, items.lastIndex)) { items.size }
    val video = remember { VideoController() }
    val page = pager.currentPage.coerceIn(0, items.lastIndex)
    val current = items[page]
    val compact = current.sets.size >= 3
    val canStream = remember(ui.settings.videoOnData) { canStreamVideo(context, ui.settings.videoOnData) }
    val allExercises by RepApp.instance.db.exercises().all().collectAsState(emptyList())

    var stepperFor by remember { mutableStateOf<Pair<ExerciseUi, SetLog>?>(null) }
    var swapFor by remember { mutableStateOf<Pair<ExerciseUi, Int>?>(null) }
    var howTo by remember { mutableStateOf<ExerciseUi?>(null) }
    var askRir by remember { mutableStateOf<ExerciseUi?>(null) }
    var replaceFor by remember { mutableStateOf<ExerciseUi?>(null) }
    var loopFor by remember { mutableStateOf<ExerciseUi?>(null) }

    // Autoplay (muted) only once the page has settled fully in view; cue on swipe.
    LaunchedEffect(pager.settledPage, items[pager.settledPage.coerceIn(0, items.lastIndex)].e) {
        val it = items[pager.settledPage.coerceIn(0, items.lastIndex)]
        vm.setIdx(pager.settledPage)
        video.show(it.e.videoId, it.e.loopStart, it.e.loopEnd, play = canStream)
    }
    LaunchedEffect(pager.isScrollInProgress) { if (pager.isScrollInProgress) video.pause() }

    fun goNext(from: ExerciseUi) {
        RestController.clearGo() // "Go: set 2" was about the exercise just finished
        val i = items.indexOfFirst { it.se.id == from.se.id }
        val next = items.withIndex().firstOrNull { (k, v) -> k > i && !v.se.finished }?.index
            ?: items.withIndex().firstOrNull { (k, v) -> k != i && !v.se.finished }?.index
        if (next == null) onCoolDown() else scope.launch { pager.animateScrollToPage(next) }
    }

    val finishExercise: (ExerciseUi) -> Unit = { it ->
        if (it.needsRir) askRir = it else { vm.finishExercise(it); goNext(it) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val videoHeight: Dp = if (compact) 240.dp else 300.dp
        Box(Modifier.fillMaxWidth().height(videoHeight)) {
            val clip = current.e.ownClipUri
            if (clip != null) OwnClipBox(clip, Modifier.fillMaxSize())
            else {
                YouTubeBox(video, Modifier.fillMaxSize())
                // Messages replace the video only when it can't play; nothing is drawn over a playing video.
                if (!canStream) VideoMessage("Video needs data", "Setup and steps are in How to. Logging works offline.", null, Modifier.fillMaxSize())
                else if (video.error != null) VideoMessage("Video unavailable", "It was removed or can't be embedded.", "Replace video", Modifier.fillMaxSize()) { replaceFor = current }
            }
        }
        // Progress line under the video.
        val prog = if (video.duration > 0) {
            val start = current.e.loopStart.toFloat()
            val end = if (current.e.loopEnd > 0) current.e.loopEnd.toFloat() else video.duration
            ((video.second - start) / (end - start).coerceAtLeast(1f)).coerceIn(0f, 1f)
        } else 0f
        Box(Modifier.fillMaxWidth().height(3.dp).background(RepColors.Surface3)) {
            Box(Modifier.fillMaxWidth(prog).height(3.dp).background(RepColors.Ember))
        }
        ControlBar(
            label = "${page + 1} of ${items.size} · ${ui.day?.name ?: ""}",
            loop = loopLabel(current.e.loopStart, current.e.loopEnd),
            muted = video.muted,
            onBack = onQuit,
            onLoop = { loopFor = current },
            onMute = { video.toggleMute() },
        )
        HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 0) { p ->
            ExercisePage(
                item = items[p], week = ui.session.week, settings = ui.settings,
                compact = items[p].sets.size >= 3,
                onTapSet = { stepperFor = items[p] to it },
                onToggle = { vm.toggle(context, items[p], it) },
                onRir = { s, r -> vm.pickRir(items[p], s, r) },
                onHowTo = { howTo = items[p] },
            )
        }
        BottomBar {
            OutlineButton("Machine taken", Modifier.weight(1.15f)) { swapFor = current to 0 }
            OutlineButton("Hurts", Modifier.weight(0.7f)) { swapFor = current to 1 }
            PrimaryButton("Finish exercise ›", Modifier.weight(1.4f), compact = true) { finishExercise(current) }
        }
        Spacer(Modifier.navigationBarsPadding())
    }

    stepperFor?.let { (item, set) ->
        val live = items.firstOrNull { it.se.id == item.se.id }?.sets?.firstOrNull { it.id == set.id } ?: set
        StepperSheet(item, live, ui.settings, onChange = { vm.update(it) }, onDismiss = { stepperFor = null })
    }
    swapFor?.let { (item, reason) ->
        SwapSheet(item, reason, allExercises, onDismiss = { swapFor = null },
            onPostpone = { vm.postpone(item); swapFor = null },
            onSwap = { id, replace, pain -> vm.swap(item, id, replace, pain); swapFor = null })
    }
    howTo?.let { item ->
        HowToSheet(item, onDismiss = { howTo = null }, onSaveSetting = { vm.saveSetting(item.e.id, it) },
            onReplaceVideo = { howTo = null; replaceFor = item })
    }
    askRir?.let { item ->
        AlertDialog(
            onDismissRequest = { askRir = null },
            containerColor = RepColors.Surface2,
            title = { Text("Reps left on the last set?", style = RepType.Heading) },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rir.labels.forEachIndexed { k, l ->
                        Chip(l, false, Modifier.weight(1f)) {
                            val last = item.sets.last { it.done }
                            vm.pickRir(item, last, k)
                            vm.finishExercise(item)
                            askRir = null
                            goNext(item)
                        }
                    }
                }
            },
            confirmButton = {},
        )
    }
    replaceFor?.let { item ->
        ReplaceVideoDialog(onDismiss = { replaceFor = null }) { id -> vm.replaceVideo(item.e, id); replaceFor = null }
    }
    loopFor?.let { item ->
        LoopDialog(item.e.loopStart, item.e.loopEnd, video.second.toInt(), onDismiss = { loopFor = null }) { s, e ->
            vm.setLoop(item.e, s, e); loopFor = null
        }
    }
}

private fun loopLabel(start: Int, end: Int): String =
    if (end <= 0) "LOOP ALL" else "LOOP %d:%02d–%d:%02d".format(start / 60, start % 60, end / 60, end % 60)

@Composable
private fun ControlBar(label: String, loop: String, muted: Boolean, onBack: () -> Unit, onLoop: () -> Unit, onMute: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).background(RepColors.Surface).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = "End session" }, contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = RepColors.Ink)
        }
        Text(label, style = RepType.BodyStrong, color = RepColors.Ink, modifier = Modifier.weight(1f))
        Box(
            Modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(RepColors.Surface3).clickable(onClick = onLoop)
                .padding(horizontal = 10.dp).semantics { contentDescription = "Loop: $loop. Tap to set" },
            contentAlignment = Alignment.Center,
        ) { Text(loop, style = RepType.Label, color = RepColors.Ink2) }
        Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onMute).semantics { contentDescription = if (muted) "Unmute" else "Mute" }, contentAlignment = Alignment.Center) {
            Icon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, null, tint = RepColors.Ink)
        }
    }
}

@Composable
private fun ExercisePage(
    item: ExerciseUi, week: Int, settings: app.rep.data.Settings, compact: Boolean,
    onTapSet: (SetLog) -> Unit, onToggle: (SetLog) -> Unit, onRir: (SetLog, Int) -> Unit, onHowTo: () -> Unit,
) {
    val e = item.e
    val se = item.se
    val rowH = if (compact) 52.dp else 56.dp
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        VSpace(14.dp)
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(e.name, style = RepType.Title, color = RepColors.Ink)
                val perSide = if (e.unilateral) " per side" else ""
                Text("${se.sets} × ${se.repLo}–${se.repHi}$perSide · rest ${restText(se.restSec)} · week $week", style = RepType.Body, color = RepColors.Muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                val big = if (e.loadType == LoadType.BODYWEIGHT) "BW" else fmtKg(se.targetKg)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(big, style = RepType.Display.copy(fontSize = 40.sp), color = RepColors.Ember)
                    if (e.loadType != LoadType.BODYWEIGHT) Text(if (e.loadType == LoadType.PLATES || e.perSide) " kg/side" else " kg", style = RepType.BodyStrong, color = RepColors.Ember, modifier = Modifier.padding(bottom = 6.dp))
                }
                Text(if (se.calibration) "start weight" else "today", style = RepType.Small, color = RepColors.Muted)
            }
        }
        if (e.loadType == LoadType.PLATES) {
            Text(plateLine(se.targetKg, settings.smallestPlate, settings.sledKg), style = RepType.Small, color = RepColors.Ink2)
        }
        VSpace(10.dp)
        // One compact card: reason line + his setup + How to. With 3+ sets the reason folds into the header.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RepColors.Surface)) {
            Box(Modifier.fillMaxWidth().background(Color(0xFF33201A)).padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 12.dp)) {
                Text(se.reason + if (item.pain) " · pain flag on" else "", style = if (compact) RepType.Small else RepType.Body, color = RepColors.Ink, maxLines = if (compact) 1 else 3)
            }
            Row(Modifier.fillMaxWidth().clickable(onClick = onHowTo).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tune, null, tint = RepColors.Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                val txt = buildAnnotatedString {
                    append("Setup: ")
                    withStyle(SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = RepColors.Ink)) {
                        append(item.setting.ifBlank { "tap to save yours" })
                    }
                }
                Text(txt, style = RepType.Small, color = RepColors.Muted, modifier = Modifier.weight(1f), maxLines = 1)
                Text("How to", style = RepType.BodyStrong, color = RepColors.Ember)
            }
        }
        VSpace(8.dp)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text("Set", style = RepType.Small, color = RepColors.Muted, modifier = Modifier.width(36.dp))
            Text("Weight", style = RepType.Small, color = RepColors.Muted, modifier = Modifier.weight(1f))
            Text("Reps", style = RepType.Small, color = RepColors.Muted, modifier = Modifier.weight(1f))
            Text("Done", style = RepType.Small, color = RepColors.Muted, modifier = Modifier.width(56.dp))
        }
        item.sets.forEachIndexed { i, s ->
            val last = item.last.getOrNull(i)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${i + 1}", style = RepType.Number, color = RepColors.Muted, modifier = Modifier.width(28.dp))
                ValueBox(
                    value = if (e.loadType == LoadType.BODYWEIGHT) "BW" else "${fmtKg(s.kg)} kg",
                    last = if (last == null) "last —" else "last ${if (e.loadType == LoadType.BODYWEIGHT) "BW" else fmtKg(last.kg)}",
                    done = s.done, height = rowH, modifier = Modifier.weight(1f),
                    label = "Set ${i + 1} weight ${fmtKg(s.kg)}. Tap to change",
                ) { onTapSet(s) }
                ValueBox(
                    value = "${s.reps}", last = if (last == null) "last —" else "last ${last.reps}",
                    done = s.done, height = rowH, modifier = Modifier.weight(1f),
                    label = "Set ${i + 1} reps ${s.reps}. Tap to change",
                ) { onTapSet(s) }
                SetCheck(s.done, if (s.done) "Set ${i + 1} done. Tap to undo" else "Mark set ${i + 1} done and start rest", size = rowH) { onToggle(s) }
            }
            val isLastDone = s.done && item.sets.none { it.idx > s.idx && it.done } && i == item.sets.lastIndex
            if (s.done && (se.calibration || isLastDone)) {
                Row(Modifier.fillMaxWidth().padding(start = 36.dp, top = 2.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Reps left", style = RepType.Small, color = RepColors.Muted)
                    Rir.labels.forEachIndexed { k, l -> Chip(l, s.rir == k, Modifier.weight(1f)) { onRir(s, k) } }
                }
            }
        }
        VSpace(16.dp)
    }
}

@Composable
private fun ValueBox(value: String, last: String, done: Boolean, height: Dp, modifier: Modifier, label: String, onClick: () -> Unit) {
    Column(
        modifier.height(height).clip(Pill).background(if (done) Color.Transparent else RepColors.Surface2)
            .border(1.dp, if (done) RepColors.Line else RepColors.Stroke, Pill)
            .clickable(onClick = onClick).padding(horizontal = 12.dp)
            .semantics { contentDescription = label },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(value, style = RepType.Number, color = RepColors.Ink, maxLines = 1)
        Text(last, style = RepType.Small.copy(fontSize = 11.sp, lineHeight = 13.sp), color = RepColors.Muted, maxLines = 1)
    }
}
