@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.finman.designsystem.R
import com.valentinilk.shimmer.LocalShimmerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fresh FinVault palette (2026-11 redesign): warm paper surfaces with an
 * emerald accent. Light scheme tokens:
 *   background #FBFBF8 (warm off-white), surface #FEFEFC (cards/tab bar),
 *   ink #15170F (onBackground/onSurface), ink2 #5B6053 (onSurfaceVariant),
 *   hairline #E9E7DD (outlineVariant), fill/pill #F1F2EC (surfaceVariant),
 *   emerald primary #0E5C40, chip-hi primaryContainer #DCEFE3.
 * Nudge/amber tokens are exposed via [nudgeBg]/[nudgeText].
 *
 * Dark and Deep Black schemes keep their neutral-grey structure; only the
 * GREEN accent family moved to the new emerald.
 *
 * TONAL ELEVATION — do NOT "fix" tint with `surfaceTint = Color.Transparent`.
 * M3 computes the overlay as `surfaceTint.copy(alpha).compositeOver(color)`,
 * so transparent black still lays black at 5-12% alpha and greys white
 * cards/nav. The real fix is `tonalElevation = 0.dp` on cards, nav bars and
 * surfaces and separating surfaces by border/colour, not elevation.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF0E5C40),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEFE3),
    onPrimaryContainer = Color(0xFF0C3D2B),
    secondary = Color(0xFF5B6053),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDF2EC),
    onSecondaryContainer = Color(0xFF22261E),
    tertiary = Color(0xFF5B6053),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEDF2EC),
    onTertiaryContainer = Color(0xFF22261E),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFBFBF8),
    onBackground = Color(0xFF15170F),
    surface = Color(0xFFFEFEFC),
    onSurface = Color(0xFF15170F),
    surfaceVariant = Color(0xFFF1F2EC),
    onSurfaceVariant = Color(0xFF5B6053),
    surfaceDim = Color(0xFFE9E7DD),
    surfaceBright = Color(0xFFFEFEFC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F2),
    surfaceContainer = Color(0xFFF1F2EC),
    surfaceContainerHigh = Color(0xFFEBEDE4),
    surfaceContainerHighest = Color(0xFFE5E7DC),
    outline = Color(0xFF8A8F80),
    outlineVariant = Color(0xFFE9E7DD),
    inverseSurface = Color(0xFF2A2D24),
    inverseOnSurface = Color(0xFFF1F2EC),
    inversePrimary = Color(0xFF8CC7A9),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8CC7A9),
    onPrimary = Color(0xFF0C3D2B),
    primaryContainer = Color(0xFF1B4534),
    onPrimaryContainer = Color(0xFFDCEFE3),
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
    surfaceVariant = Color(0xFF2E2E2E),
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
    inversePrimary = Color(0xFF0E5C40),
    scrim = Color(0xFF000000),
)

/**
 * Deep Black (AMOLED) scheme: pure-black background/surface with the
 * containers lifted just enough to stay readable and separable, and
 * outlines bright enough that hairline borders stay visible.
 */
private val DeepBlackColors = darkColorScheme(
    primary = Color(0xFF8CC7A9),
    onPrimary = Color(0xFF0C3D2B),
    primaryContainer = Color(0xFF1B4534),
    onPrimaryContainer = Color(0xFFDCEFE3),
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
    inversePrimary = Color(0xFF0E5C40),
    scrim = Color(0xFF000000),
)

/**
 * Test hook: Robolectric cannot load the bundled variable fonts
 * ("Font resource ID could not be retrieved"), so screenshot tests
 * install fallback families through these overrides. Null on device.
 * Values are read at composition time through the getters below.
 */
var finFontOverrideSans: FontFamily? = null
var finFontOverrideMono: FontFamily? = null

/**
 * Instrument Sans, bundled as a single variable TTF (OFL, res/font).
 * Weights are applied through the wght variation axis, which needs
 * API 26+ (the app's minSdk); below that the default instance renders.
 */
private val InstrumentSansReal = FontFamily(
    Font(R.font.instrument_sans, FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.instrument_sans, FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.instrument_sans, FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.instrument_sans, FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

private val InstrumentSans: FontFamily
    get() = finFontOverrideSans ?: InstrumentSansReal

private val FinMonoFamilyReal = FontFamily(
    Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
)

/** IBM Plex Mono for secrets: card numbers, CVV, PINs, passwords. */
val FinMonoFamily: FontFamily
    get() = finFontOverrideMono ?: FinMonoFamilyReal

/** Type scale in Instrument Sans. Display/headline styles are the big
 *  screen titles of the fresh design; body styles stay close to M3. */
private val FinTypography: Typography
    get() = Typography(
    displayLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Bold, fontSize = 40.sp,
        lineHeight = 46.sp, letterSpacing = (-0.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Bold, fontSize = 34.sp,
        lineHeight = 40.sp, letterSpacing = (-0.4).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Bold, fontSize = 30.sp,
        lineHeight = 36.sp, letterSpacing = (-0.3).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Bold, fontSize = 28.sp,
        lineHeight = 34.sp, letterSpacing = (-0.2).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Bold, fontSize = 24.sp,
        lineHeight = 30.sp, letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Bold, fontSize = 20.sp,
        lineHeight = 26.sp, letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Bold, fontSize = 18.sp,
        lineHeight = 24.sp, letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
        lineHeight = 22.sp, letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Normal, fontSize = 16.sp,
        lineHeight = 24.sp, letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Normal, fontSize = 14.sp,
        lineHeight = 20.sp, letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Normal, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
        lineHeight = 20.sp, letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Medium, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.Medium, fontSize = 11.sp,
        lineHeight = 15.sp, letterSpacing = 0.sp,
    ),
)

/** Fresh shapes: cards 24, chips/fields 16, pills fully rounded. */
private val FinShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Shared spacing tokens. Prefer these over literals in new code. */
object FinSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

/** Nudge/amber card background (Home security nudge). Follows the theme. */
@Composable
fun nudgeBg(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFFFBEFD2) else Color(0xFF3A2E15)

/** Nudge/amber card foreground (title/body text and icons). */
@Composable
fun nudgeText(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFF8A6A14) else Color(0xFFE8D5A8)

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
    ThemeAccent.GREEN -> if (darkTheme) Color(0xFF8CC7A9) else Color(0xFF0E5C40)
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
            Color(0xFFDCEFE3),
            Color(0xFF0C3D2B),
            Color(0xFF0C3D2B),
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
