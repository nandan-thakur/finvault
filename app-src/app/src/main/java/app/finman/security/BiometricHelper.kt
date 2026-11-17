package app.finman.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * App-level biometric gate. Fingerprint (BIOMETRIC_STRONG) always allowed,
 * with device PIN/pattern/password as fallback.
 *
 * Face unlock removed Nov 2026: 2D face is spoofable by a photo, and the
 * face-first variant (BIOMETRIC_WEAK-only prompt with
 * setConfirmationRequired(false), tried before the fingerprint prompt)
 * crashed on launch on the vivo X300 Pro in Oct 2026 (cause never
 * diagnosed — no logcat). There is no face opt-in any more.
 *
 * Note: when DEVICE_CREDENTIAL is allowed, no CryptoObject may be attached
 * (platform restriction) — see [CryptoManager] for the at-rest story.
 */
object BiometricHelper {
    fun authenticators(@Suppress("UNUSED_PARAMETER") context: Context): Int =
        BIOMETRIC_STRONG or DEVICE_CREDENTIAL

    fun canAuthenticate(activity: FragmentActivity): Int =
        BiometricManager.from(activity).canAuthenticate(authenticators(activity))

    /**
     * True only when a strong biometric (fingerprint, or a class-3 face)
     * is enrolled and usable. DEVICE_CREDENTIAL-only does NOT count:
     * [canAuthenticate] returns BIOMETRIC_SUCCESS when only a device
     * PIN/pattern/password is set, because the combined authenticators
     * include DEVICE_CREDENTIAL — auto-firing on that would pop a
     * device-credential prompt over the PIN pad instead of a fingerprint
     * prompt. Used by the lock screen to decide whether the
     * fingerprint-first auto-prompt applies; the prompt itself
     * ([authenticate]) is unchanged and still allows device credential as
     * its own fallback.
     */
    fun isStrongBiometricAvailable(activity: FragmentActivity): Boolean =
        BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(
        activity: FragmentActivity,
        title: String = "Unlock FinVault",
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
