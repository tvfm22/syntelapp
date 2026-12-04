package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Immutable
data class SyntelSemanticColors(
    val success: Color,
    val successText: Color,
    val successContainer: Color,
    val successBorder: Color,
    val warning: Color,
    val warningText: Color,
    val warningContainer: Color,
    val warningBorder: Color,
    val danger: Color,
    val dangerText: Color,
    val dangerContainer: Color,
    val dangerBorder: Color,
    val info: Color,
    val infoText: Color,
    val infoContainer: Color,
    val infoBorder: Color,
    val cardBorder: Color,
    val borderSoft: Color,
    val subtleBg: Color,
    val textMuted: Color,
    val loginBg: Color,
    val loginIndigo: Color,
    val logoNavy: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
)

private val KukerSemanticColors = SyntelSemanticColors(
    success = StatusSuccess,
    successText = StatusSuccessText,
    successContainer = StatusSuccessContainerLight,
    successBorder = StatusSuccessBorderLight,
    warning = StatusWarning,
    warningText = StatusWarningText,
    warningContainer = StatusWarningContainerLight,
    warningBorder = StatusWarningBorderLight,
    danger = StatusDanger,
    dangerText = StatusDangerText,
    dangerContainer = StatusDangerContainerLight,
    dangerBorder = StatusDangerBorderLight,
    info = StatusInfo,
    infoText = StatusInfoText,
    infoContainer = StatusInfoContainerLight,
    infoBorder = StatusInfoBorderLight,
    cardBorder = SyntelBorderLight,
    borderSoft = SyntelBorderSoftLight,
    subtleBg = SyntelSubtleLight,
    textMuted = SyntelTextMutedLight,
    loginBg = KukerLoginBg,
    loginIndigo = KukerLoginIndigo,
    logoNavy = KukerLogoNavy,
    gradientStart = SyntelPurple,
    gradientEnd = SyntelPurpleDark,
)

val LocalSyntelColors = staticCompositionLocalOf { KukerSemanticColors }

private val KukerLightColorScheme = lightColorScheme(
    primary = SyntelPurple,
    onPrimary = Color.White,
    primaryContainer = SyntelPurpleContainer,
    onPrimaryContainer = SyntelOnPurpleContainer,
    secondary = SyntelPink,
    onSecondary = Color.White,
    secondaryContainer = SyntelPinkContainer,
    onSecondaryContainer = SyntelOnPinkContainer,
    tertiary = StatusTeal,
    onTertiary = Color.White,
    background = SyntelBgPageLight,
    onBackground = SyntelTextPrimaryLight,
    surface = SyntelSurfaceLight,
    onSurface = SyntelTextPrimaryLight,
    surfaceVariant = SyntelSurfaceVariantLight,
    onSurfaceVariant = SyntelTextSecondaryLight,
    outline = SyntelBorderStrongLight,
    outlineVariant = SyntelBorderLight,
    error = StatusDanger,
    onError = Color.White,
    errorContainer = StatusDangerContainerLight,
    onErrorContainer = StatusDangerText,
)

private val SyntelShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun SyntelTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalSyntelColors provides KukerSemanticColors,
    ) {
        MaterialTheme(
            colorScheme = KukerLightColorScheme,
            typography = Typography,
            shapes = SyntelShapes,
            content = content,
        )
    }
}
