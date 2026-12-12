package ro.festmesh.app.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ro.festmesh.app.R

internal object FestMeshDesign {
    val background = Color(0xFF050505)
    val backdrop = Color(0xFF0A0A0A)
    val surface = Color(0xFF141414)
    val green = Color(0xFF00FF00)
    val pink = Color(0xFFFF0080)
    val text = Color(0xFFFFFFFF)
    val secondaryText = Color(0xFFB3B3B3)
    val muted = Color(0xFF737373)
    val border = Color(0xFF262626)

    val space4 = 4.dp
    val space8 = 8.dp
    val space12 = 12.dp
    val space16 = 16.dp
    val space24 = 24.dp
    val space32 = 32.dp
    val avatarSize = 44.dp
    val touchTarget = 48.dp
    val borderWidth = 1.dp
    val cardShape = RoundedCornerShape(16.dp)
    val pillShape = CircleShape

    const val greenGlow = 0.13f
    const val pinkGlow = 0.09f
    const val greenTrace = 0.22f
    const val pinkTrace = 0.18f
    const val accentTint = 0.08f
    const val accentBorder = 0.32f
}

private val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_extrabold, weight = FontWeight.ExtraBold),
)

private val Inter = FontFamily(
    Font(R.font.inter_regular, weight = FontWeight.Normal),
    Font(R.font.inter_medium, weight = FontWeight.Medium),
    Font(R.font.inter_semibold, weight = FontWeight.SemiBold),
    Font(R.font.inter_bold, weight = FontWeight.Bold),
)

private val InterText = TextStyle(fontFamily = Inter)
private val DefaultTypography = Typography()
private val Heading = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.ExtraBold)

private val FestMeshTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.merge(Heading),
    displayMedium = DefaultTypography.displayMedium.merge(Heading),
    displaySmall = Heading.copy(
        fontSize = 64.sp,
        lineHeight = 62.sp,
        letterSpacing = 0.4.sp,
    ),
    headlineLarge = DefaultTypography.headlineLarge.merge(InterText),
    headlineMedium = DefaultTypography.headlineMedium.merge(InterText),
    headlineSmall = InterText.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = DefaultTypography.titleLarge.merge(InterText),
    titleMedium = InterText.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
    titleSmall = DefaultTypography.titleSmall.merge(InterText),
    bodyLarge = InterText.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = InterText.copy(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = DefaultTypography.bodySmall.merge(InterText),
    labelLarge = InterText.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.8.sp),
    labelMedium = InterText.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 15.sp),
    labelSmall = DefaultTypography.labelSmall.merge(InterText),
)

private val FestMeshColors = darkColorScheme(
    primary = FestMeshDesign.green,
    onPrimary = FestMeshDesign.background,
    primaryContainer = FestMeshDesign.backdrop,
    onPrimaryContainer = FestMeshDesign.green,
    secondary = FestMeshDesign.pink,
    onSecondary = FestMeshDesign.background,
    secondaryContainer = FestMeshDesign.surface,
    onSecondaryContainer = FestMeshDesign.text,
    background = FestMeshDesign.background,
    onBackground = FestMeshDesign.text,
    surface = FestMeshDesign.surface,
    onSurface = FestMeshDesign.text,
    surfaceVariant = FestMeshDesign.backdrop,
    onSurfaceVariant = FestMeshDesign.secondaryText,
    outline = FestMeshDesign.muted,
    outlineVariant = FestMeshDesign.border,
)

@Composable
fun FestMeshTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FestMeshColors,
        typography = FestMeshTypography,
        shapes = Shapes(medium = FestMeshDesign.cardShape),
        content = content,
    )
}
