package com.meowmelody.music.customization

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowmelody.music.domain.FullCustomizationState
import com.meowmelody.music.domain.ThemeMode

val LocalMeowCustomization = staticCompositionLocalOf { FullCustomizationState() }
val LocalMeowAccent = staticCompositionLocalOf { Color(0xFFF2A6C9) }
val LocalMeowHighlight = staticCompositionLocalOf { Color(0xFFFFD4E7) }
val LocalMeowIsDark = staticCompositionLocalOf { true }

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    val cleaned = hex.trim().removePrefix("#")
    return runCatching {
        when (cleaned.length) {
            6 -> Color(("FF$cleaned").toLong(16).toInt())
            8 -> Color(cleaned.toLong(16).toInt())
            else -> fallback
        }
    }.getOrDefault(fallback)
}

fun Color.toHexString(): String {
    val a = (alpha * 255).toInt().coerceIn(0, 255)
    val r = (red * 255).toInt().coerceIn(0, 255)
    val g = (green * 255).toInt().coerceIn(0, 255)
    val b = (blue * 255).toInt().coerceIn(0, 255)
    return if (a == 255) {
        String.format("#%02X%02X%02X", r, g, b)
    } else {
        String.format("#%02X%02X%02X%02X", a, r, g, b)
    }
}

fun contrastingOnColor(background: Color): Color {
    return if (background.luminance() > 0.45f) Color(0xFF101318) else Color(0xFFF6F7FA)
}

private val MeowTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun MeowMelodyTheme(
    customization: FullCustomizationState,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (customization.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.SYSTEM -> systemDark
    }

    val context = LocalContext.current
    val palette = customization.palette

    val accent = parseHexColor(palette.accentHex, Color(0xFFF2A6C9))
    val highlight = parseHexColor(palette.highlightHex, Color(0xFFFFD4E7))
    val primary = parseHexColor(palette.primaryHex, accent)
    val secondary = parseHexColor(palette.secondaryHex, Color(0xFFB5AAFF))
    val tertiary = parseHexColor(palette.tertiaryHex, Color(0xFF91DCCB))

    val colorScheme: ColorScheme = if (palette.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val base = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (customization.themeMode == ThemeMode.AMOLED) {
            base.copy(background = Color.Black, surface = Color(0xFF0A0B0E))
        } else base
    } else if (isDark) {
        val bg = if (customization.themeMode == ThemeMode.AMOLED) Color.Black else parseHexColor(palette.backgroundHex, Color(0xFF08090D))
        val surface = if (customization.themeMode == ThemeMode.AMOLED) Color(0xFF0C0D10) else parseHexColor(palette.surfaceHex, Color(0xFF12141B))
        val onBg = parseHexColor(palette.textPrimaryHex, Color(0xFFF7F4F8))
        val onSurfaceVar = parseHexColor(palette.textSecondaryHex, Color(0xFFAAA5B2))
        darkColorScheme(
            primary = primary,
            onPrimary = contrastingOnColor(primary),
            secondary = secondary,
            onSecondary = contrastingOnColor(secondary),
            tertiary = tertiary,
            onTertiary = contrastingOnColor(tertiary),
            background = bg,
            onBackground = onBg,
            surface = surface,
            onSurface = onBg,
            surfaceVariant = surface.copy(alpha = 0.85f),
            onSurfaceVariant = onSurfaceVar,
            outline = Color.White.copy(alpha = customization.borderOpacity.coerceIn(0.05f, 0.5f)),
            outlineVariant = Color.White.copy(alpha = (customization.borderOpacity * 0.5f).coerceIn(0.03f, 0.3f))
        )
    } else {
        val bg = parseHexColor(palette.backgroundHex, Color(0xFFF7F7F5)).let {
            if (it.luminance() < 0.5f) Color(0xFFF7F7F5) else it
        }
        val surface = parseHexColor(palette.surfaceHex, Color.White).let {
            if (it.luminance() < 0.5f) Color.White else it
        }
        lightColorScheme(
            primary = primary,
            onPrimary = contrastingOnColor(primary),
            secondary = secondary,
            onSecondary = contrastingOnColor(secondary),
            tertiary = tertiary,
            onTertiary = contrastingOnColor(tertiary),
            background = bg,
            onBackground = Color(0xFF151820),
            surface = surface,
            onSurface = Color(0xFF151820),
            surfaceVariant = Color(0xFFECEEF2),
            onSurfaceVariant = Color(0xFF5D6472),
            outline = Color(0xFF151820).copy(alpha = 0.14f)
        )
    }

    val radius = customization.globalCornerRadiusDp.coerceIn(8f, 32f)
    val shapes = Shapes(
        small = RoundedCornerShape((radius * 0.55f).dp),
        medium = RoundedCornerShape((radius * 0.8f).dp),
        large = RoundedCornerShape(radius.dp),
        extraLarge = RoundedCornerShape((radius * 1.25f).dp)
    )

    CompositionLocalProvider(
        LocalMeowCustomization provides customization,
        LocalMeowAccent provides accent,
        LocalMeowHighlight provides highlight,
        LocalMeowIsDark provides isDark
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MeowTypography,
            shapes = shapes,
            content = content
        )
    }
}
