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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.finman.designsystem.R
import com.valentinilk.shimmer.LocalShimmerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Neutral colour schemes for light, dark and deep black.
 *
 * Shared design language (motion, shimmer, typography, shapes, tokens):
 * see ~/workspace/DESIGN_LANGUAGE.md — it is the single source of truth
 * and FinFolio implements the same values.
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
    primary = Color(0xFF4F7A63),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEBE0),
    onPrimaryContainer = Color(0xFF1E332A),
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
    inversePrimary = Color(0xFFA8CDB4),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA8CDB4),
    onPrimary = Color(0xFF1E332A),
    primaryContainer = Color(0xFF2E4A3A),
    onPrimaryContainer = Color(0xFFDCEBE0),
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
    inversePrimary = Color(0xFF4F7A63),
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
    primary = Color(0xFFA8CDB4),
    onPrimary = Color(0xFF1E332A),
    primaryContainer = Color(0xFF2E4A3A),
    onPrimaryContainer = Color(0xFFDCEBE0),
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
    inversePrimary = Color(0xFF4F7A63),
    scrim = Color(0xFF000000),
)

/**
 * Inter, the app's typeface — the same family FinFolio bundles (OFL
 * licence, files in res/font). Weights Regular / Medium / SemiBold /
 * Bold / ExtraBold, mirroring FinfolioTheme.kt's definition.
 */
private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

/**
 * Calm type scale in Inter. Sizes, line-heights and weights are the M3
 * defaults with slightly tighter headlines so dense vault lists stay
 * readable; only the family changed (was the system font).
 */
private val FinTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 57.sp,
        lineHeight = 64.sp, letterSpacing = (-0.25).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 45.sp,
        lineHeight = 52.sp, letterSpacing = 0.sp,
    ),
    displaySmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 36.sp,
        lineHeight = 44.sp, letterSpacing = 0.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 32.sp,
        lineHeight = 40.sp, letterSpacing = 0.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 28.sp,
        lineHeight = 36.sp, letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 24.sp,
        lineHeight = 32.sp, letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 22.sp,
        lineHeight = 28.sp, letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium, fontSize = 16.sp,
        lineHeight = 24.sp, letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 16.sp,
        lineHeight = 24.sp, letterSpacing = 0.5.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.25.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Normal, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.4.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.5.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Inter,
        fontWeight = FontWeight.Medium, fontSize = 11.sp,
        lineHeight = 16.sp, letterSpacing = 0.5.sp,
    ),
)

private val FinShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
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
        content = {
            // Shared shimmer theme (DESIGN_LANGUAGE.md §3): every
            // Modifier.shimmer() below this point uses it.
            CompositionLocalProvider(LocalShimmerTheme provides SharedShimmerTheme) {
                content()
            }
        },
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
 * Round 7: all accents are muted matte/pastel tones — soft, desaturated,
 * low-glare — instead of the old saturated primaries. Light primaries are
 * muted mid-tones (white text still reads on them, ~4.5:1 or better);
 * dark primaries are soft pastel tints.
 */
fun themeAccentColor(accent: ThemeAccent, darkTheme: Boolean): Color = when (accent) {
    ThemeAccent.GREEN -> if (darkTheme) Color(0xFFA8CDB4) else Color(0xFF4F7A63)
    ThemeAccent.BLUE -> if (darkTheme) Color(0xFFA9C6DE) else Color(0xFF52779E)
    ThemeAccent.PLUM -> if (darkTheme) Color(0xFFCDB2DA) else Color(0xFF7D5E8C)
    ThemeAccent.TEAL -> if (darkTheme) Color(0xFFA3CCC8) else Color(0xFF4E7D7A)
    ThemeAccent.AMBER -> if (darkTheme) Color(0xFFD9BE8C) else Color(0xFF8A6D3B)
    ThemeAccent.CORAL -> if (darkTheme) Color(0xFFDDB3A4) else Color(0xFF9A5B4A)
    ThemeAccent.VIOLET -> if (darkTheme) Color(0xFFC2BBDD) else Color(0xFF6B6394)
    ThemeAccent.PINK -> if (darkTheme) Color(0xFFD6AFBE) else Color(0xFF96687C)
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
            Color(0xFFDCEBE0),
            Color(0xFF1E332A),
            Color(0xFF1E332A),
        ) // unreachable, GREEN returns above
        ThemeAccent.BLUE -> if (darkTheme) {
            Triple(Color(0xFF2F4557), Color(0xFFDCE8F2), Color(0xFF1F3448))
        } else {
            Triple(Color(0xFFDCE8F2), Color(0xFF1F3448), Color(0xFFFFFFFF))
        }
        ThemeAccent.PLUM -> if (darkTheme) {
            Triple(Color(0xFF463152), Color(0xFFEADFF0), Color(0xFF35203F))
        } else {
            Triple(Color(0xFFEADFF0), Color(0xFF35203F), Color(0xFFFFFFFF))
        }
        ThemeAccent.TEAL -> if (darkTheme) {
            Triple(Color(0xFF2C4845), Color(0xFFD9EAE7), Color(0xFF1C3331))
        } else {
            Triple(Color(0xFFD9EAE7), Color(0xFF1C3331), Color(0xFFFFFFFF))
        }
        ThemeAccent.AMBER -> if (darkTheme) {
            Triple(Color(0xFF4D3F22), Color(0xFFF0E6CF), Color(0xFF3A2E15))
        } else {
            Triple(Color(0xFFF0E6CF), Color(0xFF3A2E15), Color(0xFFFFFFFF))
        }
        ThemeAccent.CORAL -> if (darkTheme) {
            Triple(Color(0xFF513228), Color(0xFFF2DDD4), Color(0xFF3D231B))
        } else {
            Triple(Color(0xFFF2DDD4), Color(0xFF3D231B), Color(0xFFFFFFFF))
        }
        ThemeAccent.VIOLET -> if (darkTheme) {
            Triple(Color(0xFF3E3854), Color(0xFFE4E0F2), Color(0xFF2A2544))
        } else {
            Triple(Color(0xFFE4E0F2), Color(0xFF2A2544), Color(0xFFFFFFFF))
        }
        ThemeAccent.PINK -> if (darkTheme) {
            Triple(Color(0xFF4F3542), Color(0xFFF0DCE4), Color(0xFF3B2430))
        } else {
            Triple(Color(0xFFF0DCE4), Color(0xFF3B2430), Color(0xFFFFFFFF))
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
