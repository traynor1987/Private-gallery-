package uk.co.traynor.privategallery.launcher

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig

/** No reusable unlock session is issued. Each successful prompt authorises one current action. */
internal class LauncherAppLock(private val activity: Activity) {
    private val storage = NovaSystemConfig(activity.applicationContext, "launcher-app-lock")
    private var pending: CancellationSignal? = null

    fun read(): Set<LauncherAppLockKey> = storage.read()?.let(LauncherAppLockRules::decode).orEmpty()

    fun update(key: LauncherAppLockKey, locked: Boolean) {
        val current = read()
        val updated = if (locked) current + key else current - key
        if (updated != current) storage.write(LauncherAppLockRules.encode(updated))
    }

    fun reset() = storage.clear()

    fun authorize(title: String, onApproved: () -> Unit): Boolean {
        if (pending != null) return false
        val authenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        val manager = activity.getSystemService(BiometricManager::class.java)
        if (manager?.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) return false
        val signal = CancellationSignal()
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (pending !== signal || signal.isCanceled) return
                pending = null
                if (result.authenticationType == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC ||
                    result.authenticationType == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL) {
                    onApproved()
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (pending === signal) pending = null
            }
        }
        pending = signal
        return runCatching {
            BiometricPrompt.Builder(activity).setTitle(title)
                .setAllowedAuthenticators(authenticators).build()
                .authenticate(signal, activity.mainExecutor, callback)
        }.fold(onSuccess = { true }, onFailure = {
            cancel()
            false
        })
    }

    fun cancel() {
        val signal = pending
        pending = null
        signal?.cancel()
    }
}
