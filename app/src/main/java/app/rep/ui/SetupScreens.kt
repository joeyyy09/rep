package app.rep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.rep.RepApp
import app.rep.ui.eat.rememberMealPlanImport
import app.rep.ui.health.HealthSettings
import app.rep.ui.health.WeightOffer
import app.rep.data.Settings
import app.rep.domain.DayNames
import app.rep.domain.fmtKg
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.launch

@Composable
private fun DayChips(days: Set<Int>, onFlip: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (1..7).forEach { d ->
            val on = d in days
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (on) RepColors.EmberSoft else Color.Transparent)
                    .border(1.5.dp, if (on) RepColors.Ember else RepColors.Stroke, CircleShape)
                    .clickable(role = Role.Checkbox) { onFlip(d) },
                contentAlignment = Alignment.Center,
            ) { Text(DayNames.letters[d - 1], style = RepType.BodyStrong, color = if (on) RepColors.Ink else RepColors.Muted) }
        }
    }
}

@Composable
private fun PermRows(perms: List<Perm>) {
    perms.forEach { p ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (p.ok) RepColors.Rest else RepColors.Danger))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = RepType.BodyStrong, color = RepColors.Ink)
                Text(p.why, style = RepType.Small, color = RepColors.Muted)
            }
            if (p.ok) Text("On", style = RepType.BodyStrong, color = RepColors.Rest)
            else Box(Modifier.heightIn(min = 48.dp).clip(Pill).background(RepColors.Ember).clickable(onClick = p.fix).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text("Fix", style = RepType.BodyStrong, color = RepColors.Ground)
            }
        }
    }
}

@Composable
internal fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RepColors.Surface).padding(horizontal = 16.dp, vertical = 8.dp), content = content)
}

@Composable
internal fun SettingRow(name: String, sub: String, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = RepType.BodyStrong, color = RepColors.Ink)
            if (sub.isNotEmpty()) Text(sub, style = RepType.Small, color = RepColors.Muted)
        }
        trailing()
    }
}

@Composable
internal fun Toggle(on: Boolean, onFlip: () -> Unit) {
    Box(
        Modifier.width(52.dp).height(32.dp).clip(Pill).background(if (on) RepColors.Ember else Color.Transparent)
            .border(1.5.dp, if (on) RepColors.Ember else RepColors.Stroke, Pill).clickable(role = Role.Switch, onClick = onFlip).padding(4.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) RepColors.Ground else RepColors.Muted)) }
}

