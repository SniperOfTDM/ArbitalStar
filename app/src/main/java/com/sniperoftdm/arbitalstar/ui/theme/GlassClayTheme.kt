// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.sniperoftdm.arbitalstar.R
import com.sniperoftdm.arbitalstar.app.LiquidGlassAccentMode
import com.sniperoftdm.arbitalstar.app.LiquidGlassNavStyle
import com.sniperoftdm.arbitalstar.app.UiThemeStyle
import kotlin.math.abs

/**
 * Design tokens ported from the glassmorphism + claymorphism HTML prototypes.
 */
object GlassClayTokens {
    // Deep background bases
    val BgOuter = Color(0xFF04060D)
    val BgDeep = Color(0xFF070912)
    val BgBase = Color(0xFF090C18)
    val BgSurface = Color(0xFF0E1326)

    // Default ambient orbs
    val DefaultOrb1 = Color(0xFF2A1B6E)
    val DefaultOrb2 = Color(0xFF6D184F)
    val DefaultOrb3 = Color(0xFF0B4F6C)

    // Electric cyan neon accent
    val AccentCyan = Color(0xFF00F0FF)
    val AccentCyanSoft = Color(0xFF67F7FF)
    val AccentCyanDeep = Color(0xFF00B8D4)
    val Danger = Color(0xFFFF4D6D)

    // Glass surfaces & borders
    val GlassBg = Color(0x14FFFFFF)            // ~8% white
    val GlassBgSubtle = Color(0x0EFFFFFF)      // ~5.5% white
    val GlassBgStrong = Color(0x22FFFFFF)      // ~13% white
    val GlassBgElevated = Color(0xB814192C)    // rgba(20, 25, 44, 0.72)
    val GlassBgSheet = Color(0xDC0E1222)       // rgba(14, 18, 34, 0.86)
    val GlassBorder = Color(0x24FFFFFF)        // ~14% white
    val GlassBorderStrong = Color(0x3DFFFFFF)  // ~24% white
    val GlassHighlight = Color(0x2EFFFFFF)     // ~18% white
    val GrooveBg = Color(0x94040812)           // rgba(4, 8, 18, 0.58)
    val GrooveBorder = Color(0x17FFFFFF)

    // Clay surfaces
    val ClayTop = Color(0xEB2C344C)
    val ClayBottom = Color(0xF0161B2A)
    val ClayFocusedTop = Color(0xF534425E)
    val ClayFocusedBottom = Color(0xFA182034)
    val ClayLightTop = Color(0x2EFFFFFF)
    val ClayLightBottom = Color(0x0DFFFFFF)
    val ClayPressedTop = Color(0xFF1D2640)
    val ClayPressedBottom = Color(0xFF13192B)
    val ClayThumbTop = Color(0xFFF3FBFF)
    val ClayThumbMid = Color(0xFFC8DFED)
    val ClayThumbBottom = Color(0xFF7D99AD)

    // Text colors
    val TextPrimary = Color(0xF5F4F7FF)
    val TextSecondary = Color(0xADE2EAFF)
    val TextMuted = Color(0x70C8D4F0)
    val TextOnAccent = Color(0xFF1A130D)

    // Radii
    val RadiusXs = 10.dp
    val RadiusSm = 14.dp
    val RadiusMd = 20.dp
    val RadiusLg = 24.dp
    val RadiusXl = 30.dp
    val RadiusPill = 999.dp

    // Motion durations
    const val DurationFastMs = 150
    const val DurationMediumMs = 320
    const val DurationCrossfadeMs = 400
}

