package uk.co.traynor.privategallery.novaos2.working

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import java.security.MessageDigest

internal data class SpeedBuddyLimit(val mph: Int, val measuredAt: Long) {
    fun isCurrent(now: Long) = mph in 5..100 && now - measuredAt in 0L..5_000L
}

internal object SpeedBuddyLiveLimit {
    private const val PACKAGE = "uk.co.traynor.speedbuddy"
    private const val AUTHORITY = "$PACKAGE.limits"
    private const val CERTIFICATE = "ddcf05c06ca3442774ea24273ea9a31c213bbc78520032cfa2994c2118d2f947"
    private val endpoint = Uri.parse("content://$AUTHORITY")

    fun read(context: Context): SpeedBuddyLimit? = runCatching {
        val manager = context.packageManager
        val provider = manager.resolveContentProvider(AUTHORITY, 0) ?: return null
        if (provider.authority != AUTHORITY || provider.packageName != PACKAGE || !provider.enabled || !provider.exported) return null
        val signer = manager.getPackageInfo(PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.singleOrNull() ?: return null
        val actual = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
            .joinToString("") { "%02x".format(it) }
        if (actual != CERTIFICATE) return null
        val response = context.contentResolver.acquireContentProviderClient(endpoint)?.use { client ->
            client.call("current_limit", null, null)
        } ?: return null
        if (response.getInt("version") != 1) return null
        SpeedBuddyLimit(response.getInt("mph"), response.getLong("measuredAtElapsed"))
            .takeIf { it.isCurrent(SystemClock.elapsedRealtime()) }
    }.getOrNull()
}
