package app.rep.ui.eat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rep.RepApp
import app.rep.data.Recipe
import app.rep.ui.BackButton
import app.rep.ui.SurfaceCard
import app.rep.ui.VSpace
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType

@Composable
fun RecipeScreen(id: String, onBack: () -> Unit) {
    val plan by RepApp.instance.mealPlan.plan.collectAsState()
    val r = plan?.recipes?.get(id)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(12.dp)
        BackButton(onBack)
        VSpace(12.dp)
        if (r == null) {
            Text("That recipe isn't in your current meal plan.", style = RepType.Body, color = RepColors.Muted)
            return@Column
        }
        if (r.whenText.isNotBlank()) Text(r.whenText, style = RepType.Body, color = RepColors.Muted)
        Text(r.name, style = RepType.Title, color = RepColors.Ink, modifier = Modifier.semantics { heading() })
        VSpace(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("≈ ${r.kcal} kcal")
            Pill("≈ ${fmtG(r.protein)} protein")
            if (r.minutes > 0) Pill("${r.minutes} min")
        }
        if (r.serving.isNotBlank() || r.batch != null) {
            VSpace(12.dp)
            if (r.serving.isNotBlank()) Text("Numbers are per serving: ${r.serving}.", style = RepType.Small, color = RepColors.Muted)
            r.batch?.let { Text("Batch: $it", style = RepType.BodyStrong, color = RepColors.EmberText) }
        }
        VSpace(16.dp)
        SurfaceCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("Ingredients", style = RepType.BodyStrong, color = RepColors.Ink, modifier = Modifier.semantics { heading() })
                VSpace(8.dp)
                r.ingredients.forEach { i ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(i.what, style = RepType.Body, color = RepColors.Ink, modifier = Modifier.weight(1f))
                        if (i.kcal != null) {
                            Spacer(Modifier.width(12.dp))
                            Text("${i.kcal} · ${fmtG(i.protein ?: 0.0)}", style = RepType.Body, color = RepColors.Muted)
                        }
                    }
                }
                VSpace(8.dp)
                Text("Estimates from standard Indian/USDA values, not lab-exact.", style = RepType.Small, color = RepColors.Muted)
            }
        }
        VSpace(20.dp)
        Text("Steps", style = RepType.Heading, color = RepColors.Ink, modifier = Modifier.semantics { heading() })
        VSpace(8.dp)
        r.steps.forEachIndexed { n, s ->
            Row(Modifier.padding(vertical = 6.dp)) {
                Text("${n + 1}", style = RepType.Heading, color = RepColors.Muted, modifier = Modifier.width(32.dp))
                Text(s, style = RepType.Body, color = RepColors.Ink, modifier = Modifier.weight(1f))
            }
        }
        VSpace(32.dp)
    }
}

@Composable
fun RecipeListScreen(onRecipe: (String) -> Unit, onBack: () -> Unit) {
    val plan by RepApp.instance.mealPlan.plan.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(12.dp)
        BackButton(onBack)
        VSpace(12.dp)
        Text("Recipes", style = RepType.Title, color = RepColors.Ink, modifier = Modifier.semantics { heading() })
        VSpace(12.dp)
        plan?.recipes?.values?.forEach { r ->
            RecipeRow(r) { onRecipe(r.id) }
            VSpace(10.dp)
        }
    }
}

@Composable
private fun RecipeRow(r: Recipe, onClick: () -> Unit) {
    SurfaceCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.name, style = RepType.BodyStrong, color = RepColors.Ink)
                Text(r.whenText, style = RepType.Small, color = RepColors.Muted)
            }
            Text("${r.minutes} min", style = RepType.Small, color = RepColors.Muted)
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text, style = RepType.Body, color = RepColors.Ink,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(RepColors.Surface).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