@Immutable
data class TrackArtworkPalette(
    val accent: Color = GlassClayTokens.AccentCyan,
    val orb1: Color = GlassClayTokens.DefaultOrb1,
    val orb2: Color = GlassClayTokens.DefaultOrb2,
    val orb3: Color = GlassClayTokens.DefaultOrb3,
    val coverStart: Color = Color(0xFF0A1D3D),
    val coverMid: Color = Color(0xFF28124D),
    val coverEnd: Color = Color(0xFF062C3D)
) {
    companion object {
        val Default = TrackArtworkPalette()

        private val DeterministicPresets = listOf(
            TrackArtworkPalette(
                accent = Color(0xFF00F0FF),
                orb1 = Color(0xFF2A1B6E),
                orb2 = Color(0xFF0066FF),
                orb3 = Color(0xFF00B8D4),
                coverStart = Color(0xFF07142B),
                coverMid = Color(0xFF2E1263),
                coverEnd = Color(0xFF042D3E)
            ),
            TrackArtworkPalette(
                accent = Color(0xFF2EF2E8),
                orb1 = Color(0xFF7A1C54),
                orb2 = Color(0xFF1D4ED8),
                orb3 = Color(0xFF0B4F6C),
                coverStart = Color(0xFF0B1B2B),
                coverMid = Color(0xFF42154C),
                coverEnd = Color(0xFF073642)
            ),
            TrackArtworkPalette(
                accent = Color(0xFF42F8FF),
                orb1 = Color(0xFF005B8F),
                orb2 = Color(0xFF008F7A),
                orb3 = Color(0xFF0F294A),
                coverStart = Color(0xFF041526),
                coverMid = Color(0xFF0A3959),
                coverEnd = Color(0xFF04262E)
            ),
            TrackArtworkPalette(
                accent = Color(0xFF00E5FF),
                orb1 = Color(0xFF8A2C3C),
                orb2 = Color(0xFF4C144A),
                orb3 = Color(0xFF08435C),
                coverStart = Color(0xFF240B2C),
                coverMid = Color(0xFF54183F),
                coverEnd = Color(0xFF082A3E)
            ),
            TrackArtworkPalette(
                accent = Color(0xFF18F2FF),
                orb1 = Color(0xFF6B4C0E),
                orb2 = Color(0xFF1E3A8A),
                orb3 = Color(0xFF0B4D6B),
                coverStart = Color(0xFF061830),
                coverMid = Color(0xFF113E5E),
                coverEnd = Color(0xFF1B194D)
            ),
            TrackArtworkPalette(
                accent = Color(0xFF00F5D4),
                orb1 = Color(0xFF0B5D51),
                orb2 = Color(0xFF0B4A6E),
                orb3 = Color(0xFF1A2552),
                coverStart = Color(0xFF04191A),
                coverMid = Color(0xFF093645),
                coverEnd = Color(0xFF0A1733)
            )
        )

        fun fromTitleHash(seed: String): TrackArtworkPalette {
            if (seed.isBlank()) return Default
            val idx = abs(seed.hashCode()) % DeterministicPresets.size
            return DeterministicPresets[idx]
        }
    }
}

val LocalArtworkPalette = compositionLocalOf { TrackArtworkPalette.Default }
val LocalUiThemeStyle = compositionLocalOf { UiThemeStyle.GLASS_CLAY }
val LocalLiquidGlassAccentMode = compositionLocalOf { LiquidGlassAccentMode.IOS_SEMANTIC }
val LocalLiquidGlassNavStyle = compositionLocalOf { LiquidGlassNavStyle.ROTARY_WHEEL }
val LocalLiquidGlassIslandEnabled = compositionLocalOf { true }
val LocalReducedGlassEffects = compositionLocalOf { false }
val LocalScreenBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalFullScreenOverlayCallback = compositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * Returns crisp dark ink (#121216) when a dynamic accent is bright (WCAG relative luminance > 0.36),
 * and pure white on dark accents so button icons and labels always maintain high readability
 * even on extreme pure yellow (#FFFF00), pure white (#FFFFFF), or deep blue/black covers.
 */
fun Color.onAccentContentColor(): Color {
    return if (luminance() > 0.36f) Color(0xFF121216) else Color.White
}

/**
 * Foreground ink color for solid primary/accent buttons across both Glass-Clay and Liquid Glass
 * in both light and dark system modes.
 */
@Composable
fun adaptiveOnAccentColor(accent: Color = LocalArtworkPalette.current.accent): Color {
    return accent.onAccentContentColor()
}

/**
 * iOS 26 Dark Liquid Glass visual design tokens (OLED true black + matte #1C1C1E cards + semantic accents).
 */
object IosGlassTokens {
    val Bg = Color(0xFF000000)
    val Card = Color(0xFF1C1C1E)
    val Raised = Color(0xFF2C2C2E)
    val Selected = Color(0xFF4A474E)
    val Separator = Color(0xFF38383A)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF98989F)
    val TextSubtitle = Color(0xFFC7C7CC)
    val Green = Color(0xFF65C466)
    val Blue = Color(0xFF3E91F7)
    val Red = Color(0xFFFF453A)
    val TrackOff = Color(0xFF59595E)
    val SliderTrack = Color(0xFF3D3C41)

    val CardRadius = 28.dp
    val SheetRadius = 36.dp
    val PagePadding = 18.dp
    val SectionGap = 24.dp
}

/**
 * Display font strictly for major screen titles, hero album/artist names, and wheel focal title.
 */
val ArbitalDisplayFont: FontFamily = FontFamily(
    android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
)

/**
 * Clean geometric sans-serif (Plus Jakarta Sans, SIL OFL) used for all rows, subtitles,
 * multi-line descriptions, chips, and buttons regardless of system condensed font overrides.
 */
@OptIn(ExperimentalTextApi::class)
val ArbitalBodyFont: FontFamily = FontFamily(
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800))
    )
)

