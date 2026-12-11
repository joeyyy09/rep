package app.rep.ui.eat

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rep.RepApp
import app.rep.data.Food
import app.rep.data.Meal
import app.rep.data.MealLog
import app.rep.data.MealPlan
import app.rep.data.MealPlanException
import app.rep.data.WaterLog
import app.rep.domain.TimeModel
import app.rep.domain.monday
import app.rep.ui.OutlineButton
import app.rep.ui.PrimaryButton
import app.rep.ui.Ring
import app.rep.ui.RoundTick
import app.rep.ui.SectionLabel
import app.rep.ui.SurfaceCard
import app.rep.ui.VSpace
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private val Protein = RepColors.Legs

data class EatUi(
    val plan: MealPlan?,
    val date: LocalDate,
    val logs: List<MealLog>,
    val water: Int,
    val gymStartMin: Int,
) {
    val meals: List<Meal> get() = plan?.days?.get(date.dayOfWeek.value)?.meals.orEmpty()
    val note: String get() = plan?.days?.get(date.dayOfWeek.value)?.note.orEmpty()
    val kcal: Int get() = logs.sumOf { it.kcal }
    val protein: Double get() = logs.sumOf { it.protein }
    fun eaten(m: Meal) = logs.any { it.planKey == key(m) }
    val extras: List<MealLog> get() = logs.filter { it.planKey == null }
}

fun key(m: Meal) = "${m.slot}|${m.name}"

@OptIn(ExperimentalCoroutinesApi::class)
class EatVM : ViewModel() {
    private val app = RepApp.instance
    private val dao = app.db.meals()
    val date = MutableStateFlow(LocalDate.now())

    val ui = combine(
        app.mealPlan.plan,
        date,
        date.flatMapLatest { dao.day(it.toEpochDay()) },
        date.flatMapLatest { dao.water(it.toEpochDay()) },
        app.prefs.settings,
    ) { plan, d, logs, water, s -> EatUi(plan, d, logs, water ?: 0, s.gymStartMin) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun toggle(m: Meal) = viewModelScope.launch {
        val d = date.value.toEpochDay()
        if (ui.value?.eaten(m) == true) dao.untick(d, key(m))
        else dao.add(MealLog(date = d, planKey = key(m), name = m.name, kcal = m.kcal, protein = m.protein, at = System.currentTimeMillis()))
    }

    fun add(f: Food) = viewModelScope.launch {
        dao.add(MealLog(date = date.value.toEpochDay(), planKey = null, name = f.name, kcal = f.kcal, protein = f.protein, at = System.currentTimeMillis()))
    }

    fun remove(id: Long) = viewModelScope.launch { dao.delete(id) }

    fun water(delta: Int) = viewModelScope.launch {
        val n = ((ui.value?.water ?: 0) + delta).coerceIn(0, 20)
        dao.setWater(WaterLog(date.value.toEpochDay(), n))
    }
}

/** Opens the file picker and loads a meal-plan JSON. A bad file shows why and keeps the old plan. */
@Composable
fun rememberMealPlanImport(): () -> Unit {
    val app = RepApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val name = app.mealPlan.import(uri)
                Toast.makeText(context, "Loaded: $name", Toast.LENGTH_SHORT).show()
            } catch (e: MealPlanException) {
                error = e.message
            } catch (e: Exception) {
                error = "Couldn't read that file: ${e.message}"
            }
        }
    }
    error?.let {
        AlertDialog(
            onDismissRequest = { error = null },
            containerColor = RepColors.Surface2,
            title = { Text("Couldn't load that plan", style = RepType.Heading) },
            text = { Text("$it\n\nYour current plan wasn't changed.", style = RepType.Body) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK", color = RepColors.Ember) } },
        )
    }
    // Downloads and chat apps often label .json as octet-stream or text, so don't filter by type.
    return { launcher.launch(arrayOf("*/*")) }
}

