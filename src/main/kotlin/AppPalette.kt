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
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * The app's default colours, used when no custom theme colour is chosen:
 * the two colours of the icon (app_icon.svg). Material tonal roles with the
 * headphones' deep indigo as primary (HCT hue 293, chroma 36; the dark
 * primaryContainer is the icon's #473F72), the light blue of the shape as
 * secondary (hue 248, chroma 24; the dark secondary is close to #B8D3F0), a
 * stronger blue of the same hue as tertiary (chroma 36), and near-neutral
 * surfaces between the two hues (hue 270, chroma 6, variants 12).
 */
val WfasDarkColors = darkColorScheme(
    primary = Color(0xFFC9BFFF),
    onPrimary = Color(0xFF31285F),
    primaryContainer = Color(0xFF473F77),
    onPrimaryContainer = Color(0xFFE5DEFF),
    inversePrimary = Color(0xFF5F5790),
    secondary = Color(0xFFAEC9E6),
    onSecondary = Color(0xFF17324A),
    secondaryContainer = Color(0xFF2F4961),
    onSecondaryContainer = Color(0xFFCEE5FF),
    tertiary = Color(0xFF9BCBFA),
    onTertiary = Color(0xFF003353),
    tertiaryContainer = Color(0xFF0D4A73),
    onTertiaryContainer = Color(0xFFCEE5FF),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF424654),
    onSurfaceVariant = Color(0xFFC3C6D6),
    surfaceContainerLowest = Color(0xFF0D0E13),
    surfaceContainerLow = Color(0xFF1A1B21),
    surfaceContainer = Color(0xFF1E1F25),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33343A),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = Color(0xFF2F3036),
    outline = Color(0xFF8D909F),
    outlineVariant = Color(0xFF424654),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

val WfasLightColors = lightColorScheme(
    primary = Color(0xFF5F5790),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5DEFF),
    onPrimaryContainer = Color(0xFF473F77),
    inversePrimary = Color(0xFFC9BFFF),
    secondary = Color(0xFF47617A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEE5FF),
    onSecondaryContainer = Color(0xFF2F4961),
    tertiary = Color(0xFF2F628C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCEE5FF),
    onTertiaryContainer = Color(0xFF0D4A73),
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF1A1B21),
    surface = Color(0xFFFAF8FF),
    onSurface = Color(0xFF1A1B21),
    surfaceVariant = Color(0xFFDFE2F2),
    onSurfaceVariant = Color(0xFF424654),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F3FA),
    surfaceContainer = Color(0xFFEEEDF4),
    surfaceContainerHigh = Color(0xFFE8E7EF),
    surfaceContainerHighest = Color(0xFFE2E2E9),
    inverseSurface = Color(0xFF2F3036),
    inverseOnSurface = Color(0xFFF1F0F7),
    outline = Color(0xFF737785),
    outlineVariant = Color(0xFFC3C6D6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A)
)
