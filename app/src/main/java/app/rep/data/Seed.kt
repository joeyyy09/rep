package app.rep.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Seed data. Exercise text (setup, steps, feel, breathing, mistakes, video) comes from
 * data/exercises.json (bundled as an asset); the program comes from PLAN.md.
 */
object Seed {
    /** Worked one side at a time: the time model doubles their sets and reps read "per side". */
    val UNILATERAL = setOf("cablelat", "cablefly", "highrow")

    /** Things the JSON doesn't carry: short name, swap muscle group, muscles line. */
    private data class Meta(val short: String, val muscle: String, val muscles: String)

    private val meta = mapOf(
        "chestpress" to Meta("Chest press", "chest", "Chest, front shoulders, triceps"),
        "inclinepress" to Meta("Incline press", "chest", "Upper chest, front shoulders"),
        "pecdeck" to Meta("Pec deck", "chest", "Chest"),
        "cablefly" to Meta("Cable fly", "chest", "Chest, front shoulders"),
        "dipmachine" to Meta("Dip machine", "triceps", "Triceps, lower chest"),
        "shoulderpress" to Meta("Shoulder press", "shoulders", "Front shoulders, triceps"),
        "cablelat" to Meta("Lateral raise", "sidedelt", "Side shoulders"),
        "latraisem" to Meta("Lateral raise machine", "sidedelt", "Side shoulders"),
        "pushdown" to Meta("Rope pushdown", "triceps", "Triceps"),
        "ohext" to Meta("Overhead extension", "triceps", "Triceps (long head)"),
        "pulldown" to Meta("Lat pulldown", "lats", "Lats, biceps"),
        "cgpulldown" to Meta("Close-grip pulldown", "lats", "Lats, biceps"),
        "straightarm" to Meta("Straight-arm pulldown", "lats", "Lats"),
        "cablerow" to Meta("Cable row", "midback", "Mid back, lats, biceps"),
        "machinerow" to Meta("Chest-supported row", "midback", "Mid back, lats, rear shoulders"),
        "highrow" to Meta("High row", "midback", "Upper back, lats"),
        "facepull" to Meta("Face pull", "reardelt", "Rear shoulders, upper back"),
        "revpec" to Meta("Reverse pec deck", "reardelt", "Rear shoulders, upper back"),
        "preacher" to Meta("Preacher curl", "biceps", "Biceps"),
        "ropehammer" to Meta("Hammer curl", "biceps", "Biceps, forearms"),
        "cablecurl" to Meta("Cable curl", "biceps", "Biceps"),
        "legpress" to Meta("Leg press", "quads", "Quads, glutes"),
        "hacksquat" to Meta("Hack squat", "quads", "Quads, glutes"),
        "legext" to Meta("Leg extension", "quadiso", "Quads"),
        "legcurl" to Meta("Lying leg curl", "hams", "Hamstrings"),
        "seatcurl" to Meta("Seated leg curl", "hams", "Hamstrings"),
        "calf" to Meta("Standing calf", "calves", "Calves"),
        "seatcalf" to Meta("Seated calf", "calves", "Calves (soleus)"),
        "captain" to Meta("Knee raise", "core", "Abs, hip flexors"),
        "cablecrunch" to Meta("Cable crunch", "core", "Abs"),
        "backext" to Meta("Back extension", "lowerback", "Lower back, glutes, hamstrings"),
    )

    /** Same-muscle alternatives, best first. Groups that are too small borrow a close neighbour. */
    private val swapGroups = mapOf(
        "chest" to listOf("chestpress", "inclinepress", "pecdeck", "cablefly", "dipmachine"),
        "shoulders" to listOf("shoulderpress", "inclinepress", "latraisem", "cablelat"),
        "sidedelt" to listOf("cablelat", "latraisem", "shoulderpress"),
        "triceps" to listOf("pushdown", "ohext", "dipmachine"),
        "lats" to listOf("pulldown", "cgpulldown", "straightarm", "highrow"),
        "midback" to listOf("cablerow", "machinerow", "highrow", "cgpulldown"),
        "reardelt" to listOf("facepull", "revpec", "highrow"),
        "biceps" to listOf("preacher", "cablecurl", "ropehammer"),
        "quads" to listOf("legpress", "hacksquat", "legext"),
        "quadiso" to listOf("legext", "legpress", "hacksquat"),
        "hams" to listOf("legcurl", "seatcurl", "backext"),
        "calves" to listOf("calf", "seatcalf", "legpress"),
        "core" to listOf("captain", "cablecrunch", "backext"),
        "lowerback" to listOf("backext", "seatcurl", "legcurl"),
    )

