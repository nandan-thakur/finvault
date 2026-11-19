package app.finman.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.finman.ui.theme.FinSpacing

/**
 * Shared design-system components (Phase 5).
 *
 * Tonal elevation: every surface here sets `tonalElevation = 0.dp`.
 * Do NOT "fix" tint with `surfaceTint = Color.Transparent` — M3 computes
 * the overlay as `surfaceTint.copy(alpha).compositeOver(color)`, so
 * transparent black still lays black at 5–12% alpha and greys the surface.
 * Surfaces are separated by border/colour instead of elevation.
 *
 * These components are deliberately NOT wired into existing screens yet —
 * other workers are editing those screens in parallel. Adopt them screen
 * by screen afterwards.
 */

/**
 * The one header style for the whole app. Replaces the inconsistent
 * `ScreenTitle` (headlineSmall + Bold) in some screens vs bare `Text`
 * headers in others.
 *
 * @param title the section/screen title.
 * @param subtitle optional smaller line under the title.
 * @param action optional trailing content, e.g. a "See all" TextButton.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = FinSpacing.xs),
                )
            }
        }
        if (action != null) {
            Spacer(modifier = Modifier.width(FinSpacing.md))
            action()
        }
    }
}

/**
 * Unified rounded container for grouped lists (cards, logins, IDs, docs).
 * One 1.dp low-opacity border, a flat `surfaceContainerLow` fill, and no
 * tonal elevation — so the container is the intended green in both themes,
 * not a violet-grey tint.
 *
 * Put a [GroupedDivider] between rows inside the [content] lambda.
 */
@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val borderColor = if (isSystemInDarkTheme()) {
        Color.White.copy(alpha = 0.06f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, borderColor),
        content = { Column(content = content) },
    )
}

/**
 * 0.5.dp hairline divider between rows inside a [GroupedCard].
 *
 * @param indent start padding for the divider, so it aligns with row text
 *   instead of running edge to edge. Pass 0.dp for a full-width divider.
 */
@Composable
fun GroupedDivider(
    modifier: Modifier = Modifier,
    indent: Dp = FinSpacing.lg,
) {
    HorizontalDivider(
        modifier = modifier.padding(start = indent),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}
