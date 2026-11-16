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
 *  green base scheme (surfaces, containers, text) is untouched. */
enum class ThemeAccent { GREEN, BLUE, PLUM }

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
 * Base green scheme with the accent tokens overridden. GREEN is the
 * current scheme verbatim; BLUE / PLUM only swap primary,
 * primaryContainer, onPrimaryContainer and inversePrimary.
 */
private fun colorSchemeFor(darkTheme: Boolean, accent: ThemeAccent): ColorScheme {
    val base = if (darkTheme) DarkColors else LightColors
    return when (accent) {
        ThemeAccent.GREEN -> base
        ThemeAccent.BLUE -> if (darkTheme) {
            base.copy(
                primary = Color(0xFF90CAF9),
                primaryContainer = Color(0xFF0D47A1),
                onPrimaryContainer = Color(0xFFBBDEFB),
                inversePrimary = Color(0xFF1565C0),
            )
        } else {
            base.copy(
                primary = Color(0xFF1565C0),
                primaryContainer = Color(0xFFBBDEFB),
                onPrimaryContainer = Color(0xFF001D35),
                inversePrimary = Color(0xFF90CAF9),
            )
        }
        ThemeAccent.PLUM -> if (darkTheme) {
            base.copy(
                primary = Color(0xFFD0BCFF),
                primaryContainer = Color(0xFF4A148C),
                onPrimaryContainer = Color(0xFFE9D5FF),
                inversePrimary = Color(0xFF6A3D9A),
            )
        } else {
            base.copy(
                primary = Color(0xFF6A3D9A),
                primaryContainer = Color(0xFFE9D5FF),
                onPrimaryContainer = Color(0xFF2A0A4A),
                inversePrimary = Color(0xFFD0BCFF),
            )
        }
    }
}
