package com.fittrack.app.ui.theme

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// FitTrack palette — dark-first athletic.
//
// Dark is the showcase: near-black canvas, charcoal tiles with hairline
// borders, white numerals, and a single electric accent. Light keeps the
// same accent family at a darker tone so contrast holds on white.
// ---------------------------------------------------------------------------

// Accent family
val Volt = Color(0xFFC6FF4A)          // electric lime, dark-mode primary
val VoltDeep = Color(0xFF9BE22E)      // gradient end
val VoltInk = Color(0xFF0B1A00)       // text on Volt
val VoltContainerDark = Color(0xFF2E3F0E)
val VoltOnContainerDark = Color(0xFFD9FF8A)

val Forest = Color(0xFF1F7A1F)        // light-mode primary (same hue family, darker)
val ForestContainer = Color(0xFFD7FFB0)
val ForestOnContainer = Color(0xFF0B2A00)

// Secondary — a muted tone of the accent family. Stock Material components
// take their "selected" look from secondaryContainer (filter chips, tonal
// buttons, segmented buttons, the nav-bar indicator), so these stay in the
// lime family: a neutral with a lime tint, never a second hue.
val Sage = Color(0xFFC0CF9C)
val SageInk = Color(0xFF263011)
val SageContainerDark = Color(0xFF353A2B)
val SageOnContainerDark = Color(0xFFE0EDBF)
val SageLight = Color(0xFF506138)
val SageContainerLight = Color(0xFFDCE8C6)
val SageOnContainerLight = Color(0xFF17200A)

// Info — cool blue for informational accents. Not a Material role: ask for
// it by name through FitTrackTheme.colors.info.
val Sky = Color(0xFF7FB3FF)
val SkyLight = Color(0xFF2F6FDB)
val InfoDark = Sky
val InfoLight = Color(0xFF2866D0)     // SkyLight darkened to hold 4.5:1 on the light canvas

// Tertiary — coral for upgrade prompts, missed days, destructive hints
val Coral = Color(0xFFFF8A73)
val CoralInk = Color(0xFF4A0E00)
val CoralContainerDark = Color(0xFF5C1F10)
val CoralOnContainerDark = Color(0xFFFFDAD1)
val CoralLight = Color(0xFFD9452B)
val CoralContainerLight = Color(0xFFFFDAD3)
val CoralOnContainerLight = Color(0xFF410002)

// Dark canvas
val DarkBackground = Color(0xFF0B0C10)
val DarkOnBackground = Color(0xFFF2F3F7)
val DarkSurface = Color(0xFF0B0C10)
val DarkOnSurface = Color(0xFFF2F3F7)
val DarkSurfaceVariant = Color(0xFF23252E)
val DarkOnSurfaceVariant = Color(0xFFA2A6B5)
val DarkOutline = Color(0xFF4A4D5A)
val DarkOutlineVariant = Color(0xFF262833)   // hairline tile border
// Tonal ladder: each step is lighter than the one before, so a stock card,
// field or switch track always reads against whatever it sits on.
val DarkSurfaceDim = Color(0xFF0B0C10)
val DarkSurfaceContainerLowest = Color(0xFF060709)
val DarkSurfaceContainerLow = Color(0xFF15161C) // tiles, bottom sheets
val DarkSurfaceContainer = Color(0xFF1A1B22)    // nav bar, menus
val DarkSurfaceContainerHigh = Color(0xFF21222B) // inputs, unselected pills, dialogs
val DarkSurfaceContainerHighest = Color(0xFF282A33) // default Card, filled fields, switch tracks
val DarkSurfaceBright = Color(0xFF2F313B)
val DarkInverseSurface = Color(0xFFE6E7EC)      // snackbars
val DarkInverseOnSurface = Color(0xFF23252E)
val DarkInversePrimary = Color(0xFF1A6B1A)      // snackbar action

// Light canvas
val LightBackground = Color(0xFFF4F5F8)
val LightOnBackground = Color(0xFF15161C)
val LightSurface = Color(0xFFF4F5F8)
val LightOnSurface = Color(0xFF15161C)
val LightSurfaceVariant = Color(0xFFE2E4EB)
val LightOnSurfaceVariant = Color(0xFF5B5F6E)
val LightOutline = Color(0xFF8A8E9C)
val LightOutlineVariant = Color(0xFFE3E5EC)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFFFFFFF)
val LightSurfaceContainer = Color(0xFFEBEDF2)
val LightSurfaceContainerHigh = Color(0xFFE4E6EC)
val LightSurfaceContainerHighest = Color(0xFFFFFFFF)
val LightSurfaceDim = Color(0xFFD9DBE2)
val LightSurfaceBright = Color(0xFFF4F5F8)
val LightInverseSurface = Color(0xFF2A2C33)     // snackbars
val LightInverseOnSurface = Color(0xFFF2F3F7)
val LightInversePrimary = Volt                  // snackbar action

// Semantic accent colors — accessed via FitTrackTheme.colors, not directly.
val SuccessLight = Color(0xFF1E8E3E)
val WarningLight = Color(0xFFE8710A)
val DangerLight = Color(0xFFD93025)

val SuccessDark = Color(0xFF6DD58C)
val WarningDark = Color(0xFFFFB55A)
val DangerDark = Color(0xFFFF8A80)

// Gradient stops for hero surfaces. Text on them uses VoltInk.
val HeroGradientStart = Volt
val HeroGradientEnd = VoltDeep

// Legacy aliases kept so existing call sites that tint icons directly keep
// compiling. Prefer MaterialTheme.colorScheme roles for new code.
val Blue40 = SkyLight
val Teal40 = Color(0xFF0D9488)
val Blue80 = Sky
val BlueGrey40 = Color(0xFF5B5F6E)
val BlueGrey80 = Color(0xFFA2A6B5)
val Teal80 = Color(0xFF5EEAD4)