private fun timeText(min: Int) = app.rep.domain.TimeModel.endText(min, 0)

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val app = RepApp.instance
    val scope = rememberCoroutineScope()
    val s by app.prefs.settings.collectAsState(null)
    val perms = rememberPerms()
    val st = s ?: return
    fun upd(f: (Settings) -> Settings) = scope.launch { app.prefs.update(f) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(16.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack); Spacer(Modifier.width(12.dp))
            Text("Settings", style = RepType.Title, color = RepColors.Ink)
        }
        Group("Permissions · checked every time Rep opens") { PermRows(perms) }
        Group("Training") {
            SettingRow("Gym starts", "Session end estimates follow it") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBtn("−", "30 minutes earlier", { upd { it.copy(gymStartMin = (it.gymStartMin - 30).mod(1440)) } }, style = RepType.Heading)
                    Text(timeText(st.gymStartMin), style = RepType.Number, color = RepColors.Ink)
                    StepBtn("+", "30 minutes later", { upd { it.copy(gymStartMin = (it.gymStartMin + 30).mod(1440)) } }, style = RepType.Heading)
                }
            }
            DayChips(st.trainingDays) { d -> upd { it.copy(trainingDays = if (d in it.trainingDays) it.trainingDays - d else it.trainingDays + d) } }
            VSpace(8.dp)
            SettingRow("Rest-end alert", "Sound plays only with headphones connected") {}
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Vibrate", "Vibrate + sound").forEachIndexed { i, l -> Chip(l, st.alertMode == i, Modifier.weight(1f)) { upd { it.copy(alertMode = i) } } }
            }
            VSpace(8.dp)
            SettingRow("Videos on mobile data", if (st.videoOnData) "On" else "Off: own clips and setup steps only") {
                Toggle(st.videoOnData) { upd { it.copy(videoOnData = !it.videoOnData) } }
            }
        }
        Group("Machines") {
            SettingRow("Smallest plate", "Plate-loaded machines") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1.25, 2.5, 5.0).forEach { p -> Chip(fmtKg(p), st.smallestPlate == p) { upd { it.copy(smallestPlate = p) } } }
                }
            }
            SettingRow("Sled weight", "On the machine's sticker; 0 if unsure") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBtn("−", "Lighter sled", { upd { it.copy(sledKg = (it.sledKg - 5).coerceAtLeast(0.0)) } }, style = RepType.Heading)
                    Text("${fmtKg(st.sledKg)} kg", style = RepType.Number, color = RepColors.Ink)
                    StepBtn("+", "Heavier sled", { upd { it.copy(sledKg = it.sledKg + 5) } }, style = RepType.Heading)
                }
            }
            SettingRow("Own a 1.25–2.5 kg add-on weight", "Small steps add it instead of widening the rep range") {
                Toggle(st.hasAddon) { upd { it.copy(hasAddon = !it.hasAddon) } }
            }
            SettingRow("Increments", "Stacks and cables 2.5 kg · plates 5 kg/side · from the exercise library") {}
        }
        Group("Body") {
            SettingRow("Bodyweight", "") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBtn("−", "Bodyweight down half a kilogram", { upd { it.copy(bodyweight = it.bodyweight - 0.5) } }, style = RepType.Heading)
                    Text("${fmtKg(st.bodyweight)} kg", style = RepType.Number, color = RepColors.Ink)
                    StepBtn("+", "Bodyweight up half a kilogram", { upd { it.copy(bodyweight = it.bodyweight + 0.5) } }, style = RepType.Heading)
                }
            }
            val latestWeight by app.health.latestWeight.collectAsState()
            WeightOffer(st, latestWeight) { scope.launch { app.health.useWeight(it) } }
            SettingRow("Goal weight", "The dashed line on Progress") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBtn("−", "Goal down", { upd { it.copy(goal = it.goal - 1) } }, style = RepType.Heading)
                    Text("${fmtKg(st.goal)} kg", style = RepType.Number, color = RepColors.Ink)
                    StepBtn("+", "Goal up", { upd { it.copy(goal = it.goal + 1) } }, style = RepType.Heading)
                }
            }
            val plan by app.mealPlan.plan.collectAsState()
            val importPlan = rememberMealPlanImport()
            SettingRow("Meal plan", plan?.let { "${it.name} · ${"%,d".format(it.kcalTarget)} kcal · ${it.proteinTarget} g protein a day" } ?: "None loaded: pick your meal-plan.json") {
                androidx.compose.material3.TextButton(onClick = importPlan) {
                    Text(if (plan == null) "Load" else "Replace", color = RepColors.Ember, style = RepType.BodyStrong)
                }
            }
        }
        HealthSettings()
        Group("Backup") {
            SettingRow("Weekly backup", "Sunday JSON export to a folder you pick · coming in M4") {}
        }
        VSpace(32.dp)
    }
}

