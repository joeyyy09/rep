package app.rep.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.rep.R

object RepColors {
    val Ground = Color(0xFF0B0B0C)
    val Surface = Color(0xFF141416)
    val Surface2 = Color(0xFF1A1A1C)
    val Surface3 = Color(0xFF232326)
    val Line = Color(0xFF2A2A2D)
    val Ink = Color(0xFFF5F2EE)
    val Ink2 = Color(0xFFC9C4BE)
    val Muted = Color(0xFF9A958F)
    val Stroke = Color(0xFF6E6A66)
    val Ember = Color(0xFFFF6B2C)
    val EmberSoft = Color(0x29FF6B2C)
    val EmberText = Color(0xFFFFB08A)
    val Calories = Color(0xFFF0A868)
    val Protein = Color(0xFFF2B53A)
    val Push = Color(0xFFFF6B2C)
    val Pull = Color(0xFF5C9DFF)
    val Legs = Color(0xFFF2B53A)
    val Rest = Color(0xFF4CB07A)
    val Danger = Color(0xFFE5484D)

    fun forKind(kind: String): Color = when (kind) {
        "push" -> Push
        "pull" -> Pull
        "legs" -> Legs
        else -> Rest
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int, w: Int) =
    Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Grotesk = FontFamily(
    variable(R.font.space_grotesk, 400),
    variable(R.font.space_grotesk, 500),
    variable(R.font.space_grotesk, 700),
)

val Inter = FontFamily(
    variable(R.font.inter, 400),
    variable(R.font.inter, 500),
    variable(R.font.inter, 600),
    variable(R.font.inter, 700),
)

object RepType {
    val Display = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp)
    val Title = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp)
    val Heading = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 22.sp)
    val Number = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = 20.sp)
    val BigNumber = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 56.sp)
    val Body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp)
    val BodyStrong = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp)
    val Small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val Label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.6.sp)
}

@Composable
fun RepTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = RepColors.Ember,
            onPrimary = RepColors.Ground,
            background = RepColors.Ground,
            onBackground = RepColors.Ink,
            surface = RepColors.Surface,
            onSurface = RepColors.Ink,
            surfaceVariant = RepColors.Surface2,
            onSurfaceVariant = RepColors.Muted,
            outline = RepColors.Stroke,
            error = RepColors.Danger,
        ),
        typography = Typography(
            bodyLarge = RepType.Body,
            bodyMedium = RepType.Body,
            bodySmall = RepType.Small,
            titleLarge = RepType.Title,
            titleMedium = RepType.Heading,
            labelLarge = RepType.BodyStrong,
        ),
        content = content,
    )
}
