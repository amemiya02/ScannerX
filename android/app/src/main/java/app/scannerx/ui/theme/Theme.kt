package app.scannerx.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF3B51E0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E7FF),
    onPrimaryContainer = Color(0xFF14238F),
    secondary = Color(0xFF5A6078),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E8F3),
    onSecondaryContainer = Color(0xFF1D2233),
    tertiary = Color(0xFF0E8F7E),
    tertiaryContainer = Color(0xFFD5F3EE),
    onTertiaryContainer = Color(0xFF00382F),
    error = Color(0xFFD23B3B),
    errorContainer = Color(0xFFFFE3E0),
    onErrorContainer = Color(0xFF7A1212),
    background = Color(0xFFF5F6FA),
    onBackground = Color(0xFF14161F),
    surface = Color(0xFFF5F6FA),
    onSurface = Color(0xFF14161F),
    surfaceVariant = Color(0xFFE8EAF2),
    onSurfaceVariant = Color(0xFF666B7E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFD),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFECEEF5),
    surfaceContainerHighest = Color(0xFFE4E7F0),
    outline = Color(0xFF9EA3B5),
    outlineVariant = Color(0xFFE1E4EE),
    scrim = Color(0xFF0B0D14),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7A8EFF),
    onPrimary = Color(0xFF0A1250),
    primaryContainer = Color(0xFF26318F),
    onPrimaryContainer = Color(0xFFE0E4FF),
    secondary = Color(0xFFB8BDD3),
    onSecondary = Color(0xFF1D2233),
    secondaryContainer = Color(0xFF2A2E3D),
    onSecondaryContainer = Color(0xFFE0E3F0),
    tertiary = Color(0xFF5FD6C4),
    tertiaryContainer = Color(0xFF0C4A41),
    onTertiaryContainer = Color(0xFFC6F2EA),
    error = Color(0xFFFF8A80),
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDAD5),
    background = Color(0xFF0F1014),
    onBackground = Color(0xFFE9EAF0),
    surface = Color(0xFF0F1014),
    onSurface = Color(0xFFE9EAF0),
    surfaceVariant = Color(0xFF24262E),
    onSurfaceVariant = Color(0xFF9BA0B3),
    surfaceContainerLowest = Color(0xFF191B21),
    surfaceContainerLow = Color(0xFF15161B),
    surfaceContainer = Color(0xFF1A1C22),
    surfaceContainerHigh = Color(0xFF22242C),
    surfaceContainerHighest = Color(0xFF2B2E37),
    outline = Color(0xFF6B7085),
    outlineVariant = Color(0xFF2A2D36),
    scrim = Color.Black,
)

private val Base = Typography()
private val AppTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    bodyLarge = Base.bodyLarge.copy(letterSpacing = 0.1.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun ScannerXTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
