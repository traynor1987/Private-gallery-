package uk.co.traynor.privategallery.launcher

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** An auth-per-use local proof. This key cannot open a gallery or Hidden Vault session. */
internal class WhatsUpBiometrics(private val activity: Activity) {
    private var current: CancellationSignal? = null

    fun available(): Boolean = activity.getSystemService(BiometricManager::class.java)
        ?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(pin: () -> Unit, result: (Boolean) -> Unit): Boolean {
        if (!available() || current != null) return false
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
            val signal = CancellationSignal()
            current = signal
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle("Unlock What’s Up")
                .setSubtitle("Confirm it’s you to open your conversations")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton("Use PIN", activity.mainExecutor) { _, _ ->
                    if (finish(signal)) pin()
                }
                .build()
            prompt.authenticate(BiometricPrompt.CryptoObject(cipher), signal, activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(authentication: BiometricPrompt.AuthenticationResult) {
                        if (!finish(signal)) return
                        val challenge = ByteArray(32).also(SecureRandom()::nextBytes)
                        val passed = try {
                            val proof = authentication.cryptoObject?.cipher?.doFinal(challenge)
                            proof != null && proof.isNotEmpty()
                        } catch (_: Exception) {
                            false
                        } finally {
                            challenge.fill(0)
                        }
                        result(passed)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (finish(signal)) result(false)
                    }
                })
            true
        }.getOrElse {
            cancel()
            false
        }
    }

    fun authenticateDeviceCredential(result: (Boolean) -> Unit): Boolean {
        val allowed = BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (current != null || activity.getSystemService(BiometricManager::class.java)
                ?.canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) return false
        return runCatching {
            val signal = CancellationSignal()
            current = signal
            BiometricPrompt.Builder(activity)
                .setTitle("Unlock What’s Up")
                .setSubtitle("Confirm your device credential to review messages")
                .setAllowedAuthenticators(allowed)
                .build()
                .authenticate(signal, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(authentication: BiometricPrompt.AuthenticationResult) {
                        if (finish(signal)) {
                            result(authentication.authenticationType ==
                                BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL)
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (finish(signal)) result(false)
                    }
                })
            true
        }.getOrElse {
            cancel()
            false
        }
    }

    fun cancel() {
        val signal = current
        current = null
        signal?.cancel()
    }

    /** Only a successful system credential fallback may renew a revoked biometric binding. */
    fun renewIfInvalidated() {
        val store = runCatching { keyStore() }.getOrNull() ?: return
        if (!store.containsAlias(ALIAS)) return
        try {
            Cipher.getInstance(TRANSFORMATION).init(Cipher.ENCRYPT_MODE, store.getKey(ALIAS, null))
        } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
            runCatching { store.deleteEntry(ALIAS) }
        } catch (_: Exception) {
            // The device-credential route remains available if Keystore is unavailable.
        }
    }

    private fun finish(signal: CancellationSignal): Boolean {
        if (current !== signal) return false
        current = null
        return true
    }

    private fun key(): SecretKey {
        val store = keyStore()
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .build())
            generateKey()
        }
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private companion object {
        const val ALIAS = "novaos-whats-up-local-auth-v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
