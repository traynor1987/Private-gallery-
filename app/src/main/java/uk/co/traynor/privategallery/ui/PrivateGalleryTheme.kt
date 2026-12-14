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

private val PremiumDark = GalleryDark.copy(
    primary = Color(0xFF7CCAFF), onPrimary = Color(0xFF002740),
    primaryContainer = Color(0xFF163D64), onPrimaryContainer = Color(0xFFDBEEFF),
    background = Color(0xFF060F1C), onBackground = Color(0xFFEAF2FF),
    surface = Color(0xFF0B1726), onSurface = Color(0xFFEAF2FF),
    surfaceVariant = Color(0xFF1A3046), onSurfaceVariant = Color(0xFFB7CBDF),
    surfaceDim = Color(0xFF060F1C), surfaceBright = Color(0xFF2B4962),
    surfaceContainerLowest = Color(0xFF040B14), surfaceContainerLow = Color(0xFF0D1D30),
    surfaceContainer = Color(0xFF102339), surfaceContainerHigh = Color(0xFF162D48),
    surfaceContainerHighest = Color(0xFF203C59), outline = Color(0xFF829DB8),
    outlineVariant = Color(0xFF2B4962), surfaceTint = Color(0xFF7CCAFF),
)

private val PremiumLight = GalleryLight.copy(
    primary = Color(0xFF145DB0), onPrimary = Color.White,
    primaryContainer = Color(0xFFD4E9FF), onPrimaryContainer = Color(0xFF082B52),
    background = Color(0xFFF0F6FF), onBackground = Color(0xFF102439),
    surface = Color(0xFFF7FAFF), onSurface = Color(0xFF102439),
    surfaceVariant = Color(0xFFDEEAF7), onSurfaceVariant = Color(0xFF435C73),
    surfaceContainerLow = Color(0xFFEFF5FC), surfaceContainer = Color(0xFFE6EFFA),
    surfaceContainerHigh = Color(0xFFDAE8F7), surfaceContainerHighest = Color(0xFFCFDFF0),
    outline = Color(0xFF617A92), outlineVariant = Color(0xFFB7C9DC), surfaceTint = Color(0xFF145DB0),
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
