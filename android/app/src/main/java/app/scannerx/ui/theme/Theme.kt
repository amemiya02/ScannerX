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

// 中性的“纸与墨”配色：界面本身退后，让文档成为主角。主色就是墨色，只有删除等危险操作才用红色。
private val Light = lightColorScheme(
    primary = Color(0xFF17171A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEBEBE8),
    onPrimaryContainer = Color(0xFF17171A),
    secondary = Color(0xFF55555C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEBEBE8),
    onSecondaryContainer = Color(0xFF17171A),
    tertiary = Color(0xFF17171A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEBEBE8),
    onTertiaryContainer = Color(0xFF17171A),
    error = Color(0xFFD7261E),
    onError = Color.White,
    errorContainer = Color(0xFFFCE8E6),
    onErrorContainer = Color(0xFF7A110C),
    background = Color(0xFFF6F6F4),
    onBackground = Color(0xFF17171A),
    surface = Color(0xFFF6F6F4),
    onSurface = Color(0xFF17171A),
    surfaceVariant = Color(0xFFECECE9),
    onSurfaceVariant = Color(0xFF6E6E74),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFBFA),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEFEFEC),
    surfaceContainerHighest = Color(0xFFE7E7E3),
    inverseSurface = Color(0xFF17171A),
    inverseOnSurface = Color(0xFFF6F6F4),
    outline = Color(0xFFA3A3A8),
    outlineVariant = Color(0xFFE5E5E1),
    scrim = Color(0xFF000000),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF2F2F0),
    onPrimary = Color(0xFF141416),
    primaryContainer = Color(0xFF2C2C30),
    onPrimaryContainer = Color(0xFFF2F2F0),
    secondary = Color(0xFFB4B4BA),
    onSecondary = Color(0xFF141416),
    secondaryContainer = Color(0xFF2C2C30),
    onSecondaryContainer = Color(0xFFF2F2F0),
    tertiary = Color(0xFFF2F2F0),
    onTertiary = Color(0xFF141416),
    tertiaryContainer = Color(0xFF2C2C30),
    onTertiaryContainer = Color(0xFFF2F2F0),
    error = Color(0xFFFF6B61),
    onError = Color(0xFF3A0703),
    errorContainer = Color(0xFF4A1512),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E0E10),
    onBackground = Color(0xFFF2F2F0),
    surface = Color(0xFF0E0E10),
    onSurface = Color(0xFFF2F2F0),
    surfaceVariant = Color(0xFF232327),
    onSurfaceVariant = Color(0xFF9A9AA1),
    surfaceContainerLowest = Color(0xFF19191C),
    surfaceContainerLow = Color(0xFF141417),
    surfaceContainer = Color(0xFF19191C),
    surfaceContainerHigh = Color(0xFF222226),
    surfaceContainerHighest = Color(0xFF2C2C30),
    inverseSurface = Color(0xFFF2F2F0),
    inverseOnSurface = Color(0xFF141416),
    outline = Color(0xFF65656C),
    outlineVariant = Color(0xFF2A2A2E),
    scrim = Color.Black,
)

private val Base = Typography()
private val AppTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineLarge = Base.headlineLarge.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineSmall = Base.headlineSmall.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = Base.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = Base.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleSmall = Base.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    bodyLarge = Base.bodyLarge.copy(fontSize = 16.sp, letterSpacing = 0.sp),
    bodyMedium = Base.bodyMedium.copy(letterSpacing = 0.sp),
    bodySmall = Base.bodySmall.copy(fontSize = 13.sp, letterSpacing = 0.sp),
    labelLarge = Base.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    labelSmall = Base.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(28.dp),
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
