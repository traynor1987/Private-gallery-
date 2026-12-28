package uk.co.traynor.privategallery.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import uk.co.traynor.privategallery.core.ui.AppTheme

// Fixed Nova navy/blue palette: system wallpaper colours must not recolour protected UI.
private val GalleryDark = darkColorScheme(
    primary = Color(0xFF8EBFFF), onPrimary = Color(0xFF092D53),
    primaryContainer = Color(0xFF173B64), onPrimaryContainer = Color(0xFFD8E9FF),
    secondary = Color(0xFFBAC4D1), onSecondary = Color(0xFF25303C),
    secondaryContainer = Color(0xFF303943), onSecondaryContainer = Color(0xFFE0E6EE),
    tertiary = Color(0xFFC4C5D0), onTertiary = Color(0xFF2D2E38),
    tertiaryContainer = Color(0xFF43444E), onTertiaryContainer = Color(0xFFE1E1ED),
    background = Color(0xFF09111D), onBackground = Color(0xFFE4E6EA),
    surface = Color(0xFF101B2A), onSurface = Color(0xFFE4E6EA),
    surfaceVariant = Color(0xFF25364C), onSurfaceVariant = Color(0xFFBAC0C9),
    surfaceDim = Color(0xFF09111D), surfaceBright = Color(0xFF37393E),
    surfaceContainerLowest = Color(0xFF060D17), surfaceContainerLow = Color(0xFF122033),
    surfaceContainer = Color(0xFF17273B), surfaceContainerHigh = Color(0xFF1E3048),
    surfaceContainerHighest = Color(0xFF293E57),
    outline = Color(0xFF89919C), outlineVariant = Color(0xFF42474F),
    inverseSurface = Color(0xFFE4E6EA), inverseOnSurface = Color(0xFF25364C),
    inversePrimary = Color(0xFF2466B7), surfaceTint = Color(0xFF8EBFFF),
)

private val GalleryLight = lightColorScheme(
    primary = Color(0xFF2466B7), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E9FF), onPrimaryContainer = Color(0xFF21344B),
    secondary = Color(0xFF515F70), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE1E7EF), onSecondaryContainer = Color(0xFF293544),
    tertiary = Color(0xFF5B5D69), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE3E3EF), onTertiaryContainer = Color(0xFF30323D),
    background = Color(0xFFF3F7FC), onBackground = Color(0xFF1B1E23),
    surface = Color(0xFFF8FBFF), onSurface = Color(0xFF1B1E23),
    surfaceVariant = Color(0xFFE9ECF0), onSurfaceVariant = Color(0xFF525B67),
    surfaceDim = Color(0xFFDADDE2), surfaceBright = Color(0xFFF8FBFF),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF2F4F7),
    surfaceContainer = Color(0xFFEAF1FA), surfaceContainerHigh = Color(0xFFE3ECF7),
    surfaceContainerHighest = Color(0xFFDCE6F3),
    outline = Color(0xFF737D89), outlineVariant = Color(0xFFD2D7DF),
    inverseSurface = Color(0xFF2D3138), inverseOnSurface = Color(0xFFF0F1F5),
    inversePrimary = Color(0xFF8EBFFF), surfaceTint = Color(0xFF2466B7),
)

private val GalleryTypography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium),
    )
}

// Fixed premium palette for the owner's navy/teal design. Classic and the
// saved dark/light/system selection remain unchanged; no wallpaper-derived colours.
private val PremiumDark = GalleryDark.copy(
    primary = Color(0xFF74E3D3), onPrimary = Color(0xFF082D29),
    primaryContainer = Color(0xFF123D40), onPrimaryContainer = Color(0xFFABF5E9),
    secondary = Color(0xFF91BEC5), onSecondary = Color(0xFF112F37),
    secondaryContainer = Color(0xFF163744), onSecondaryContainer = Color(0xFFDBF0F3),
    background = Color(0xFF081620), onBackground = Color(0xFFEDF5F8),
    surface = Color(0xFF0D1C27), onSurface = Color(0xFFEDF5F8),
    surfaceVariant = Color(0xFF203541), onSurfaceVariant = Color(0xFFB8CBD4),
    surfaceDim = Color(0xFF081620), surfaceBright = Color(0xFF2F4D5B),
    surfaceContainerLowest = Color(0xFF06121B), surfaceContainerLow = Color(0xFF0F202C),
    surfaceContainer = Color(0xFF142733), surfaceContainerHigh = Color(0xFF1B303D),
    surfaceContainerHighest = Color(0xFF243D49), outline = Color(0xFF7895A0),
    outlineVariant = Color(0xFF36505C), inversePrimary = Color(0xFF00695E),
    surfaceTint = Color(0xFF74E3D3),
)

private val PremiumLight = GalleryLight.copy(
    primary = Color(0xFF00695E), onPrimary = Color.White,
    primaryContainer = Color(0xFFB9F1E7), onPrimaryContainer = Color(0xFF083A34),
    secondary = Color(0xFF385E68), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8EBEE), onSecondaryContainer = Color(0xFF173640),
    background = Color(0xFFF1F7F8), onBackground = Color(0xFF102A34),
    surface = Color(0xFFF8FCFC), onSurface = Color(0xFF102A34),
    surfaceVariant = Color(0xFFDFECED), onSurfaceVariant = Color(0xFF3D5962),
    surfaceDim = Color(0xFFD6E4E7), surfaceBright = Color(0xFFF8FCFC),
    surfaceContainerLow = Color(0xFFEEF5F6), surfaceContainer = Color(0xFFE7F1F2),
    surfaceContainerHigh = Color(0xFFDAE9EB), surfaceContainerHighest = Color(0xFFCEDFE2),
    outline = Color(0xFF587780), outlineVariant = Color(0xFFA9C1C5),
    inversePrimary = Color(0xFF74E3D3), surfaceTint = Color(0xFF00695E),
)

internal fun novaColorScheme(style: NovaAppearanceStyle, dark: Boolean) = when (style) {
    NovaAppearanceStyle.PREMIUM -> if (dark) PremiumDark else PremiumLight
    NovaAppearanceStyle.CLASSIC -> if (dark) GalleryDark else GalleryLight
}

private val PremiumTypography = GalleryTypography.copy(
    headlineMedium = GalleryTypography.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp),
    headlineSmall = GalleryTypography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-.45).sp),
    titleMedium = GalleryTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = GalleryTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = GalleryTypography.titleLarge.copy(letterSpacing = (-.3).sp),
)

private val PremiumShapes = androidx.compose.material3.Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun PrivateGalleryTheme(
    theme: AppTheme = AppTheme.SYSTEM,
    useSystemAppearanceMode: Boolean = true,
    content: @Composable () -> Unit,
) {
    val appearance = currentNovaAppearance()
    val mode = if (useSystemAppearanceMode) appearance.mode ?: theme else theme
    val dark = when (mode) {
        AppTheme.SYSTEM -> isSystemInDarkTheme()
        AppTheme.LIGHT -> false
        AppTheme.DARK -> true
    }
    MaterialTheme(
        colorScheme = novaColorScheme(appearance.style, dark),
        typography = if (appearance.style == NovaAppearanceStyle.PREMIUM) PremiumTypography else GalleryTypography,
        shapes = if (appearance.style == NovaAppearanceStyle.PREMIUM) PremiumShapes else
            androidx.compose.material3.Shapes(small = GalleryTokens.RowShape, medium = GalleryTokens.CardShape, large = GalleryTokens.HeroShape),
        content = {
            CompositionLocalProvider(LocalNovaPremium provides (appearance.style == NovaAppearanceStyle.PREMIUM), content = content)
        },
    )
}
