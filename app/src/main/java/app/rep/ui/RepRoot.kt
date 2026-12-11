package app.rep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.RamenDining
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.rep.RepApp
import app.rep.ui.eat.EatScreen
import app.rep.ui.eat.RecipeListScreen
import app.rep.ui.eat.RecipeScreen
import app.rep.ui.session.SessionScreen
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType

@Composable
fun RepRoot() {
    val app = RepApp.instance
    val settings by app.prefs.settings.collectAsState(null)
    val active by app.db.sessions().observeActive().collectAsState(null)
    val s = settings ?: run { Box(Modifier.fillMaxSize().background(RepColors.Ground)); return }
    val nav = rememberNavController()

    // App killed mid-session: open straight back into it.
    var resumed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(active?.id) {
        val a = active
        if (!resumed && a != null && s.onboarded) { resumed = true; nav.navigate("session/${a.id}") }
    }

    NavHost(nav, startDestination = if (s.onboarded) "main" else "onboarding", modifier = Modifier.fillMaxSize().background(RepColors.Ground)) {
        composable("onboarding") {
            OnboardingScreen { nav.navigate("main") { popUpTo("onboarding") { inclusive = true } } }
        }
        composable("main") {
            Main(
                onSession = { nav.navigate("session/$it") },
                onEditDay = { nav.navigate("planday/$it") },
                onSettings = { nav.navigate("settings") },
                onSummary = { nav.navigate("summary/$it") },
                onRecipe = { nav.navigate(if (it.isEmpty()) "recipes" else "recipe/$it") },
            )
        }
        composable("session/{sid}", listOf(navArgument("sid") { type = NavType.LongType })) { b ->
            val sid = b.arguments!!.getLong("sid")
            SessionScreen(sid, onExit = { nav.popBackStack("main", false) }, onSummary = {
                nav.navigate("summary/$it") { popUpTo("main") }
            })
        }
        composable("summary/{sid}", listOf(navArgument("sid") { type = NavType.LongType })) { b ->
            SummaryScreen(b.arguments!!.getLong("sid")) { nav.popBackStack("main", false) }
        }
        composable("planday/{id}", listOf(navArgument("id") { type = NavType.LongType })) { b ->
            PlanDayScreen(b.arguments!!.getLong("id")) { nav.popBackStack() }
        }
        composable("settings") { SettingsScreen { nav.popBackStack() } }
        composable("recipes") { RecipeListScreen(onRecipe = { nav.navigate("recipe/$it") }, onBack = { nav.popBackStack() }) }
        composable("recipe/{id}") { b -> RecipeScreen(b.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
    }
}

@Composable
private fun Main(onSession: (Long) -> Unit, onEditDay: (Long) -> Unit, onSettings: () -> Unit, onSummary: (Long) -> Unit, onRecipe: (String) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> TodayScreen(onSession, onEditDay, onSummary)
                1 -> EatScreen(onRecipe)
                2 -> Placeholder("Progress", "Bodyweight, strength and history arrive in M3. Every set you log now is already saved for it.")
                else -> PlanScreen(onEditDay, onSettings)
            }
        }
        Divider()
        Row(Modifier.fillMaxWidth().background(RepColors.Ground).navigationBarsPadding().height(72.dp)) {
            Tab(Icons.Default.FitnessCenter, "Train", tab == 0, Modifier.weight(1f)) { tab = 0 }
            Tab(Icons.Default.RamenDining, "Eat", tab == 1, Modifier.weight(1f)) { tab = 1 }
            Tab(Icons.AutoMirrored.Filled.ShowChart, "Progress", tab == 2, Modifier.weight(1f)) { tab = 2 }
            Tab(Icons.Default.CalendarMonth, "Plan", tab == 3, Modifier.weight(1f)) { tab = 3 }
        }
    }
}

@Composable
private fun Tab(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxSize().clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (on) RepColors.Ember else RepColors.Muted, modifier = Modifier.size(24.dp))
        Text(label, style = RepType.Small, color = if (on) RepColors.Ember else RepColors.Muted)
    }
}

@Composable
private fun Placeholder(title: String, body: String) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
        VSpace(24.dp)
        Text(title, style = RepType.Display, color = RepColors.Ink)
        VSpace(8.dp)
        Text(body, style = RepType.Body, color = RepColors.Muted)
    }
}
