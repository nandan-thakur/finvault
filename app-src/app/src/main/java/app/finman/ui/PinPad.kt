package app.finman.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.finman.ui.fresh.emerald
import app.finman.ui.fresh.fill
import app.finman.ui.fresh.ink
import app.finman.ui.fresh.ink2
import app.finman.ui.theme.FinSpacing

/**
 * Shared PIN-pad UI, used by the lock screen and by Settings (PIN setup /
 * change). Fresh-design styling: circular fill keys, ink digits.
 */

/** Row of filled/empty dots showing how many PIN digits are entered. */
@Composable
fun PinDots(entered: Int, total: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { index ->
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(
                        color = if (index < entered) emerald() else fill(),
                        shape = CircleShape,
                    ),
            )
        }
    }
}

@Composable
private fun PinKey(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(fill())
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
            color = ink(),
        )
    }
}

/**
 * 3×4 keypad: digits 1–9, then blank / 0 / backspace. When [onFingerprint]
 * is non-null, a "Use fingerprint instead" action is shown below the pad.
 */
@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onFingerprint: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val rows = listOf("123", "456", "789")
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                for (digit in row) {
                    PinKey(label = digit.toString(), onClick = { onDigit(digit) })
                }
            }
            Spacer(Modifier.height(FinSpacing.md))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.size(76.dp))
            PinKey(label = "0", onClick = { onDigit('0') })
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBackspace),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Backspace,
                    contentDescription = "Delete",
                    tint = ink2(),
                )
            }
        }
        if (onFingerprint != null) {
            Spacer(Modifier.height(FinSpacing.xl))
            Text(
                text = "Use fingerprint instead",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = emerald(),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onFingerprint)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}
