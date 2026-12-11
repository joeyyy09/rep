package app.rep.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A personal meal plan, loaded from a JSON file the user picks (Settings → Meal plan).
 * It never ships in the APK or the repo: see README → "Your meal plan".
 */
data class MealPlan(
    val name: String,
    val kcalTarget: Int,
    val proteinTarget: Int,
    val days: Map<Int, PlanDayMeals>, // 1 = Monday … 7 = Sunday
    val recipes: Map<String, Recipe>,
    val quickAdd: List<Food>,
    val shopping: List<ShopItem>,
)

data class PlanDayMeals(val weekday: Int, val note: String, val meals: List<Meal>)

data class Meal(
    val slot: String,
    val time: String,
    val name: String,
    val kcal: Int,
    val protein: Double,
    val tag: String?,
    val recipe: String?,
    /** Eaten out or unknown: counts nothing until logged with Quick add. */
    val logLater: Boolean,
)

data class Recipe(
    val id: String,
    val name: String,
    val whenText: String,
    val serving: String,
    val kcal: Int,
    val protein: Double,
    val minutes: Int,
    val batch: String?,
    val ingredients: List<Ingredient>,
    val steps: List<String>,
)

data class Ingredient(val what: String, val kcal: Int?, val protein: Double?)
data class Food(val name: String, val kcal: Int, val protein: Double)
data class ShopItem(val item: String, val why: String)

class MealPlanException(message: String) : Exception(message)

object MealPlanParser {
    fun parse(text: String): MealPlan {
        val o = try { JSONObject(text) } catch (e: Exception) { throw MealPlanException("That file isn't JSON.") }
        if (o.optString("format") != "rep-meal-plan") throw MealPlanException("That JSON isn't a Rep meal plan (\"format\": \"rep-meal-plan\" is missing).")
        val targets = o.optJSONObject("targets")
        val days = o.req("days").objects().map { d ->
            val wd = d.getInt("weekday")
            if (wd !in 1..7) throw MealPlanException("Day $wd: weekday must be 1 (Mon) to 7 (Sun).")
            PlanDayMeals(wd, d.optString("note"), d.req("meals").objects().map { m ->
                Meal(
                    slot = m.getString("slot"), time = m.optString("time"), name = m.getString("name"),
                    kcal = m.optInt("kcal"), protein = m.optDouble("protein", 0.0),
                    tag = m.optStringOrNull("tag"), recipe = m.optStringOrNull("recipe"),
                    logLater = m.optBoolean("logLater"),
                )
            })
        }.associateBy { it.weekday }
        val recipes = (o.optJSONArray("recipes") ?: JSONArray()).objects().map { r ->
            Recipe(
                id = r.getString("id"), name = r.getString("name"), whenText = r.optString("when"),
                serving = r.optString("serving"), kcal = r.optInt("kcal"), protein = r.optDouble("protein", 0.0),
                minutes = r.optInt("minutes"), batch = r.optStringOrNull("batch"),
                ingredients = (r.optJSONArray("ingredients") ?: JSONArray()).objects().map {
                    Ingredient(it.getString("what"), if (it.has("kcal")) it.getInt("kcal") else null,
                        if (it.has("protein")) it.getDouble("protein") else null)
                },
                steps = (r.optJSONArray("steps") ?: JSONArray()).strings(),
            )
        }.associateBy { it.id }
        days.values.flatMap { it.meals }.mapNotNull { it.recipe }.firstOrNull { it !in recipes }?.let {
            throw MealPlanException("A meal points to recipe \"$it\", which isn't in \"recipes\".")
        }
        return MealPlan(
            name = o.optString("name", "Meal plan"),
            kcalTarget = targets?.optInt("kcal", 2800) ?: 2800,
            proteinTarget = targets?.optInt("protein", 120) ?: 120,
            days = days,
            recipes = recipes,
            quickAdd = (o.optJSONArray("quickAdd") ?: JSONArray()).objects().map { Food(it.getString("name"), it.getInt("kcal"), it.optDouble("protein", 0.0)) },
            shopping = (o.optJSONArray("shopping") ?: JSONArray()).objects().map { ShopItem(it.getString("item"), it.optString("why")) },
        )
    }

    private fun JSONObject.req(key: String): JSONArray =
        optJSONArray(key) ?: throw MealPlanException("The plan has no \"$key\" list.")
    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) getString(key).takeIf { it.isNotBlank() } else null
    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
}

/** Keeps the imported plan in app-private storage. */
class MealPlanStore(private val context: Context) {
    private val file get() = File(context.filesDir, "meal-plan.json")
    private val _plan = MutableStateFlow(load())
    val plan: StateFlow<MealPlan?> = _plan

    private fun load(): MealPlan? = try {
        file.takeIf { it.exists() }?.readText()?.let(MealPlanParser::parse)
    } catch (e: Exception) { null }

    /** Validates first; a bad file never replaces a good plan. Returns the plan's name. */
    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: throw MealPlanException("Couldn't open that file.")
        val plan = MealPlanParser.parse(text)
        val tmp = File(context.filesDir, "meal-plan.json.tmp")
        tmp.writeText(text)
        tmp.renameTo(file)
        _plan.value = plan
        plan.name
    }

    fun remove() {
        file.delete()
        _plan.value = null
    }
}
