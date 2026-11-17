package app.finman.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Full green colour schemes for light and dark.
 *
 * Every surface/container token is overridden explicitly. The previous theme
 * only defined 5 colours, so Material filled the rest from its default
 * purple tokens and cards / the nav pill came out violet-grey. Nothing here
 * relies on a default M3 token.
 *
 * TONAL ELEVATION — do NOT "fix" tint with `surfaceTint = Color.Transparent`.
 * M3 computes the overlay as `surfaceTint.copy(alpha).compositeOver(color)`,
 * so transparent black still lays black at 5–12% alpha and greys white
 * cards/nav. The real fix is `tonalElevation = 0.dp` on cards, nav bars and
 * surfaces (see FinDesign.kt) and separating surfaces by border/colour,
 * not elevation. `surfaceTint` is therefore left at its default (primary);
 * with tonalElevation 0 no overlay is ever applied.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF1B6B4A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA9F0CB),
    onPrimaryContainer = Color(0xFF00210F),
    secondary = Color(0xFF4E6355),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E7D9),
    onSecondaryContainer = Color(0xFF0B1F14),
    tertiary = Color(0xFF386A5A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBCECD3),
    onTertiaryContainer = Color(0xFF00211A),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFBFDF8),
    onBackground = Color(0xFF191C1A),
    surface = Color(0xFFFBFDF8),
    onSurface = Color(0xFF191C1A),
    surfaceVariant = Color(0xFFDCE5DB),
    onSurfaceVariant = Color(0xFF404943),
    surfaceDim = Color(0xFFD9DDD8),
    surfaceBright = Color(0xFFFBFDF8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F5F0),
    surfaceContainer = Color(0xFFECEFEA),
    surfaceContainerHigh = Color(0xFFE6EAE5),
    surfaceContainerHighest = Color(0xFFE0E5E0),
    outline = Color(0xFF707973),
    outlineVariant = Color(0xFFBFC9C1),
    inverseSurface = Color(0xFF2D322E),
    inverseOnSurface = Color(0xFFEFF1EC),
    inversePrimary = Color(0xFF8ED4AF),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8ED4AF),
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF00522F),
    onPrimaryContainer = Color(0xFFA9F0CB),
    secondary = Color(0xFFB8CCBE),
    onSecondary = Color(0xFF233527),
    secondaryContainer = Color(0xFF33473A),
    onSecondaryContainer = Color(0xFFD3E7D9),
    tertiary = Color(0xFFA8CDBB),
    onTertiary = Color(0xFF0B3527),
    tertiaryContainer = Color(0xFF254E3E),
    onTertiaryContainer = Color(0xFFBCECD3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1512),
    onBackground = Color(0xFFE0E4DE),
    surface = Color(0xFF0E1512),
    onSurface = Color(0xFFE0E4DE),
    surfaceVariant = Color(0xFF404943),
    onSurfaceVariant = Color(0xFFBFC9C1),
    surfaceDim = Color(0xFF090E0B),
    surfaceBright = Color(0xFF35413A),
    surfaceContainerLowest = Color(0xFF090E0B),
    surfaceContainerLow = Color(0xFF131C17),
    surfaceContainer = Color(0xFF18211B),
    surfaceContainerHigh = Color(0xFF222D26),
    surfaceContainerHighest = Color(0xFF2D3831),
    outline = Color(0xFF8A938D),
    outlineVariant = Color(0xFF404943),
    inverseSurface = Color(0xFFE0E4DE),
    inverseOnSurface = Color(0xFF191C1A),
    inversePrimary = Color(0xFF1B6B4A),
    scrim = Color(0xFF000000),
)

/**
 * Calm type scale on the default font family. No custom font file is
 * bundled; sizes/weights are the M3 defaults with slightly tighter
 * headlines so dense vault lists stay readable.
 */
private val FinTypography = Typography(
    displayLarge = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 57.sp,
        lineHeight = 64.sp, letterSpacing = (-0.25).sp,
    ),
    displayMedium = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 45.sp,
        lineHeight = 52.sp, letterSpacing = 0.sp,
    ),
    displaySmall = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 36.sp,
        lineHeight = 44.sp, letterSpacing = 0.sp,
    ),
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 32.sp,
        lineHeight = 40.sp, letterSpacing = 0.sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 28.sp,
        lineHeight = 36.sp, letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 24.sp,
        lineHeight = 32.sp, letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 22.sp,
        lineHeight = 28.sp, letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 16.sp,
        lineHeight = 24.sp, letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 16.sp,
        lineHeight = 24.sp, letterSpacing = 0.5.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.25.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.4.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.5.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 11.sp,
        lineHeight = 16.sp, letterSpacing = 0.5.sp,
    ),
)

private val FinShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Shared spacing tokens. Prefer these over literals in new code. */
object FinSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

@Composable
fun FinManTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: ThemeAccent = ThemeAccent.GREEN,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = colorSchemeFor(darkTheme, accent),
        typography = FinTypography,
        shapes = FinShapes,
        content = content
    )
}

/** Theme mode: follow the system, or force light / dark. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Accent colour. Only the four primary tokens change; the rest of the
 *  green base scheme (surfaces, containers, text) is untouched.
 *  The first three entries must keep their names and order: stored
 *  preferences save the enum name, so renaming/reordering them would
 *  break existing installs. */
enum class ThemeAccent { GREEN, BLUE, PLUM, TEAL, AMBER, CORAL, VIOLET, PINK }

data class ThemeSettings(val mode: ThemeMode, val accent: ThemeAccent)

/**
 * Persists the theme choice (SharedPreferences "finman_theme") and exposes
 * it as a StateFlow MainActivity collects to drive [FinManTheme].
 * The flow is created on first access from the stored prefs.
 */
