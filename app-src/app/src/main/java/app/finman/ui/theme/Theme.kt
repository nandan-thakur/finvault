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
 * Neutral colour schemes for light, dark and deep black.
 *
 * Surfaces, backgrounds, containers, outlines and secondary/tertiary
 * tokens are NEUTRAL GREY (R == G == B) in every scheme and are shared
 * by all 8 accents — no accent seeds them. Only the primary family
 * (primary / primaryContainer / onPrimaryContainer / inversePrimary)
 * changes with the accent, so switching accents recolours buttons,
 * selected states, highlights and the FAB, and never the background
 * or card tint.
 *
 * This is the fix for the reported bug ("UI keeps its greenish tint
 * no matter which accent is picked"): the old schemes were green-seeded
 * end to end — light background/surface #FBFDF8, dark background/surface
 * #0E1512, green-grey containers (#F2F5F0…#E0E5E0 light, #131C17…#2D3831
 * dark), green secondary/tertiary — and [colorSchemeFor] only overrode
 * the four primary tokens for non-green accents. So picking Blue changed
 * the buttons but the background, cards and secondary text stayed green.
 * Tonal elevation was NOT a contributor: every surface already sets
 * `tonalElevation = 0.dp`, so no surfaceTint overlay is ever applied.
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
    secondary = Color(0xFF5A5A5A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0E0E0),
    onSecondaryContainer = Color(0xFF1A1A1A),
    tertiary = Color(0xFF616161),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE5E5E5),
    onTertiaryContainer = Color(0xFF1F1F1F),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFCFCFC),
    onBackground = Color(0xFF1A1A1A),
    surface = Color(0xFFFCFCFC),
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFE0E0E0),
    onSurfaceVariant = Color(0xFF444444),
    surfaceDim = Color(0xFFDADADA),
    surfaceBright = Color(0xFFFCFCFC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F5F5),
    surfaceContainer = Color(0xFFEFEFEF),
    surfaceContainerHigh = Color(0xFFE9E9E9),
    surfaceContainerHighest = Color(0xFFE3E3E3),
    outline = Color(0xFF737373),
    outlineVariant = Color(0xFFC6C6C6),
    inverseSurface = Color(0xFF2E2E2E),
    inverseOnSurface = Color(0xFFF1F1F1),
    inversePrimary = Color(0xFF8ED4AF),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8ED4AF),
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF00522F),
    onPrimaryContainer = Color(0xFFA9F0CB),
    secondary = Color(0xFFC0C0C0),
    onSecondary = Color(0xFF262626),
    secondaryContainer = Color(0xFF383838),
    onSecondaryContainer = Color(0xFFE0E0E0),
    tertiary = Color(0xFFBDBDBD),
    onTertiary = Color(0xFF242424),
    tertiaryContainer = Color(0xFF333333),
    onTertiaryContainer = Color(0xFFE5E5E5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF121212),
    onBackground = Color(0xFFE3E3E3),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFE3E3E3),
    surfaceVariant = Color(0xFF444444),
    onSurfaceVariant = Color(0xFFC6C6C6),
    surfaceDim = Color(0xFF0B0B0B),
    surfaceBright = Color(0xFF383838),
    surfaceContainerLowest = Color(0xFF0B0B0B),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF1F1F1F),
    surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF353535),
    outline = Color(0xFF8E8E8E),
    outlineVariant = Color(0xFF444444),
    inverseSurface = Color(0xFFE3E3E3),
    inverseOnSurface = Color(0xFF1A1A1A),
    inversePrimary = Color(0xFF1B6B4A),
    scrim = Color(0xFF000000),
)

/**
 * Deep Black (AMOLED) scheme: pure-black background/surface with the
 * containers lifted just enough to stay readable and separable, and
 * outlines bright enough that hairline borders stay visible. Primary
 * family is the same as Dark (GREEN values shown here; [colorSchemeFor]
 * overrides them per accent). Secondary/tertiary stay neutral grey,
 * like the other schemes.
 */
private val DeepBlackColors = darkColorScheme(
    primary = Color(0xFF8ED4AF),
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF00522F),
    onPrimaryContainer = Color(0xFFA9F0CB),
    secondary = Color(0xFFC6C6C6),
    onSecondary = Color(0xFF1A1A1A),
    secondaryContainer = Color(0xFF242424),
    onSecondaryContainer = Color(0xFFE2E2E2),
    tertiary = Color(0xFFC0C0C0),
    onTertiary = Color(0xFF1A1A1A),
    tertiaryContainer = Color(0xFF202020),
    onTertiaryContainer = Color(0xFFE6E6E6),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF000000),
    onBackground = Color(0xFFE8E8E8),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFE8E8E8),
    surfaceVariant = Color(0xFF2E2E2E),
    onSurfaceVariant = Color(0xFFC9C9C9),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2A2A),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1E1E1E),
    surfaceContainerHighest = Color(0xFF2A2A2A),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF333333),
    inverseSurface = Color(0xFFE8E8E8),
    inverseOnSurface = Color(0xFF111111),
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
    /** True to use the pure-black Deep Black scheme instead of the grey Dark one. */
    deepBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = colorSchemeFor(darkTheme, deepBlack, accent),
        typography = FinTypography,
        shapes = FinShapes,
        content = content
    )
}

