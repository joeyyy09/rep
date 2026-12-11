package app.rep.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType

val Pill = RoundedCornerShape(16.dp)
val Card = RoundedCornerShape(20.dp)

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, compact: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 56.dp)
            .clip(Pill)
            .background(if (enabled) RepColors.Ember else RepColors.Surface3)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = if (compact) RepType.BodyStrong else RepType.Heading, color = if (enabled) RepColors.Ground else RepColors.Muted,
            textAlign = TextAlign.Center, maxLines = if (compact) 1 else Int.MAX_VALUE)
    }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 56.dp)
            .clip(Pill)
            .border(1.dp, RepColors.Stroke, Pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = RepType.BodyStrong, color = RepColors.Ink, textAlign = TextAlign.Center)
    }
}

@Composable
fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, size: Dp = 48.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(RepColors.Surface2).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = RepColors.Ink) }
}

@Composable fun BackButton(onClick: () -> Unit) = RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onClick)
@Composable fun CloseButton(onClick: () -> Unit) = RoundIconButton(Icons.Default.Close, "Close", onClick = onClick)

/** Big 56 dp set check: 150 ms fill + light haptic. */
@Composable
fun SetCheck(done: Boolean, label: String, modifier: Modifier = Modifier, size: Dp = 56.dp, onToggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(if (done) RepColors.Ember else Color.Transparent, tween(150), label = "check")
    Box(
        modifier.size(size).clip(Pill).background(bg)
            .border(1.5.dp, if (done) RepColors.Ember else RepColors.Stroke, Pill)
            .clickable(role = Role.Checkbox) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onToggle() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Default.Check, null, tint = if (done) RepColors.Ground else RepColors.Stroke) }
}

/** Round tick used in warm-up / cool-down lists. */
@Composable
fun RoundTick(done: Boolean, color: Color = RepColors.Ember, label: String, onToggle: () -> Unit) {
    Box(
        Modifier.size(48.dp).clickable(role = Role.Checkbox, onClick = onToggle).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(if (done) color else Color.Transparent)
                .border(2.dp, if (done) color else RepColors.Stroke, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (done) Icon(Icons.Default.Check, null, tint = RepColors.Ground, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, height: Dp = 48.dp, onClick: () -> Unit) {
    Box(
        modifier.height(height).clip(Pill)
            .background(if (on) RepColors.EmberSoft else Color.Transparent)
            .border(1.dp, if (on) RepColors.Ember else RepColors.Stroke, Pill)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = RepType.BodyStrong, color = RepColors.Ink) }
}

/** Segmented control (Machine taken | Hurts). */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Pill).background(RepColors.Ground).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            Box(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (i == selected) RepColors.Surface3 else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) { Text(o, style = RepType.BodyStrong, color = if (i == selected) RepColors.Ink else RepColors.Muted) }
        }
    }
}

@Composable
fun Ring(progress: Float, modifier: Modifier, stroke: Dp = 12.dp, color: Color = RepColors.Ember, track: Color = RepColors.Surface3) {
    Canvas(modifier) {
        val s = stroke.toPx()
        val inset = s / 2
        val arcSize = androidx.compose.ui.geometry.Size(size.width - s, size.height - s)
        val tl = androidx.compose.ui.geometry.Offset(inset, inset)
        drawArc(track, 0f, 360f, false, tl, arcSize, style = Stroke(s))
        drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round))
    }
}

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, border: Color? = null, content: @Composable () -> Unit) {
    Box(
        modifier.clip(Card).background(RepColors.Surface)
            .then(if (border != null) Modifier.border(BorderStroke(1.dp, border), Card) else Modifier)
    ) { content() }
}

@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(RepColors.Ground).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = RepType.Small, color = RepColors.Muted)
        Text(value, style = RepType.Number, color = RepColors.Ink, textAlign = TextAlign.Center, maxLines = 1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StepBtn("−", "Less $label", onMinus, size = 48.dp, style = RepType.Heading)
            StepBtn("+", "More $label", onPlus, size = 48.dp, style = RepType.Heading)
        }
    }
}

@Composable
fun StepBtn(text: String, label: String, onClick: () -> Unit, size: Dp = 48.dp, style: TextStyle = RepType.Title) {
    Box(
        Modifier.size(size).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = style, color = RepColors.Ink) }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, style = RepType.Body, color = RepColors.Muted, modifier = modifier.padding(top = 16.dp, bottom = 8.dp))

@Composable
fun BottomBar(content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(RepColors.Ground)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(RepColors.Line))
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable fun VSpace(h: Dp) = Spacer(Modifier.height(h))

fun mmss(sec: Int): String = "%d:%02d".format(sec.coerceAtLeast(0) / 60, sec.coerceAtLeast(0) % 60)

fun restText(sec: Int): String = when {
    sec % 60 == 0 -> "${sec / 60} min"
    sec % 30 == 0 && sec > 60 -> "${sec / 60}½ min"
    sec < 60 -> "$sec s"
    else -> mmss(sec)
}