private val ArbitalTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = ArbitalDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp
    ),
    displayMedium = TextStyle(
        fontFamily = ArbitalDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp
    ),
    displaySmall = TextStyle(
        fontFamily = ArbitalDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = ArbitalDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = ArbitalDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = ArbitalDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 17.sp
    ),
    labelMedium = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = ArbitalBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp
    )
)

@Composable
fun GlassClayTheme(
    artworkPalette: TrackArtworkPalette = TrackArtworkPalette.Default,
    uiThemeStyle: UiThemeStyle = UiThemeStyle.GLASS_CLAY,
    liquidGlassAccentMode: LiquidGlassAccentMode = LiquidGlassAccentMode.IOS_SEMANTIC,
    liquidGlassNavStyle: LiquidGlassNavStyle = LiquidGlassNavStyle.ROTARY_WHEEL,
    liquidGlassIslandPill: Boolean = true,
    reducedGlassEffects: Boolean = false,
    content: @Composable () -> Unit
) {
    val isLiquid = uiThemeStyle == UiThemeStyle.LIQUID_GLASS
    val targetAccent = if (isLiquid && liquidGlassAccentMode == LiquidGlassAccentMode.IOS_SEMANTIC) {
        IosGlassTokens.Blue
    } else {
        artworkPalette.accent
    }
    val animAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(GlassClayTokens.DurationCrossfadeMs),
        label = "accentColor"
    )
    val animOrb1 by animateColorAsState(
        targetValue = artworkPalette.orb1,
        animationSpec = tween(GlassClayTokens.DurationCrossfadeMs),
        label = "orb1Color"
    )
    val animOrb2 by animateColorAsState(
        targetValue = artworkPalette.orb2,
        animationSpec = tween(GlassClayTokens.DurationCrossfadeMs),
        label = "orb2Color"
    )
    val animOrb3 by animateColorAsState(
        targetValue = artworkPalette.orb3,
        animationSpec = tween(GlassClayTokens.DurationCrossfadeMs),
        label = "orb3Color"
    )

    val animatedPalette = artworkPalette.copy(
        accent = animAccent,
        orb1 = animOrb1,
        orb2 = animOrb2,
        orb3 = animOrb3
    )

    val colorScheme = darkColorScheme(
        primary = animAccent,
        onPrimary = animAccent.onAccentContentColor(),
        background = if (isLiquid) IosGlassTokens.Bg else GlassClayTokens.BgDeep,
        onBackground = if (isLiquid) IosGlassTokens.TextPrimary else GlassClayTokens.TextPrimary,
        surface = if (isLiquid) IosGlassTokens.Card else GlassClayTokens.BgSurface,
        onSurface = if (isLiquid) IosGlassTokens.TextPrimary else GlassClayTokens.TextPrimary,
        onSurfaceVariant = if (isLiquid) IosGlassTokens.TextSecondary else GlassClayTokens.TextSecondary,
        error = if (isLiquid) IosGlassTokens.Red else GlassClayTokens.Danger
    )

    CompositionLocalProvider(
        LocalArtworkPalette provides animatedPalette,
        LocalUiThemeStyle provides uiThemeStyle,
        LocalLiquidGlassAccentMode provides liquidGlassAccentMode,
        LocalLiquidGlassNavStyle provides liquidGlassNavStyle,
        LocalLiquidGlassIslandEnabled provides liquidGlassIslandPill,
        LocalReducedGlassEffects provides reducedGlassEffects
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ArbitalTypography
        ) {
            CompositionLocalProvider(
                LocalTextStyle provides ArbitalTypography.bodyLarge
            ) {
                content()
            }
        }
    }
}