/** First launch: slot · machine checklist · plates · you · permissions. One scroll. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val app = RepApp.instance
    val scope = rememberCoroutineScope()
    val exercises by app.db.exercises().all().collectAsState(emptyList())
    val s by app.prefs.settings.collectAsState(null)
    val perms = rememberPerms()
    var missing by remember { mutableStateOf(setOf<String>()) }
    val st = s ?: return
    fun upd(f: (Settings) -> Settings) = scope.launch { app.prefs.update(f) }
    val groups = listOf(
        "Chest" to listOf("chest"), "Shoulders" to listOf("shoulders", "sidedelt", "reardelt"), "Arms" to listOf("triceps", "biceps"),
        "Back" to listOf("lats", "midback"), "Legs" to listOf("quads", "quadiso", "hams", "calves"), "Core" to listOf("core", "lowerback"),
    )

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            VSpace(24.dp)
            Text("First launch · 5 short steps", style = RepType.Body, color = RepColors.Muted)
            Text("Set up Rep", style = RepType.Display, color = RepColors.Ink)

            Step("STEP 1 · YOUR SLOT", "When do you train?")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RepColors.Surface).border(1.dp, RepColors.Ember, RoundedCornerShape(18.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Night ${timeText(st.gymStartMin)}", style = RepType.Heading, color = RepColors.Ink)
                    Text("End times are worked out from this.", style = RepType.Small, color = RepColors.Muted)
                }
                StepBtn("−", "Earlier", { upd { it.copy(gymStartMin = (it.gymStartMin - 30).mod(1440)) } }, style = RepType.Heading)
                StepBtn("+", "Later", { upd { it.copy(gymStartMin = (it.gymStartMin + 30).mod(1440)) } }, style = RepType.Heading)
            }
            VSpace(12.dp)
            DayChips(st.trainingDays) { d -> upd { it.copy(trainingDays = if (d in it.trainingDays) it.trainingDays - d else it.trainingDays + d) } }
            Text("Mon–Sat training, Sunday rest. Tap a day to change; also in Settings.", style = RepType.Small, color = RepColors.Muted, modifier = Modifier.padding(top = 8.dp))

            Step("STEP 2 · YOUR GYM", "Which machines does it have?")
            Text("Untick anything missing. Rep swaps it for one that works the same muscle.", style = RepType.Body, color = RepColors.Muted)
            val byId = exercises.associateBy { it.id }
            groups.forEach { (g, muscles) ->
                Text(g, style = RepType.Label, color = RepColors.Muted, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                exercises.filter { it.muscle in muscles }.forEach { e ->
                    val on = e.id !in missing
                    val alt = e.swaps.split(",").firstOrNull { it.isNotBlank() && it !in missing }?.let { byId[it]?.shortName }
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { missing = if (on) missing + e.id else missing - e.id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(if (on) RepColors.Ember else Color.Transparent)
                            .border(2.dp, if (on) RepColors.Ember else RepColors.Stroke, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            if (on) Icon(Icons.Default.Check, null, tint = RepColors.Ground, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(e.name, style = RepType.BodyStrong, color = RepColors.Ink)
                            Text(if (on) e.muscles else "Missing: plan uses ${alt ?: "nothing yet"} instead", style = RepType.Small, color = if (on) RepColors.Muted else RepColors.EmberText)
                        }
                    }
                }
            }

            Step("STEP 3 · WEIGHT STACKS", "Plate-loaded machines")
            Text("Stacks and cables count in kg with 2.5 kg steps. Leg press, hack squat and high row are per side.", style = RepType.Body, color = RepColors.Muted)
            VSpace(10.dp)
            Text("Smallest plate at your gym", style = RepType.BodyStrong, color = RepColors.Ink)
            VSpace(6.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.25, 2.5, 5.0).forEach { p -> Chip("${fmtKg(p)} kg", st.smallestPlate == p, Modifier.weight(1f)) { upd { it.copy(smallestPlate = p) } } }
            }
            VSpace(10.dp)
            SettingRow("Sled weight", "On the machine's sticker; 0 if unsure") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBtn("−", "Lighter sled", { upd { it.copy(sledKg = (it.sledKg - 5).coerceAtLeast(0.0)) } }, style = RepType.Heading)
                    Text("${fmtKg(st.sledKg)} kg", style = RepType.Number, color = RepColors.Ink)
                    StepBtn("+", "Heavier sled", { upd { it.copy(sledKg = it.sledKg + 5) } }, style = RepType.Heading)
                }
            }

            Step("STEP 4 · YOU", "Where you are and where you're going")
            SettingRow("Bodyweight now", "") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBtn("−", "Bodyweight down 1 kilogram", { upd { it.copy(bodyweight = it.bodyweight - 1) } }, style = RepType.Heading)
                    Text("${fmtKg(st.bodyweight)} kg", style = RepType.Number, color = RepColors.Ink)
                    StepBtn("+", "Bodyweight up 1 kilogram", { upd { it.copy(bodyweight = it.bodyweight + 1) } }, style = RepType.Heading)
                }
            }
            SettingRow("Goal weight", "") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBtn("−", "Goal down 1 kilogram", { upd { it.copy(goal = it.goal - 1) } }, style = RepType.Heading)
                    Text("${fmtKg(st.goal)} kg", style = RepType.Number, color = RepColors.Ink)
                    StepBtn("+", "Goal up 1 kilogram", { upd { it.copy(goal = it.goal + 1) } }, style = RepType.Heading)
                }
            }
            Text("Own a 1.25–2.5 kg add-on weight?", style = RepType.BodyStrong, color = RepColors.Ink, modifier = Modifier.padding(top = 8.dp))
            VSpace(6.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Yes", st.hasAddon, Modifier.weight(1f)) { upd { it.copy(hasAddon = true) } }
                Chip("No", !st.hasAddon, Modifier.weight(1f)) { upd { it.copy(hasAddon = false) } }
            }
            Text("With one, small steps add it instead of widening the rep range.", style = RepType.Small, color = RepColors.Muted, modifier = Modifier.padding(top = 6.dp))

            Step("STEP 5 · PERMISSIONS", "So the rest timer works")
            PermRows(perms)
            VSpace(24.dp)
        }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            PrimaryButton("Finish setup", Modifier.fillMaxWidth()) {
                scope.launch {
                    app.repo.applyAvailability(missing)
                    app.prefs.update { it.copy(onboarded = true) }
                    onDone()
                }
            }
        }
    }
}

@Composable
private fun Step(kicker: String, title: String) {
    VSpace(28.dp)
    Text(kicker, style = RepType.Label, color = RepColors.Ember)
    Text(title, style = RepType.Title, color = RepColors.Ink)
    VSpace(10.dp)
}