/**
 * Theme mode: follow the system, or force light / dark / deep black.
 * SYSTEM follows the phone: light → Light theme, dark → Deep Black.
 * DARK is the grey-ish dark theme; DEEP_BLACK is pure-black (AMOLED).
 * The new entry is appended last: [ThemePrefs] stores the enum NAME, so
 * existing stored values (SYSTEM/LIGHT/DARK) keep their meaning.
 */
enum class ThemeMode { SYSTEM, LIGHT, DARK, DEEP_BLACK }

/** True when this mode shows a dark UI (Dark or Deep Black, or System on a dark phone). */
fun ThemeMode.isEffectivelyDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.DEEP_BLACK -> true
}

/** True when this mode shows the Deep Black scheme (forced, or System on a dark phone). */
fun ThemeMode.isDeepBlack(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> false
    ThemeMode.DEEP_BLACK -> true
}

/** Display label for a theme mode, e.g. for the Settings radio list. */
fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
    ThemeMode.DEEP_BLACK -> "Deep Black"
}

/** Accent colour. Only the primary-family tokens change; the rest of the
 *  neutral base scheme (surfaces, containers, text) is untouched.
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
 * Neutral base scheme with the accent tokens overridden. GREEN is the
 * base scheme verbatim; every other accent swaps primary,
 * primaryContainer, onPrimaryContainer and inversePrimary. Containers
 * follow the M3 tonal steps (light: pale container / near-black text;
 * dark: deep container / pale text) so the text always contrasts.
 * Surfaces/backgrounds are never touched here — they are neutral in all
 * three base schemes, so no accent can tint them. Deep Black counts as
 * dark for the accent containers.
 */
private fun colorSchemeFor(darkTheme: Boolean, deepBlack: Boolean, accent: ThemeAccent): ColorScheme {
    val base = when {
        deepBlack -> DeepBlackColors
        darkTheme -> DarkColors
        else -> LightColors
    }
    if (accent == ThemeAccent.GREEN) return base
    // onPrimary is also primary-family: in dark themes the base value is
    // the GREEN dark tone (#003825), which would leave dark-green button
    // text on a blue/plum/… primary. Dark onPrimary is therefore the
    // accent's own darkest tone (the same value as the light
    // onPrimaryContainer); light onPrimary is white for every accent.
    val (primaryContainer, onPrimaryContainer, onPrimary) = when (accent) {
        ThemeAccent.GREEN -> Triple(
            Color(0xFFA9F0CB),
            Color(0xFF00210F),
            Color(0xFF003825),
        ) // unreachable, GREEN returns above
        ThemeAccent.BLUE -> if (darkTheme) {
            Triple(Color(0xFF0D47A1), Color(0xFFBBDEFB), Color(0xFF001D35))
        } else {
            Triple(Color(0xFFBBDEFB), Color(0xFF001D35), Color(0xFFFFFFFF))
        }
        ThemeAccent.PLUM -> if (darkTheme) {
            Triple(Color(0xFF4A148C), Color(0xFFE9D5FF), Color(0xFF2A0A4A))
        } else {
            Triple(Color(0xFFE9D5FF), Color(0xFF2A0A4A), Color(0xFFFFFFFF))
        }
        ThemeAccent.TEAL -> if (darkTheme) {
            Triple(Color(0xFF004F52), Color(0xFF6FF7F6), Color(0xFF002020))
        } else {
            Triple(Color(0xFF6FF7F6), Color(0xFF002020), Color(0xFFFFFFFF))
        }
        ThemeAccent.AMBER -> if (darkTheme) {
            Triple(Color(0xFF5C4300), Color(0xFFFFDE9E), Color(0xFF261900))
        } else {
            Triple(Color(0xFFFFDE9E), Color(0xFF261900), Color(0xFFFFFFFF))
        }
        ThemeAccent.CORAL -> if (darkTheme) {
            Triple(Color(0xFF5F1B11), Color(0xFFFFDAD2), Color(0xFF3A0A04))
        } else {
            Triple(Color(0xFFFFDAD2), Color(0xFF3A0A04), Color(0xFFFFFFFF))
        }
        ThemeAccent.VIOLET -> if (darkTheme) {
            Triple(Color(0xFF40359E), Color(0xFFE3DFFF), Color(0xFF1B0F5E))
        } else {
            Triple(Color(0xFFE3DFFF), Color(0xFF1B0F5E), Color(0xFFFFFFFF))
        }
        ThemeAccent.PINK -> if (darkTheme) {
            Triple(Color(0xFF5F2B47), Color(0xFFFFD8E8), Color(0xFF3D0026))
        } else {
            Triple(Color(0xFFFFD8E8), Color(0xFF3D0026), Color(0xFFFFFFFF))
        }
    }
    return base.copy(
        primary = themeAccentColor(accent, darkTheme),
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = themeAccentColor(accent, !darkTheme),
    )
}
