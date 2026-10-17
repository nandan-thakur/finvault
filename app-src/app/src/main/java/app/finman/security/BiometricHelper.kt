package app.finman.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.finman.util.LockPolicy

/**
 * App-level biometric gate.
 *
 * Unlock order:
 * 1. If Settings → Face unlock is on and a Class-2 biometric (2D face) is
 *    enrolled, try face first, passively — the prompt starts scanning with
 *    no explicit user confirmation needed.
 * 2. Otherwise — or when the face attempt fails — fall back to the
 *    fingerprint prompt with device PIN/pattern/password as fallback.
 *    An explicit user cancel of the face prompt does NOT trigger the
 *    fallback; the vault simply stays locked.
 *
 * Note: when DEVICE_CREDENTIAL is allowed, no CryptoObject may be attached
 * (platform restriction) — see [CryptoManager] for the at-rest story.
 */
object BiometricHelper {
    fun authenticators(context: Context): Int {
        var a = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        if (LockPolicy.isWeakBiometricsAllowed(context)) a = a or BIOMETRIC_WEAK
        return a
    }

    fun canAuthenticate(activity: FragmentActivity): Int =
        BiometricManager.from(activity).canAuthenticate(authenticators(activity))

    private fun faceReady(activity: FragmentActivity): Boolean =
        LockPolicy.isWeakBiometricsAllowed(activity) &&
            BiometricManager.from(activity).canAuthenticate(BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(
        activity: FragmentActivity,
        title: String = "Unlock FinMan",
        subtitle: String = "Verify it's you to open your vault",
        onSuccess: () -> Unit,
        onError: (message: String) -> Unit,
    ) {
        if (faceReady(activity)) {
            runPrompt(
                activity = activity,
                authenticators = BIOMETRIC_WEAK,
                confirmationRequired = false,
                title = title,
                subtitle = subtitle,
                onSuccess = onSuccess,
                onError = { code, msg ->
                    if (code == BiometricPrompt.ERROR_USER_CANCELED ||
                        code == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        onError(msg)
                    } else {
                        // Face failed/unavailable — fall back to fingerprint.
                        runStrongPrompt(activity, title, subtitle, onSuccess, onError)
                    }
                },
            )
            return
        }
        runStrongPrompt(activity, title, subtitle, onSuccess, onError)
    }

    private fun runStrongPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (message: String) -> Unit,
    ) {
        when (val status = canAuthenticate(activity)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                return onError("No biometric hardware on this device")
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                return onError("Biometric hardware unavailable")
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                return onError("No biometrics or device lock enrolled — set one up in Settings")
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                return onError("A security update is required")
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED ->
                return onError("Biometric auth not supported")
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN ->
                return onError("Biometric status unknown (code $status)")
        }
        runPrompt(
            activity = activity,
            authenticators = authenticators(activity),
            confirmationRequired = true,
            title = title,
            subtitle = subtitle,
            onSuccess = onSuccess,
            onError = { _, msg -> onError(msg) },
        )
    }

    private fun runPrompt(
        activity: FragmentActivity,
        authenticators: Int,
        confirmationRequired: Boolean,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (code: Int, message: String) -> Unit,
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // ERROR_USER_CANCELED / ERROR_NEGATIVE_BUTTON are user dismissals, not failures.
                    onError(errorCode, errString.toString())
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setConfirmationRequired(confirmationRequired)
                .setAllowedAuthenticators(authenticators)
                .build(),
        )
    }
}
