package app.rep.ui.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.rep.ui.BackButton
import app.rep.ui.VSpace
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType

@Composable
fun HealthPrivacyScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(RepColors.Ground).verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        VSpace(16.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack); Spacer(Modifier.width(12.dp))
            Text("Health and privacy", style = RepType.Title, color = RepColors.Ink)
        }
        Part("What Rep reads", "Steps: today's count and the last 7 days.\nSleep: last night and the last 7 nights.\nResting heart rate: the latest and the last 7 days.\nHeart rate: average and peak during a finished session.\nBodyweight: the last 30 days, to offer you a newer number than the one in Settings.\n\nEach one is a separate permission. Leave any of them off and the rest still works.")
        Part("What Rep writes", "Nothing, unless you turn on Send finished workouts. Then it adds each finished session as a strength workout with its name, start and end time. No weights, sets or notes.")
        Part("Where it goes", "Nowhere. Rep reads your health data while a screen is open, shows it, and forgets it. It isn't uploaded, logged, shared or used for ads, and Rep has no account or server.\n\nThe one thing Rep can keep is a bodyweight, and only if you tap Use. It is then saved with your other Rep settings, which Android's own phone backup includes if you have it on.")
        Part("Stopping", "Settings → Health → Disconnect removes Rep's access. You can also change it any time in Health Connect. Workouts already sent stay there until you delete them.")
        VSpace(32.dp)
    }
}

@Composable
private fun Part(title: String, body: String) {
    VSpace(24.dp)
    Text(title, style = RepType.Heading, color = RepColors.Ink)
    VSpace(6.dp)
    Text(body, style = RepType.Body, color = RepColors.Ink2)
}