object ThemePrefs {
    private const val PREFS = "finman_theme"
    private const val KEY_MODE = "mode"
    private const val KEY_ACCENT = "accent"

    @Volatile
    private var flowRef: MutableStateFlow<ThemeSettings>? = null

    fun flow(context: Context): StateFlow<ThemeSettings> {
        flowRef?.let { return it.asStateFlow() }
        synchronized(this) {
            flowRef?.let { return it.asStateFlow() }
            val flow = MutableStateFlow(snapshot(context.applicationContext))
            flowRef = flow
            return flow.asStateFlow()
        }
    }

    fun snapshot(context: Context): ThemeSettings {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mode = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_MODE, null) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
        val accent = runCatching {
            ThemeAccent.valueOf(prefs.getString(KEY_ACCENT, null) ?: ThemeAccent.GREEN.name)
        }.getOrDefault(ThemeAccent.GREEN)
        return ThemeSettings(mode, accent)
    }

    fun setMode(context: Context, mode: ThemeMode) {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode.name).apply()
        flowRef?.value = snapshot(appContext)
    }

    fun setAccent(context: Context, accent: ThemeAccent) {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACCENT, accent.name).apply()
        flowRef?.value = snapshot(appContext)
    }
}

/**
 * The accent's primary colour for the given mode. [colorSchemeFor] uses
 * this for `primary` (and the opposite mode's value for `inversePrimary`),
 * so a swatch built from this can never drift from the theme itself.
 * Light primaries are deep tones (white text reads on them); dark
 * primaries are light tints (they read on the dark background).
 */
fun themeAccentColor(accent: ThemeAccent, darkTheme: Boolean): Color = when (accent) {
    ThemeAccent.GREEN -> if (darkTheme) Color(0xFF8ED4AF) else Color(0xFF1B6B4A)
    ThemeAccent.BLUE -> if (darkTheme) Color(0xFF90CAF9) else Color(0xFF1565C0)
    ThemeAccent.PLUM -> if (darkTheme) Color(0xFFD0BCFF) else Color(0xFF6A3D9A)
    ThemeAccent.TEAL -> if (darkTheme) Color(0xFF4CDADA) else Color(0xFF00696D)
    ThemeAccent.AMBER -> if (darkTheme) Color(0xFFFFB951) else Color(0xFF7A5900)
    ThemeAccent.CORAL -> if (darkTheme) Color(0xFFFFB4A3) else Color(0xFF8F2D1F)
    ThemeAccent.VIOLET -> if (darkTheme) Color(0xFFC8C2FF) else Color(0xFF5A4FCF)
    ThemeAccent.PINK -> if (darkTheme) Color(0xFFFFB0D0) else Color(0xFF8E2C68)
}

/** Display label for an accent, e.g. for the Settings swatch picker. */
fun themeAccentLabel(accent: ThemeAccent): String = when (accent) {
    ThemeAccent.GREEN -> "Green"
    ThemeAccent.BLUE -> "Blue"
    ThemeAccent.PLUM -> "Plum"
    ThemeAccent.TEAL -> "Teal"
    ThemeAccent.AMBER -> "Amber"
    ThemeAccent.CORAL -> "Coral"
    ThemeAccent.VIOLET -> "Violet"
    ThemeAccent.PINK -> "Pink"
}

/**
 * Base green scheme with the accent tokens overridden. GREEN is the
 * current scheme verbatim; every other accent swaps primary,
 * primaryContainer, onPrimaryContainer and inversePrimary. Containers
 * follow the M3 tonal steps (light: pale container / near-black text;
 * dark: deep container / pale text) so the text always contrasts.
 */
private fun colorSchemeFor(darkTheme: Boolean, accent: ThemeAccent): ColorScheme {
    val base = if (darkTheme) DarkColors else LightColors
    if (accent == ThemeAccent.GREEN) return base
    val (primaryContainer, onPrimaryContainer) = when (accent) {
        ThemeAccent.GREEN -> Color(0xFFA9F0CB) to Color(0xFF00210F) // unreachable, GREEN returns above
        ThemeAccent.BLUE -> if (darkTheme) {
            Color(0xFF0D47A1) to Color(0xFFBBDEFB)
        } else {
            Color(0xFFBBDEFB) to Color(0xFF001D35)
        }
        ThemeAccent.PLUM -> if (darkTheme) {
            Color(0xFF4A148C) to Color(0xFFE9D5FF)
        } else {
            Color(0xFFE9D5FF) to Color(0xFF2A0A4A)
        }
        ThemeAccent.TEAL -> if (darkTheme) {
            Color(0xFF004F52) to Color(0xFF6FF7F6)
        } else {
            Color(0xFF6FF7F6) to Color(0xFF002020)
        }
        ThemeAccent.AMBER -> if (darkTheme) {
            Color(0xFF5C4300) to Color(0xFFFFDE9E)
        } else {
            Color(0xFFFFDE9E) to Color(0xFF261900)
        }
        ThemeAccent.CORAL -> if (darkTheme) {
            Color(0xFF5F1B11) to Color(0xFFFFDAD2)
        } else {
            Color(0xFFFFDAD2) to Color(0xFF3A0A04)
        }
        ThemeAccent.VIOLET -> if (darkTheme) {
            Color(0xFF40359E) to Color(0xFFE3DFFF)
        } else {
            Color(0xFFE3DFFF) to Color(0xFF1B0F5E)
        }
        ThemeAccent.PINK -> if (darkTheme) {
            Color(0xFF5F2B47) to Color(0xFFFFD8E8)
        } else {
            Color(0xFFFFD8E8) to Color(0xFF3D0026)
        }
    }
    return base.copy(
        primary = themeAccentColor(accent, darkTheme),
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = themeAccentColor(accent, !darkTheme),
    )
}
