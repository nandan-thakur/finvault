package app.finman.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared PIN-pad UI, used by the lock screen and by Settings (PIN setup /
 * change). Dependency-free apart from Material 3 / material icons.
 */

/** Row of filled/empty dots showing how many PIN digits are entered. */
@Composable
fun PinDots(entered: Int, total: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { index ->
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(
                        color = if (index < entered) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = CircleShape,
                    ),
            )
        }
    }
}

/**
 * 3×4 keypad: digits 1–9, then blank / 0 / backspace. When [onFingerprint]
 * is non-null, a "Use fingerprint" text button is shown below the pad.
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
                    TextButton(
                        onClick = { onDigit(digit) },
                        modifier = Modifier.size(72.dp),
                    ) {
                        Text(
                            text = digit.toString(),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.size(72.dp))
            TextButton(
                onClick = { onDigit('0') },
                modifier = Modifier.size(72.dp),
            ) {
                Text(
                    text = "0",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            IconButton(
                onClick = onBackspace,
                modifier = Modifier.size(72.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Backspace,
                    contentDescription = "Delete",
                )
            }
        }
        if (onFingerprint != null) {
            TextButton(onClick = onFingerprint) {
                Text("Use fingerprint")
            }
        }
    }
}
