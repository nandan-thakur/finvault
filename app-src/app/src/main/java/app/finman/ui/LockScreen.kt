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
import androidx.fragment.app.FragmentActivity
import app.finman.security.BiometricHelper
import app.finman.security.PinManager
import app.finman.ui.theme.FinSpacing
import kotlinx.coroutines.delay

private const val MAX_PIN_FAILURES = 5
private const val PIN_COOLDOWN_MS = 30_000L

/**
 * Shown whenever the vault is locked.
 *
 * Fingerprint first: when a PIN is set AND a strong biometric is enrolled,
 * the biometric prompt auto-fires once as soon as this screen appears, with
 * the PIN pad underneath as the fallback — cancelling the prompt (or a
 * biometric error / lockout) simply reveals the pad, and "Use fingerprint"
 * below the pad re-triggers the prompt on demand. With no PIN set, today's
 * flow is unchanged: the prompt auto-fires once on appearance. With a PIN
 * set but no strong biometric enrolled, the pad shows directly and no
 * prompt is attempted (a device-PIN-only device must not get a
 * device-credential prompt popping over the PIN pad).
 *
 * No-loop guarantee: the auto-fire lives in the single [LaunchedEffect]
 * below, keyed on [Unit] — it runs once per appearance of this screen and
 * never again for that appearance. The fired flag is remembered here, in
 * [LockScreen], so it resets whenever the screen leaves composition (on
 * unlock); a fresh lock — including the auto-lock re-lock path — gets
 * exactly one fresh auto-fire. A cancel or error never clears the flag, so
 * a dismissed prompt never re-fires by itself. The prompt is launched from
 * the effect (after composition, never during it): the Oct 2026 vivo
 * face-first crash is why this stays out of composition and out of any
 * retry loop. This is the ONLY auto-fire path — MainActivity must not fire
 * the prompt too, or it would appear twice.
 *
 * Unlock logic / security behaviour is unchanged: [onBiometricUnlock]
 * re-runs the BiometricHelper prompt, [onPinUnlock] runs the shared
 * unlock path. The PIN stays an app-level gate only; the SQLCipher
 * passphrase stays Keystore-protected. FLAG_SECURE / screenshot behaviour
 * is untouched (owned by MainActivity).
 */
@Composable
fun LockScreen(
    error: String?,
    onBiometricUnlock: () -> Unit,
    onPinUnlock: () -> Unit,
) {
    val context = LocalContext.current
    val pinSet = PinManager.isPinSet(context)
    // Strong biometric only — see BiometricHelper.isStrongBiometricAvailable.
    // DEVICE_CREDENTIAL-only (device PIN/pattern, no fingerprint) is false
    // here, so no prompt is attempted for it.
    val fingerprintAvailable = remember {
        val activity = context as? FragmentActivity
        activity != null && BiometricHelper.isStrongBiometricAvailable(activity)
    }
    // Once-per-appearance guard (see KDoc): set on the first auto-fire and
    // never cleared for this appearance. Reset happens by composition — this
    // state is discarded when the screen leaves composition on unlock.
    var autoPromptFired by remember { mutableStateOf(false) }
    // No PIN: auto-prompt exactly as today. PIN set: auto-prompt only when
    // a fingerprint prompt is actually possible.
    val autoPrompt = !pinSet || fingerprintAvailable
    LaunchedEffect(Unit) {
        if (autoPrompt && !autoPromptFired) {
            autoPromptFired = true
            onBiometricUnlock()
        }
    }

    if (pinSet) {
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
            text = "FinVault",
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
