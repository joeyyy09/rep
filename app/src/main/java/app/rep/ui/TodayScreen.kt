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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.LocalFireDepartment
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rep.RepApp
import app.rep.data.PlanDay
import app.rep.data.Session
import app.rep.domain.DayNames
import app.rep.domain.TimeModel
import app.rep.domain.TodayInfo
import app.rep.domain.monday
import app.rep.health.HealthStatus
import app.rep.ui.health.ConnectRow
import app.rep.ui.health.HealthStrip
import app.rep.ui.health.OnResume
import app.rep.ui.health.rememberHealthActions
import app.rep.ui.session.SessionVM
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class TodayRow(val name: String, val scheme: String, val kg: String)
data class WeekDisc(val date: LocalDate, val letter: String, val kind: String, val done: Boolean)

data class TodayUi(
    val info: TodayInfo,
    val rows: List<TodayRow>,
    val meta: String,
    val active: Session?,
    val activeDone: Int,
    val activeTotal: Int,
    val week: List<WeekDisc>,
    val streak: Int,
    val days: List<PlanDay>,
)

class TodayVM : ViewModel() {
    private val app = RepApp.instance
    private val repo = app.repo
    val override = MutableStateFlow<Long?>(null)

    val ui: StateFlow<TodayUi?> = combine(
        app.db.sessions().finished(), app.db.sessions().observeActive(), app.db.plan().allItems(), app.prefs.settings,
        combine(override, app.db.state().all(), app.db.exercises().all()) { o, _, _ -> o },
    ) { finished, active, _, settings, ov ->
        val date = LocalDate.now()
        val info = repo.today(date, active?.planDayId ?: ov)
        val days = app.db.plan().daysNow()
        val day = info.day
        val rows = mutableListOf<TodayRow>()
        val timeItems = mutableListOf<TimeModel.Item>()
        if (day != null) {
            for (item in app.db.plan().itemsNow(day.id)) {
                val e = app.db.exercises().get(item.exerciseId) ?: continue
                val t = repo.target(e, item, info.week, info.deload, info.restart)
                val perSide = if (e.unilateral) " per side" else ""
                rows += TodayRow(e.name, "${t.sets} × ${t.repLo}–${t.repHi}$perSide · rest ${restText(item.restSec)}", SessionVM.weightText(e, t.kg))
                timeItems += TimeModel.Item(t.sets, item.restSec, e.unilateral)
            }
        }
        val mins = TimeModel.minutes(timeItems)
        val monday = date.monday()
        val week = (0..6).map { k ->
            val d = monday.plusDays(k.toLong())
            val pd = days.firstOrNull { it.weekday == k + 1 }
            WeekDisc(d, DayNames.letters[k], if ((k + 1) in settings.trainingDays) pd?.kind ?: "rest" else "rest",
                finished.any { it.date == d.toEpochDay() })
        }
        var activeDone = 0; var activeTotal = 0
        if (active != null) {
            val sets = app.db.sessions().setsNow(active.id).filter { !it.isWarmup }
            activeDone = sets.count { it.done }; activeTotal = sets.size
        }
        TodayUi(
            info = info, rows = rows,
            meta = "${timeItems.sumOf { it.sets }} sets · ~$mins min · ends ~${TimeModel.endText(settings.gymStartMin, mins)}",
            active = active, activeDone = activeDone, activeTotal = activeTotal, week = week,
            streak = streak(finished.map { it.date }, monday.toEpochDay()), days = days,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Weeks in a row with at least 4 sessions; this week counts once it gets there. */
    private fun streak(dates: List<Long>, thisMonday: Long): Int {
        fun count(m: Long) = dates.count { it in m..(m + 6) }
        var n = if (count(thisMonday) >= 4) 1 else 0
        var m = thisMonday - 7
        while (count(m) >= 4) { n++; m -= 7 }
        return n
    }

    fun start(dayId: Long, onStarted: (Long) -> Unit) = viewModelScope.launch { onStarted(repo.startSession(dayId)) }
    fun acceptDeload() = viewModelScope.launch { repo.acceptDeload(LocalDate.now()) }
    fun acceptRestart() = viewModelScope.launch { repo.acceptRestart(LocalDate.now()) }
    fun dismissOffers() = viewModelScope.launch { repo.dismissOffers(LocalDate.now()) }
}

@Composable
fun TodayScreen(onSession: (Long) -> Unit, onEditDay: (Long) -> Unit, onSummary: (Long) -> Unit) {
    val vm: TodayVM = viewModel { TodayVM() }
    val app = RepApp.instance
    val scope = rememberCoroutineScope()
    val settings by app.prefs.settings.collectAsState(null)
    val access by app.health.access.collectAsState()
    val healthNow by app.health.today.collectAsState()
    val healthActions = rememberHealthActions { app.health.refreshToday() }
    OnResume { app.health.refreshToday() }
    val ui = vm.ui.collectAsState().value ?: return
    val health = healthNow?.takeIf { it.date == LocalDate.now() }
    val info = ui.info
    val day = info.day
    var pickDay by remember { mutableStateOf(false) }
    val color = RepColors.forKind(day?.kind ?: "rest")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(24.dp)
        val dateText = info.date.format(DateTimeFormatter.ofPattern("EEEE · d MMM"))
        Text("$dateText · Week ${info.week}", style = RepType.Body, color = RepColors.Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(day?.name ?: if (info.doneThisWeek.size >= 6) "Week done" else "Rest day", style = RepType.Display.copy(fontSize = androidx.compose.ui.unit.TextUnit(40f, androidx.compose.ui.unit.TextUnitType.Sp)), color = color)
                val focus = when {
                    day == null -> "Walk, eat, sleep"
                    info.shifted -> "${DayNames.short(info.date.dayOfWeek.value)} · running ${day.name} · ${day.focus.lowercase()}"
                    else -> day.focus
                }
                Text(focus, style = RepType.Body, color = RepColors.Ink2)
            }
            Row(
                Modifier.clip(RoundedCornerShape(28.dp)).background(RepColors.Surface2).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.LocalFireDepartment, null, tint = RepColors.Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("${ui.streak}", style = RepType.Heading, color = RepColors.Ink)
                Spacer(Modifier.width(6.dp))
                Text("week\nstreak", style = RepType.Small, color = RepColors.Muted)
            }
        }
        VSpace(16.dp)
        WeekStrip(ui.week, info.date)
        VSpace(16.dp)

        if (info.deloadOffer || info.restartOffer) {
            OfferCard(
                if (info.restartOffer) "Welcome back" else "Deload week",
                if (info.restartOffer) "It's been a week or more. Restart at 90% of your last weights this week?"
                else "Lighter on purpose: 60% of the weight, 2 sets each, this week only.",
                onAccept = { if (info.restartOffer) vm.acceptRestart() else vm.acceptDeload() },
                onDismiss = { vm.dismissOffers() },
            )
            VSpace(12.dp)
        }

        val active = ui.active
        when {
            active != null -> StartButton("Resume ${day?.name ?: ""}", "${ui.activeDone} of ${ui.activeTotal} sets done", ui.activeDone / ui.activeTotal.coerceAtLeast(1).toFloat()) { onSession(active.id) }
            info.doneToday != null -> {
                StartButton("${day?.name ?: "Session"} done", "See tonight's summary", 1f) { onSummary(info.doneToday.id) }
            }
            day != null -> StartButton("Start ${day.name}", ui.meta, null) { vm.start(day.id, onSession) }
            else -> RestCard(health?.steps)
        }

        val restDay = active == null && info.doneToday == null && day == null
        if (health != null && (health.empty || !restDay || health.sleep != null || health.resting != null)) {
            VSpace(12.dp)
            HealthStrip(health, showSteps = !restDay)
        }
        val a = access
        if (a != null && !a.connected && a.status != HealthStatus.UNAVAILABLE && settings?.healthRowDismissed == false) {
            VSpace(12.dp)
            ConnectRow(a, healthActions.connect) { scope.launch { app.prefs.update { it.copy(healthRowDismissed = true) } } }
        }

        if (day != null && info.doneToday == null) {
            VSpace(12.dp)
            ListRow(lead = { Text("·", style = RepType.Heading, color = RepColors.Muted) }, title = "Warm-up", sub = null, trail = "10 min")
            ui.rows.forEachIndexed { i, r ->
                ListRow(lead = { Text("${i + 1}", style = RepType.Heading, color = color) }, title = r.name, sub = r.scheme, trail = r.kg)
            }
            ListRow(lead = { Text("·", style = RepType.Heading, color = RepColors.Muted) }, title = "Cool-down", sub = null, trail = "3 min")
        }
        VSpace(16.dp)
        if (active == null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlineButton("Do a different day", Modifier.weight(1f)) { pickDay = true }
            if (day != null) OutlineButton("Edit this session", Modifier.weight(1f)) { onEditDay(day.id) }
        }
        VSpace(24.dp)
    }