@Composable
fun EatScreen(onRecipe: (String) -> Unit, vm: EatVM = viewModel()) {
    val ui by vm.ui.collectAsState()
    val u = ui ?: return
    val import = rememberMealPlanImport()
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    var shopping by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(24.dp)
        Text(u.date.format(DateTimeFormatter.ofPattern("EEEE · d MMM", Locale.getDefault())), style = RepType.Body, color = RepColors.Muted)
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Eat", style = RepType.Display, color = RepColors.Ink)
            Spacer(Modifier.weight(1f))
            Text("Gym ${TimeModel.endText(u.gymStartMin, 0)}", style = RepType.Small, color = RepColors.Muted, modifier = Modifier.padding(bottom = 8.dp))
        }
        VSpace(12.dp)
        DayStrip(u.date) { vm.date.value = it }
        VSpace(16.dp)

        val plan = u.plan
        if (plan == null) {
            NoPlan(import)
            return@Column
        }

        Totals(u, plan)
        VSpace(12.dp)
        // What an unplanned meal (eating out) must cover: target minus the rest of the day's plan and any extras.
        val planned = u.meals.filterNot { it.logLater }
        val remainingK = (plan.kcalTarget - planned.sumOf { it.kcal } - u.extras.sumOf { it.kcal }).coerceAtLeast(0)
        val remainingP = (plan.proteinTarget - planned.sumOf { it.protein } - u.extras.sumOf { it.protein }).coerceAtLeast(0.0)
        if (u.meals.isEmpty()) Text("No meals planned for this day.", style = RepType.Body, color = RepColors.Muted)
        u.meals.forEach { m ->
            MealCard(m, u.eaten(m), remainingK, remainingP, onToggle = { vm.toggle(m) }, onRecipe = m.recipe?.let { r -> { onRecipe(r) } }, onQuickAdd = { quickAdd = true })
            VSpace(10.dp)
        }
        if (u.extras.isNotEmpty()) {
            SectionLabel("Also eaten")
            u.extras.forEach { l ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name, style = RepType.BodyStrong, color = RepColors.Ink)
                        Text("${l.kcal} kcal · ${fmtG(l.protein)} protein", style = RepType.Small, color = RepColors.Muted)
                    }
                    IconButton(onClick = { vm.remove(l.id) }) { Icon(Icons.Default.Close, "Remove ${l.name}", tint = RepColors.Muted) }
                }
            }
            VSpace(8.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlineButton("+ Quick add", Modifier.weight(1f)) { quickAdd = true }
            Water(u.water, Modifier.weight(1f), onMinus = { vm.water(-1) }, onPlus = { vm.water(1) })
        }
        if (u.note.isNotBlank()) {
            VSpace(16.dp)
            Text(u.note, style = RepType.Body, color = RepColors.Ink2)
        }
        VSpace(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (plan.shopping.isNotEmpty()) OutlineButton("Shopping list", Modifier.weight(1f)) { shopping = true }
            if (plan.recipes.isNotEmpty()) OutlineButton("All recipes", Modifier.weight(1f)) { onRecipe("") }
        }
        VSpace(32.dp)
    }

    if (quickAdd) QuickAddSheet(u.plan?.quickAdd.orEmpty(), onAdd = { vm.add(it); quickAdd = false }, onDismiss = { quickAdd = false })
    if (shopping) u.plan?.let { ShoppingSheet(it, u.date, onDismiss = { shopping = false }) }
}

@Composable
private fun DayStrip(selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val monday = LocalDate.now().monday()
    val today = LocalDate.now()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (0L..6L).map { monday.plusDays(it) }.forEach { d ->
            val on = d == selected
            Column(
                Modifier.clip(RoundedCornerShape(14.dp))
                    .then(if (on) Modifier.background(RepColors.Surface).border(BorderStroke(1.5.dp, RepColors.Stroke), RoundedCornerShape(14.dp)) else Modifier)
                    .clickable(role = Role.Tab) { onPick(d) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = RepType.BodyStrong, color = if (on) RepColors.Ink else RepColors.Ink2)
                Text("${d.dayOfMonth}", style = RepType.Small, color = if (d == today) RepColors.Ember else RepColors.Muted)
            }
        }
    }
}

@Composable
private fun NoPlan(import: () -> Unit) {
    SurfaceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text("Load your meal plan", style = RepType.Heading, color = RepColors.Ink)
            VSpace(6.dp)
            Text(
                "Your plan lives in a meal-plan.json file, so it stays on your phone and out of the app's public code. " +
                    "Save the file to your phone, then pick it here. You can replace it any time in Settings.",
                style = RepType.Body, color = RepColors.Muted,
            )
            VSpace(16.dp)
            PrimaryButton("Choose meal-plan.json", Modifier.fillMaxWidth(), onClick = import)
        }
    }
}

@Composable
private fun Totals(u: EatUi, plan: MealPlan) {
    SurfaceCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Ring(u.kcal / plan.kcalTarget.toFloat(), Modifier.size(104.dp), stroke = 10.dp, color = RepColors.Ember)
                Ring((u.protein / plan.proteinTarget).toFloat(), Modifier.size(72.dp), stroke = 10.dp, color = Protein)
            }
            Spacer(Modifier.width(20.dp))
            Column {
                Legend(RepColors.Ember, "Calories")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("%,d".format(u.kcal), style = RepType.Number, color = RepColors.Ink)
                    Text(" / %,d".format(plan.kcalTarget), style = RepType.Body, color = RepColors.Muted, modifier = Modifier.padding(bottom = 2.dp))
                }
                VSpace(6.dp)
                Legend(Protein, "Protein")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(fmtG(u.protein), style = RepType.Number, color = RepColors.Ink)
                    Text(" / ${plan.proteinTarget} g", style = RepType.Body, color = RepColors.Muted, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = RepType.Small, color = RepColors.Muted)
    }
}

