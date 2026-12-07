package uk.co.traynor.privategallery.launcher

import android.app.KeyguardManager
import android.os.SystemClock

internal fun withSyntheticCredentialCleanup(
    keyguard: KeyguardManager,
    pin: String,
    shell: (String) -> String,
    vararg cleanup: () -> Unit,
    test: () -> Unit,
) {
    check(!keyguard.isDeviceSecure) { "Expected a credential-free disposable emulator before PIN setup." }
    withFixtureCleanup({
        // The baseline had no credential. Only remove this test's known synthetic credential.
        if (keyguard.isDeviceSecure) {
            shell("locksettings clear --old $pin")
            val deadline = SystemClock.elapsedRealtime() + 5_000
            while (keyguard.isDeviceSecure && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(100)
            }
        }
        check(!keyguard.isDeviceSecure) { "Synthetic PIN cleanup did not restore the credential-free baseline." }
    }, *cleanup, test = test)
}

private fun withFixtureCleanup(vararg cleanup: () -> Unit, test: () -> Unit) {
    var primaryFailure: Throwable? = null
    try {
        test()
    } catch (failure: Throwable) {
        primaryFailure = failure
        throw failure
    } finally {
        var result = primaryFailure
        for (action in cleanup) {
            try {
                action()
            } catch (failure: Throwable) {
                if (result == null) {
                    result = failure
                } else if (result !== failure) {
                    result.addSuppressed(failure)
                }
            }
        }
        if (primaryFailure == null) result?.let { throw it }
    }
}
