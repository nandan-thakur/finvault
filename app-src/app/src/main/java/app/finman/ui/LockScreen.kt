package app.finman.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers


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
    val scope = rememberCoroutineScope()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var verifying by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var cooldownUntil by remember { mutableLongStateOf(PinManager.cooldownUntil(context)) }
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
        app.finman.ui.fresh.BrandMark(size = 80.dp)
        Spacer(Modifier.height(FinSpacing.xl))
        Text(
            text = "Enter your PIN",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = app.finman.ui.fresh.ink(),
        )
        Spacer(Modifier.height(FinSpacing.xl))
        PinDots(entered = entered.length, total = total)
        Spacer(Modifier.height(FinSpacing.xl))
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
                if (verifying || coolingDown || entered.length >= total) return@PinPad
                val next = entered + digit
                entered = next
                if (next.length == total) {
                    verifying = true
                    scope.launch {
                        val result = runCatching { withContext(Dispatchers.Default) { PinManager.verifyPin(context, next) } }
                        verifying = false
                        entered = ""
                        if (result.getOrDefault(false)) {
                            pinError = null
                            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) onPinUnlock()
                        } else {
                            pinError = if (result.isFailure) "Could not verify PIN. Try fingerprint or retry." else "Wrong PIN, try again"
                            cooldownUntil = PinManager.cooldownUntil(context)
                        }
                    }
                }
            },
            onBackspace = {
                if (!verifying && !coolingDown && entered.isNotEmpty()) {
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
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        app.finman.ui.fresh.BrandMark(size = 96.dp)
        Spacer(Modifier.height(FinSpacing.xl))
        Text(
            text = "Welcome back",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            color = app.finman.ui.fresh.ink(),
        )
        Spacer(Modifier.height(FinSpacing.sm))
        Text(
            text = "Your vault is locked",
            style = MaterialTheme.typography.bodyLarge,
            color = app.finman.ui.fresh.ink2(),
        )
        if (error != null) {
            Spacer(Modifier.height(FinSpacing.lg))
            Text(
                text = "Couldn't unlock — please try again.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = app.finman.ui.fresh.ink(),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(FinSpacing.xl))
        androidx.compose.material3.Button(
            onClick = onBiometricUnlock,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(28.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = app.finman.ui.fresh.emerald(),
                contentColor = androidx.compose.ui.graphics.Color.White,
            ),
        ) {
            Icon(
                imageVector = Icons.Filled.Fingerprint,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.size(FinSpacing.sm))
            Text(
                "Unlock with fingerprint",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "Everything in FinVault stays encrypted on this phone",
            style = MaterialTheme.typography.bodySmall,
            color = app.finman.ui.fresh.ink2(),
            textAlign = TextAlign.Center,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}