@Composable
private fun MealCard(m: Meal, eaten: Boolean, remainingK: Int, remainingP: Double, onToggle: () -> Unit, onRecipe: (() -> Unit)?, onQuickAdd: () -> Unit) {
    SurfaceCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(vertical = 10.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (m.logLater) Spacer(Modifier.width(48.dp))
            else RoundTick(eaten, label = if (eaten) "Mark ${m.name} not eaten" else "Mark ${m.name} eaten", onToggle = onToggle)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(listOfNotNull(m.slot, m.time.ifBlank { null }, m.tag).joinToString(" · "), style = RepType.Small, color = RepColors.Muted)
                Text(m.name, style = RepType.BodyStrong, color = RepColors.Ink)
                if (m.logLater) {
                    Text(
                        if (remainingK > 0 || remainingP > 0) "Log it with Quick add. With the rest of today's plan, it needs about ${"%,d".format(remainingK)} kcal and ${fmtG(remainingP)} protein."
                        else "Log it with Quick add. The rest of today's plan already covers your targets.",
                        style = RepType.Small, color = RepColors.Muted,
                    )
                } else Text("${m.kcal} kcal · ${fmtG(m.protein)} protein", style = RepType.Small, color = RepColors.Muted)
            }
            when {
                m.logLater -> TextButton(onClick = onQuickAdd) { Text("Log", color = RepColors.Ember, style = RepType.BodyStrong) }
                onRecipe != null -> TextButton(onClick = onRecipe) { Text("Recipe", color = RepColors.Ember, style = RepType.BodyStrong) }
            }
        }
    }
}

@Composable
private fun Water(glasses: Int, modifier: Modifier, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(28.dp)).background(RepColors.Surface).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundBtn("−", "One glass less", onMinus)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$glasses / 8", style = RepType.BodyStrong, color = RepColors.Ink, maxLines = 1)
            Text("glasses", style = RepType.Small, color = RepColors.Muted, maxLines = 1)
        }
        RoundBtn("+", "One more glass", onPlus)
    }
}

@Composable
private fun RoundBtn(text: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = RepType.Heading, color = RepColors.Ink) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAddSheet(presets: List<Food>, onAdd: (Food) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = RepColors.Surface2) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()) {
            Text("Quick add", style = RepType.Heading, color = RepColors.Ink)
            VSpace(8.dp)
            presets.forEach { f ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClickLabel = "Add ${f.name}") { onAdd(f) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(f.name, style = RepType.BodyStrong, color = RepColors.Ink, modifier = Modifier.weight(1f))
                    Text("${f.kcal} kcal · ${fmtG(f.protein)}", style = RepType.Small, color = RepColors.Muted)
                    Spacer(Modifier.width(12.dp))
                    Text("+", style = RepType.Heading, color = RepColors.Ember)
                }
            }
            SectionLabel("Something else")
            OutlinedTextField(name, { name = it }, label = { Text("What (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            VSpace(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(kcal, { kcal = it.filter(Char::isDigit).take(4) }, label = { Text("kcal") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                OutlinedTextField(protein, { protein = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("protein g") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
            VSpace(12.dp)
            val k = kcal.toIntOrNull()
            PrimaryButton("Add", Modifier.fillMaxWidth(), enabled = k != null) {
                onAdd(Food(name.trim().ifBlank { "Custom" }, k ?: 0, protein.toDoubleOrNull() ?: 0.0))
            }
            VSpace(24.dp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShoppingSheet(plan: MealPlan, date: LocalDate, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("eat", Context.MODE_PRIVATE) }
    val weekKey = "shop:${date.monday().toEpochDay()}"
    var ticked by remember { mutableStateOf(prefs.getStringSet(weekKey, emptySet())!!.toSet()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = RepColors.Surface2) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()) {
            Text("Shopping list", style = RepType.Heading, color = RepColors.Ink)
            Text("This week · ${ticked.size} of ${plan.shopping.size} bought", style = RepType.Small, color = RepColors.Muted)
            VSpace(8.dp)
            plan.shopping.forEach { s ->
                val on = s.item in ticked
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundTick(on, label = if (on) "Unmark ${s.item}" else "Mark ${s.item} bought") {
                        ticked = if (on) ticked - s.item else ticked + s.item
                        prefs.edit().putStringSet(weekKey, ticked).apply()
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.item, style = RepType.BodyStrong, color = if (on) RepColors.Muted else RepColors.Ink)
                        if (s.why.isNotBlank()) Text(s.why, style = RepType.Small, color = RepColors.Muted)
                    }
                }
            }
            VSpace(24.dp)
        }
    }
}

fun fmtG(g: Double): String = if (g % 1.0 == 0.0) "${g.roundToInt()} g" else "%.1f g".format(g)
