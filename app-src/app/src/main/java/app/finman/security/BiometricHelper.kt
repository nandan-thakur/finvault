package app.finman.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * App-level biometric gate. Allows strong biometrics with device
 * PIN/pattern/password as fallback. Note: when DEVICE_CREDENTIAL is allowed,
 * no CryptoObject may be attached (platform restriction) — see [CryptoManager]
 * for the at-rest story.
 */
object BiometricHelper {
    const val AUTHENTICATORS = BIOMETRIC_STRONG or DEVICE_CREDENTIAL

    fun canAuthenticate(activity: FragmentActivity): Int =
        BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS)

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
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
    }
}
