package app.finman.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.finman.security.PinManager
import app.finman.ui.theme.FinSpacing
import kotlinx.coroutines.delay

private const val MAX_PIN_FAILURES = 5
private const val PIN_COOLDOWN_MS = 30_000L

/**
 * Shown whenever the vault is locked.
 *
 * With a PIN set, the PIN pad is the primary unlock: digits auto-verify
 * once [PinManager.pinLength] digits are entered, and "Use fingerprint"
 * offers the biometric prompt instead. The pad is never whole-screen
 * tappable — tapping must not fire biometrics by accident. After 5
 * consecutive wrong PINs the pad locks for 30 seconds.
 *
 * With no PIN set, today's layout is kept: brand tile, "Your vault is
 * locked", error text, Unlock button (biometric), and the whole screen
 * tappable to retry.
 *
 * If biometric fails, the screen says so in plain language and keeps the
 * raw error as a smaller detail line underneath — never a bare failure
 * message on its own.
 *
 * Unlock logic / security behaviour is unchanged: [onBiometricUnlock]
 * re-runs the BiometricHelper prompt, [onPinUnlock] runs the shared
 * unlock path. FLAG_SECURE / screenshot behaviour is untouched (owned
 * by MainActivity).
 */
@Composable
fun LockScreen(
    error: String?,
    onBiometricUnlock: () -> Unit,
    onPinUnlock: () -> Unit,
) {
    val context = LocalContext.current
    if (PinManager.isPinSet(context)) {
        PinLockScreen(error, onBiometricUnlock, onPinUnlock)
    } else {
        BiometricLockScreen(error, onBiometricUnlock)
    }
}

@Composable
private fun PinLockScreen(
    error: String?,
    onBiometricUnlock: () -> Unit,
    onPinUnlock: () -> Unit,
) {
    val context = LocalContext.current
    val total = PinManager.pinLength(context).coerceAtLeast(4)
    var entered by remember { mutableStateOf("") }
    var failures by remember { mutableIntStateOf(0) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var cooldownUntil by remember { mutableLongStateOf(0L) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }

    // Tick the cooldown countdown once a second until it elapses.
    LaunchedEffect(cooldownUntil) {
        while (cooldownUntil > System.currentTimeMillis()) {
            cooldownSeconds = ((cooldownUntil - System.currentTimeMillis() + 999) / 1000).toInt()
            delay(1000)
        }
        if (cooldownUntil != 0L) {
            cooldownUntil = 0L
            cooldownSeconds = 0
            failures = 0
        }
    }
    val coolingDown = cooldownUntil > System.currentTimeMillis()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(FinSpacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            tonalElevation = 0.dp,
            modifier = Modifier.size(88.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.height(FinSpacing.lg))
        Text(
            text = "Enter your PIN",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(FinSpacing.lg))
        PinDots(entered = entered.length, total = total)
        Spacer(Modifier.height(FinSpacing.lg))
        val message = when {
            coolingDown -> "Too many attempts — try again in ${cooldownSeconds}s"
            pinError != null -> pinError
            error != null -> error
            else -> null
        }
        if (message != null) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(FinSpacing.lg))
        }
        PinPad(
            onDigit = { digit ->
                if (coolingDown || entered.length >= total) return@PinPad
                val next = entered + digit
                entered = next
                if (next.length == total) {
                    if (PinManager.verifyPin(context, next)) {
                        entered = ""
                        failures = 0
                        pinError = null
                        onPinUnlock()
                    } else {
                        entered = ""
                        pinError = "Wrong PIN — try again"
                        failures += 1
                        if (failures >= MAX_PIN_FAILURES) {
                            cooldownUntil = System.currentTimeMillis() + PIN_COOLDOWN_MS
                        }
                    }
                }
            },
            onBackspace = {
                if (!coolingDown && entered.isNotEmpty()) {
                    entered = entered.dropLast(1)
                }
            },
            onFingerprint = onBiometricUnlock,
        )
    }
}

@Composable
private fun BiometricLockScreen(
    error: String?,
    onBiometricUnlock: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClickLabel = "Unlock") { onBiometricUnlock() }
            .padding(FinSpacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Brand mark: lock glyph on a primary-container tile.
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            tonalElevation = 0.dp,
            modifier = Modifier.size(88.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.height(FinSpacing.lg))
        Text(
            text = "FinMan",
            fontSize = 40.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(FinSpacing.sm))
        Text(
            text = "Your vault is locked",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (error != null) {
            Spacer(Modifier.height(FinSpacing.lg))
            Text(
                text = "Couldn't unlock — please try again.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(FinSpacing.xs))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(FinSpacing.xl))
        Button(onClick = onBiometricUnlock) {
            Text("Unlock")
        }
        Spacer(Modifier.height(FinSpacing.lg))
        Text(
            text = "Tap anywhere to try again",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
