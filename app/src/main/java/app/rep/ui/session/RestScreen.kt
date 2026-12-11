package app.rep.ui.session

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rep.session.RestState
import app.rep.ui.OutlineButton
import app.rep.ui.Pill
import app.rep.ui.PrimaryButton
import app.rep.ui.Ring
import app.rep.ui.RoundIconButton
import app.rep.ui.VSpace
import app.rep.ui.mmss
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.delay

@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    return now
}

@Composable
fun RestScreen(r: RestState, onCollapse: () -> Unit, onAdjust: (Int) -> Unit, onSkip: () -> Unit) {
    val now = rememberNow()
    val left = r.leftSec(now)
    Column(
        Modifier.fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF2A1810), RepColors.Ground), radius = 900f))
            .background(RepColors.Ground.copy(alpha = 0.0f))
            .clickable(enabled = false) {}
            .statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Default.KeyboardArrowDown, "Back to sets", onClick = onCollapse)
            Text(r.title, style = RepType.Body, color = RepColors.Muted, modifier = Modifier.weight(1f).padding(start = 16.dp))
        }
        Spacer(Modifier.weight(1f))
        Text("Rest", style = RepType.Heading, color = RepColors.Muted)
        VSpace(16.dp)
        Box(Modifier.size(260.dp).semantics { contentDescription = "Rest, ${left / 60} minutes ${left % 60} seconds left" }, contentAlignment = Alignment.Center) {
            Ring(left / r.totalSec.coerceAtLeast(1).toFloat(), Modifier.fillMaxSize(), stroke = 12.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(mmss(left), style = RepType.BigNumber.copy(fontSize = 64.sp), color = RepColors.Ink)
                Text("of ${mmss(r.totalSec)}", style = RepType.Body, color = RepColors.Muted)
            }
        }
        VSpace(24.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlineButton("−15 s", Modifier.width(88.dp)) { onAdjust(-15) }
            OutlineButton("+15 s", Modifier.width(88.dp)) { onAdjust(15) }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(RepColors.Surface).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Next up · ${r.next}", style = RepType.Small, color = RepColors.Muted)
                Text(r.nextDetail, style = RepType.Title, color = RepColors.Ink)
            }
            if (r.setup.isNotBlank()) Text(r.setup, style = RepType.Body, color = RepColors.Muted, textAlign = TextAlign.End, modifier = Modifier.width(120.dp))
        }
        VSpace(12.dp)
        PrimaryButton("Skip rest, start ${r.next}", Modifier.fillMaxWidth(), onClick = onSkip)
        VSpace(8.dp)
        Text("Also on your lock screen. Buzzes twice at 0:00.", style = RepType.Small, color = RepColors.Muted)
    }
}

/** Collapsed rest: a pill at the bottom while he looks at the sets. */
@Composable
fun RestPill(r: RestState, onOpen: () -> Unit) {
    val now = rememberNow()
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 88.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.height(48.dp).clip(Pill).background(RepColors.Surface3).clickable(onClick = onOpen).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Rest ${mmss(r.leftSec(now))}", style = RepType.Heading, color = RepColors.Ember)
            Text("  · next ${r.next}", style = RepType.Body, color = RepColors.Ink2)
        }
    }
}
