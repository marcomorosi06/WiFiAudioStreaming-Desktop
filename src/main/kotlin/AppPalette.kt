/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * The app's default colours, used when no custom theme colour is chosen:
 * the two colours of the icon (app_icon.svg), the light blue of the shape
 * (#B8D3F0, HCT hue 248) and the deep indigo of the headphones (#473F72,
 * hue 293). The light blue leads: it is the primary (tone 80 in the dark
 * theme, close to the icon itself; tone 40 in the light one, for contrast
 * on white). The primary container is the icon as drawn: in the light theme
 * the light blue with indigo on it, in the dark theme the indigo with light
 * blue on it. The secondary is the indigo's family, the tertiary a periwinkle
 * between the two, and the surfaces a cool grey leaning towards both (hue
 * 262). Every pair of a colour and its "on" colour has a contrast of 6:1 or
 * more.
 */
val WfasDarkColors = darkColorScheme(
    primary = Color(0xFFA5CAF0),
    onPrimary = Color(0xFF033352),
    primaryContainer = Color(0xFF473F72),
    onPrimaryContainer = Color(0xFFB8D3F0),
    inversePrimary = Color(0xFF3C6283),
    secondary = Color(0xFFC9C1ED),
    onSecondary = Color(0xFF312C4F),
    secondaryContainer = Color(0xFF484267),
    onSecondaryContainer = Color(0xFFE6DEFF),
    tertiary = Color(0xFFB6C5F5),
    onTertiary = Color(0xFF1F2F56),
    tertiaryContainer = Color(0xFF36466E),
    onTertiaryContainer = Color(0xFFDAE2FF),
    background = Color(0xFF111319),
    onBackground = Color(0xFFE1E2EA),
    surface = Color(0xFF111319),
    onSurface = Color(0xFFE1E2EA),
    surfaceVariant = Color(0xFF414753),
    onSurfaceVariant = Color(0xFFC1C6D6),
    surfaceContainerLowest = Color(0xFF0B0E14),
    surfaceContainerLow = Color(0xFF191C21),
    surfaceContainer = Color(0xFF1D2025),
    surfaceContainerHigh = Color(0xFF272A30),
    surfaceContainerHighest = Color(0xFF32353B),
    inverseSurface = Color(0xFFE1E2EA),
    inverseOnSurface = Color(0xFF2E3037),
    outline = Color(0xFF8B919F),
    outlineVariant = Color(0xFF414753),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

val WfasLightColors = lightColorScheme(
    primary = Color(0xFF3C6283),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB8D3F0),
    onPrimaryContainer = Color(0xFF473F72),
    inversePrimary = Color(0xFFA5CAF0),
    secondary = Color(0xFF605980),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6DEFF),
    onSecondaryContainer = Color(0xFF484267),
    tertiary = Color(0xFF4E5D87),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDAE2FF),
    onTertiaryContainer = Color(0xFF36466E),
    background = Color(0xFFF9F9FF),
    onBackground = Color(0xFF191C21),
    surface = Color(0xFFF9F9FF),
    onSurface = Color(0xFF191C21),
    surfaceVariant = Color(0xFFDDE2F2),
    onSurfaceVariant = Color(0xFF414753),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F3FB),
    surfaceContainer = Color(0xFFECEDF6),
    surfaceContainerHigh = Color(0xFFE7E8F0),
    surfaceContainerHighest = Color(0xFFE1E2EA),
    inverseSurface = Color(0xFF2E3037),
    inverseOnSurface = Color(0xFFEFF0F8),
    outline = Color(0xFF717785),
    outlineVariant = Color(0xFFC1C6D6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A)
)

/**
 * Black and white: only greys, with pure black (#000000) as the page of the
 * dark theme and pure white of the light one; the strong colour is white on
 * black (black on white), containers are steps of grey. It goes over the
 * theme colour and the Material colours. Errors stay red: they must not be
 * missed. Every colour and its "on" colour have a contrast of 7:1 or more,
 * outlines 4.5:1 on the page.
 */
val WfasMonoDark = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF333333),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF3A3A3A),
    secondary = Color(0xFFD4D4D4),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF2A2A2A),
    onSecondaryContainer = Color(0xFFEDEDED),
    tertiary = Color(0xFFBDBDBD),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF242424),
    onTertiaryContainer = Color(0xFFE3E3E3),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1F1F1F),
    onSurfaceVariant = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    surfaceContainerHighest = Color(0xFF262626),
    inverseSurface = Color(0xFFEDEDED),
    inverseOnSurface = Color(0xFF141414),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF3D3D3D),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

val WfasMonoLight = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E0E0),
    onPrimaryContainer = Color(0xFF000000),
    inversePrimary = Color(0xFFD4D4D4),
    secondary = Color(0xFF3B3B3B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEBEBEB),
    onSecondaryContainer = Color(0xFF1A1A1A),
    tertiary = Color(0xFF575757),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF0F0F0),
    onTertiaryContainer = Color(0xFF1F1F1F),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFE6E6E6),
    onSurfaceVariant = Color(0xFF424242),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerHigh = Color(0xFFEAEAEA),
    surfaceContainerHighest = Color(0xFFE2E2E2),
    inverseSurface = Color(0xFF1F1F1F),
    inverseOnSurface = Color(0xFFF2F2F2),
    outline = Color(0xFF707070),
    outlineVariant = Color(0xFFC4C4C4),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A)
)

/** The light blue of the icon's shape. */
val IconBlue = Color(0xFFB8D3F0)

/** The deep indigo of the icon's headphones. */
val IconIndigo = Color(0xFF473F72)

/**
 * The colours of the app's mark where the window draws it (the rail, the
 * welcome): its [shape] and its [ink]. With the default colours it is the
 * icon as it is, light blue with indigo, in both themes; with a custom theme
 * colour it takes that theme's primary container.
 */
class AppMark(val shape: Color, val ink: Color)

val LocalAppMark = staticCompositionLocalOf { AppMark(IconBlue, IconIndigo) }