    if (pickDay) {
        AlertDialog(
            onDismissRequest = { pickDay = false },
            containerColor = RepColors.Surface2,
            title = { Text("Run a different session today", style = RepType.Heading) },
            text = {
                Column {
                    ui.days.filter { it.kind != "rest" }.forEach { d ->
                        val done = d.id in info.doneThisWeek
                        Row(
                            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp))
                                .clickable { vm.override.value = d.id; pickDay = false }.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(RepColors.forKind(d.kind)))
                            Spacer(Modifier.width(12.dp))
                            Text(d.name, style = RepType.BodyStrong, color = RepColors.Ink, modifier = Modifier.weight(1f))
                            Text(if (done) "done this week" else DayNames.short(d.weekday), style = RepType.Small, color = RepColors.Muted)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.override.value = null; pickDay = false }) { Text("Back to plan", color = RepColors.Ember) } },
        )
    }
}

@Composable
private fun WeekStrip(week: List<WeekDisc>, today: LocalDate) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        week.forEach { d ->
            val c = RepColors.forKind(d.kind)
            val isToday = d.date == today
            Column(
                Modifier.clip(RoundedCornerShape(14.dp)).background(if (isToday) RepColors.Surface2 else Color.Transparent)
                    .padding(horizontal = 6.dp, vertical = 8.dp)
                    .semantics { contentDescription = "${DayNames.long(d.date.dayOfWeek.value)} ${d.date.dayOfMonth}, ${if (d.done) "done" else "planned"}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(if (d.done) c else Color.Transparent).border(3.dp, c, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(d.letter, style = RepType.BodyStrong, color = if (d.done) RepColors.Ground else RepColors.Ink) }
                VSpace(4.dp)
                Text("${d.date.dayOfMonth}", style = RepType.Small, color = if (isToday) RepColors.Ink else RepColors.Muted)
            }
        }
    }
}

