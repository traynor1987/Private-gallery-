package uk.co.traynor.privategallery.core.guardian

import android.util.AtomicFile

/** Adaptive action writes only. Existing archive writers keep their original behavior.
 * Final authorization is the commit point, immediately before AtomicFile.finishWrite. */
internal fun guardianGuardedAtomicWrite(
    target: AtomicFile,
    blob: ByteArray,
    mayCommit: () -> Boolean,
): Boolean {
    if (!mayCommit()) return false
    val output = target.startWrite()
    try {
        if (!mayCommit()) {
            target.failWrite(output)
            return false
        }
        output.write(blob)
        output.fd.sync()
        if (!mayCommit()) {
            target.failWrite(output)
            return false
        }
        target.finishWrite(output)
        return true
    } catch (error: Exception) {
        target.failWrite(output)
        throw error
    }
}
