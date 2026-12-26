package io.github.yehudashor.shulayim.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Additional semantic roles for the reading surface and annotation intents. */
@Immutable
data class ShulayimColors(
    val canvas: Color,
    val paper: Color,
    val ink: Color,
    val mutedInk: Color,
    val rule: Color,
    val focus: Color,
    val onFocus: Color,
    val focusMuted: Color,
    val citron: Color,
    val onCitron: Color,
    val question: Color,
    val onQuestion: Color,
    val correction: Color,
    val onCorrection: Color,
    val thought: Color,
    val onThought: Color,
    val action: Color,
    val onAction: Color,
)

private val DayColors = ShulayimColors(
    canvas = Color(0xFFF2F6F5),
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF15373B),
    mutedInk = Color(0xFF526B6E),
    rule = Color(0xFFD1DEDB),
    focus = Color(0xFF16494E),
    onFocus = Color(0xFFF4FAF7),
    focusMuted = Color(0xFFC3DCD9),
    citron = Color(0xFFE6F29A),
    onCitron = Color(0xFF2B3C0B),
    question = Color(0xFFDDF1EA),
    onQuestion = Color(0xFF225B4B),
    correction = Color(0xFFFFE1CE),
    onCorrection = Color(0xFF713C25),
    thought = Color(0xFFE7E3FF),
    onThought = Color(0xFF524278),
    action = Color(0xFFEAF3BB),
    onAction = Color(0xFF3C4D0D),
)

private val NightColors = ShulayimColors(
    canvas = Color(0xFF101D20),
    paper = Color(0xFF192D30),
    ink = Color(0xFFEBF4F1),
    mutedInk = Color(0xFFAEC4C3),
    rule = Color(0xFF365053),
    focus = Color(0xFF214B50),
    onFocus = Color(0xFFF1F8F4),
    focusMuted = Color(0xFFC3DCD9),
    citron = Color(0xFFD6E889),
    onCitron = Color(0xFF223308),
    question = Color(0xFF244C41),
    onQuestion = Color(0xFFBCE8D7),
    correction = Color(0xFF5C3929),
    onCorrection = Color(0xFFFFD9C2),
    thought = Color(0xFF403750),
    onThought = Color(0xFFE0D5FF),
    action = Color(0xFF404A20),
    onAction = Color(0xFFE1EDAF),
)

private val DayScheme = lightColorScheme(
    primary = Color(0xFF16494E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9ECE7),
    onPrimaryContainer = Color(0xFF153D40),
    secondary = Color(0xFF516427),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = DayColors.citron,
    onSecondaryContainer = DayColors.onCitron,
    tertiary = Color(0xFF855439),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = DayColors.correction,
    onTertiaryContainer = DayColors.onCorrection,
    background = DayColors.canvas,
    onBackground = DayColors.ink,
    surface = DayColors.paper,
    onSurface = DayColors.ink,
    surfaceVariant = Color(0xFFE3EDE9),
    onSurfaceVariant = DayColors.mutedInk,
    outline = Color(0xFF6F898A),
    outlineVariant = DayColors.rule,
    error = Color(0xFFA12B29),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF263F42),
    inverseOnSurface = Color(0xFFEFF6F3),
    inversePrimary = Color(0xFFA6DAD2),
    surfaceTint = Color(0xFF16494E),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDEE7E3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FAF8),
    surfaceContainer = Color(0xFFEDF3EF),
    surfaceContainerHigh = Color(0xFFE6EEEA),
    surfaceContainerHighest = Color(0xFFDFE9E4),
)

private val NightScheme = darkColorScheme(
    primary = Color(0xFFA6DAD2),
    onPrimary = Color(0xFF073A3E),
    primaryContainer = Color(0xFF214B50),
    onPrimaryContainer = Color(0xFFD9F2EC),
    secondary = NightColors.citron,
    onSecondary = NightColors.onCitron,
    secondaryContainer = Color(0xFF404A20),
    onSecondaryContainer = Color(0xFFE1EDAF),
    tertiary = Color(0xFFE9B898),
    onTertiary = Color(0xFF482914),
    tertiaryContainer = NightColors.correction,
    onTertiaryContainer = NightColors.onCorrection,
    background = NightColors.canvas,
    onBackground = NightColors.ink,
    surface = NightColors.paper,
    onSurface = NightColors.ink,
    surfaceVariant = Color(0xFF2B4346),
    onSurfaceVariant = NightColors.mutedInk,
    outline = Color(0xFF8CA6A5),
    outlineVariant = NightColors.rule,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF7D2926),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFDDEAE5),
    inverseOnSurface = Color(0xFF173034),
    inversePrimary = Color(0xFF16494E),
    surfaceTint = Color(0xFFA6DAD2),
    surfaceBright = Color(0xFF31484B),
    surfaceDim = Color(0xFF101D20),
    surfaceContainerLowest = Color(0xFF0B1618),
    surfaceContainerLow = Color(0xFF142427),
    surfaceContainer = Color(0xFF192D30),
    surfaceContainerHigh = Color(0xFF21373A),
    surfaceContainerHighest = Color(0xFF2A4144),
)

private val HebrewFamily = FontFamily(
    Font(R.font.heebo_regular, FontWeight.Normal),
    Font(R.font.heebo_medium, FontWeight.Medium),
    Font(R.font.heebo_semibold, FontWeight.SemiBold),
    Font(R.font.heebo_bold, FontWeight.Bold),
)

private fun readingStyle(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(
        fontFamily = HebrewFamily,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = 0.sp,
        textDirection = TextDirection.ContentOrRtl,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

private val HebrewTypography = Typography(
    displayLarge = readingStyle(46, 54, FontWeight.Bold),
    displayMedium = readingStyle(38, 46, FontWeight.Bold),
    displaySmall = readingStyle(32, 40, FontWeight.Bold),
    headlineLarge = readingStyle(30, 38, FontWeight.Bold),
    headlineMedium = readingStyle(26, 34, FontWeight.SemiBold),
    headlineSmall = readingStyle(22, 30, FontWeight.SemiBold),
    titleLarge = readingStyle(20, 28, FontWeight.SemiBold),
    titleMedium = readingStyle(17, 25, FontWeight.SemiBold),
    titleSmall = readingStyle(15, 22, FontWeight.SemiBold),
    bodyLarge = readingStyle(17, 28),
    bodyMedium = readingStyle(15, 24),
    bodySmall = readingStyle(13, 21),
    labelLarge = readingStyle(15, 22, FontWeight.SemiBold),
    labelMedium = readingStyle(13, 20, FontWeight.Medium),
    labelSmall = readingStyle(12, 18, FontWeight.Medium),
)

private val LocalShulayimColors = staticCompositionLocalOf { DayColors }

/** Values are semantic and shared by all features; no screen owns a second palette. */
object ShulayimTheme {
    val colors: ShulayimColors
        @Composable get() = LocalShulayimColors.current
}

object ShulayimSpace {
    val tiny = 4.dp
    val small = 8.dp
    val compact = 12.dp
    val medium = 16.dp
    val gutter = 24.dp
    val section = 32.dp
    val generous = 40.dp
}

@Composable
fun ShulayimTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalShulayimColors provides if (darkTheme) NightColors else DayColors,
        LocalLayoutDirection provides LayoutDirection.Rtl,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) NightScheme else DayScheme,
            typography = HebrewTypography,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(8.dp),
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(24.dp),
                extraLarge = RoundedCornerShape(28.dp),
            ),
            content = content,
        )
    }
}
