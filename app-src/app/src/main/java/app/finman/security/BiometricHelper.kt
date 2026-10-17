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
 * App-level biometric gate. Fingerprint (strong) always allowed, with device
 * PIN/pattern/password as fallback. When the user opts in via
 * [LockPolicy.isWeakBiometricsAllowed] (Settings → Face unlock), Class-2
 * biometrics — 2D face unlock — are also accepted in the same prompt.
 *
 * NOTE 2026-10-17: a face-first variant (BIOMETRIC_WEAK-only prompt with
 * setConfirmationRequired(false), tried before the fingerprint prompt)
 * crashed on launch on the vivo X300 Pro (cause not yet diagnosed — needs
 * a logcat). Reverted to the combined prompt until the crash is understood.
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

    fun authenticate(
        activity: FragmentActivity,
        title: String = "Unlock FinMan",
        subtitle: String = "Verify it's you to open your vault",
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

        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // ERROR_USER_CANCELED / ERROR_NEGATIVE_BUTTON are user dismissals, not failures.
                    onError(errString.toString())
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(authenticators(activity))
                .build(),
        )
    }
}