@Composable
private fun StartButton(title: String, sub: String, progress: Float?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(RepColors.Ember).clickable(onClick = onClick).padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = RepType.Title, color = RepColors.Ground)
            Text(sub, style = RepType.Body, color = RepColors.Ground)
        }
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            if (progress != null) Ring(progress, Modifier.size(52.dp), stroke = 5.dp, color = RepColors.Ground, track = Color(0x33000000))
            else Box(Modifier.size(52.dp).clip(CircleShape).background(RepColors.Ground))
            Icon(Icons.Default.PlayArrow, null, tint = if (progress != null) RepColors.Ground else RepColors.Ember)
        }
    }
}

@Composable
private fun ListRow(lead: @Composable () -> Unit, title: String, sub: String?, trail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(RepColors.Surface2), contentAlignment = Alignment.Center) { lead() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = RepType.BodyStrong, color = RepColors.Ink)
            if (sub != null) Text(sub, style = RepType.Small, color = RepColors.Muted)
        }
        Text(trail, style = if (sub != null) RepType.Number else RepType.Body, color = if (sub != null) RepColors.Ink else RepColors.Muted)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(RepColors.Line))
}

@Composable
private fun RestCard(steps: Long?) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(RepColors.Surface).padding(20.dp)) {
        Text("Rest and grow", style = RepType.Title, color = RepColors.Rest)
        VSpace(6.dp)
        Text("Muscle rebuilds today. Walk 20–30 min, eat to your plan, sleep 8 hours.", style = RepType.Body, color = RepColors.Ink2)
        if (steps != null) {
            VSpace(10.dp)
            Text("${"%,d".format(steps)} steps so far today", style = RepType.BodyStrong, color = RepColors.Ink)
        }
    }
}

@Composable
private fun OfferCard(title: String, body: String, onAccept: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(RepColors.Surface).border(1.dp, RepColors.Ember, RoundedCornerShape(20.dp)).padding(16.dp)) {
        Text(title, style = RepType.Heading, color = RepColors.Ink)
        Text(body, style = RepType.Body, color = RepColors.Ink2)
        VSpace(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("Yes, this week", Modifier.weight(1f), onClick = onAccept)
            OutlineButton("Not now", Modifier.weight(1f), onClick = onDismiss)
        }
    }
}