    fun exercises(json: String): List<Exercise> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            val m = meta[id] ?: Meta(o.getString("name"), "other", "")
            val equip = o.getString("equipment")
            val loadType = when (equip) {
                "plates" -> LoadType.PLATES
                "bw" -> LoadType.BODYWEIGHT
                else -> LoadType.STACK
            }
            Exercise(
                id = id,
                name = o.getString("name"),
                shortName = m.short,
                muscle = m.muscle,
                muscles = m.muscles,
                equipment = when (equip) { "bw" -> "bodyweight"; else -> equip },
                loadType = loadType,
                step = o.getDouble("increment"),
                perSide = o.getBoolean("perSide"),
                unilateral = id in UNILATERAL,
                startKg = o.getDouble("startKg"),
                videoId = o.getString("youtubeId"),
                setup = o.getString("setup"),
                steps = o.getJSONArray("steps").strings().joinToString("\n"),
                mistakes = o.getJSONArray("mistakes").strings().joinToString("\n"),
                feel = o.optString("feelIt"),
                breathing = o.optString("breathing"),
                swaps = (swapGroups[m.muscle] ?: emptyList()).filter { it != id }.joinToString(","),
            )
        }
    }

    val days = listOf(
        PlanDay(1, 1, "Push A", "push", "Chest, shoulders, triceps", 0),
        PlanDay(2, 2, "Pull A", "pull", "Back, biceps", 1),
        PlanDay(3, 3, "Legs A", "legs", "Quads, hamstrings, calves", 2),
        PlanDay(4, 4, "Push B", "push", "Upper chest, shoulders, triceps", 3),
        PlanDay(5, 5, "Pull B", "pull", "Back thickness, rear delts, biceps", 4),
        PlanDay(6, 6, "Legs B", "legs", "Quads, hamstrings, glutes, core", 5),
        PlanDay(7, 7, "Rest day", "rest", "Walk, eat, sleep", 6),
    )

    // exerciseId, full sets, repLo, repHi, rest seconds
    private val program: Map<Long, List<List<Any>>> = mapOf(
        1L to listOf(
            listOf("chestpress", 4, 8, 10, 120), listOf("shoulderpress", 3, 8, 10, 120), listOf("pecdeck", 3, 12, 15, 60),
            listOf("cablelat", 3, 12, 15, 60), listOf("pushdown", 3, 10, 12, 60), listOf("ohext", 2, 12, 15, 60),
        ),
        2L to listOf(
            listOf("pulldown", 4, 8, 10, 120), listOf("cablerow", 3, 10, 12, 90), listOf("straightarm", 2, 12, 15, 60),
            listOf("facepull", 3, 12, 15, 60), listOf("preacher", 3, 10, 12, 60), listOf("ropehammer", 2, 10, 12, 60),
        ),
        3L to listOf(
            listOf("legpress", 4, 10, 12, 120), listOf("legext", 3, 12, 15, 60), listOf("legcurl", 3, 10, 12, 60),
            listOf("calf", 4, 10, 15, 60), listOf("captain", 3, 10, 15, 60),
        ),
        4L to listOf(
            listOf("inclinepress", 4, 8, 10, 120), listOf("latraisem", 3, 12, 15, 60), listOf("cablefly", 3, 12, 15, 60),
            listOf("shoulderpress", 3, 8, 10, 120), listOf("dipmachine", 3, 8, 12, 90),
        ),
        5L to listOf(
            listOf("cgpulldown", 4, 8, 10, 120), listOf("machinerow", 4, 8, 12, 120), listOf("highrow", 3, 10, 12, 60),
            listOf("revpec", 3, 12, 15, 60), listOf("cablecurl", 3, 10, 12, 60),
        ),
        6L to listOf(
            listOf("hacksquat", 3, 8, 10, 120), listOf("seatcurl", 3, 10, 12, 60), listOf("legext", 3, 12, 15, 60),
            listOf("backext", 3, 10, 12, 60), listOf("seatcalf", 4, 12, 15, 60), listOf("cablecrunch", 3, 12, 15, 60),
        ),
    )

    val items: List<PlanItem> = program.flatMap { (day, list) ->
        list.mapIndexed { i, r ->
            PlanItem(
                planDayId = day, exerciseId = r[0] as String, ord = i,
                sets = r[1] as Int, repLo = r[2] as Int, repHi = r[3] as Int, restSec = r[4] as Int,
            )
        }
    }

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
}

/** Warm-up and cool-down routines by day kind, from data/warmup-cooldown.json. */
data class Move(val name: String, val amount: String, val how: String) {
    /** Seconds for a timed move ("5 min", "30 s each side", "45 s"); 0 if it's counted in reps. */
    val seconds: Int get() {
        Regex("""(\d+)\s*min""").find(amount)?.let { return it.groupValues[1].toInt() * 60 }
        if (Regex("""^\d+\s*s\b""").containsMatchIn(amount)) return Regex("""\d+""").find(amount)!!.value.toInt()
        return 0
    }
    val perSide: Boolean get() = amount.contains("each side") || amount.contains("each leg")
}

data class Routines(val warmup: Map<String, List<Move>>, val cooldown: Map<String, List<Move>>) {
    companion object {
        fun parse(json: String): Routines {
            val o = JSONObject(json)
            fun group(key: String): Map<String, List<Move>> {
                val g = o.getJSONObject(key)
                return g.keys().asSequence().associateWith { kind ->
                    val a = g.getJSONArray(kind)
                    (0 until a.length()).map { i ->
                        val m = a.getJSONObject(i)
                        Move(m.getString("name"), m.getString("amount"), m.getString("how"))
                    }
                }
            }
            return Routines(group("warmup"), group("cooldown"))
        }
    }
}
