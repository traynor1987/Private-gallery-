package uk.co.traynor.privategallery.home2

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserManager
import android.provider.CalendarContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** Primary-only Calendar preference + separate AndroidKeyStore marker. No app-file rollback
 * authority if the keyring survives; no hardware/whole-device rollback claim. */
internal class AndroidCalendarDurableConsent(private val space: SpaceContext) {
    init { require(space.spaceId == "primary" && space.current()) }
    private val aliasPrefix = PREFIX + sha(space.storageScope().encodeToByteArray()) + "_"
    private val prefs = space.getSharedPreferences(NAMESPACE, Context.MODE_PRIVATE)
    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun alias(marker: UUID) = aliasPrefix + marker.toString()
    private fun parseMarker(value: String) = UUID.fromString(value).also { require(it.toString() == value) }
    private val keys = object : NovaCalendarDurableConsent.Keys {
        override fun markers(): Set<UUID> {
            check(space.current())
            return keyStore().aliases().toList().filter { it.startsWith(aliasPrefix) }
                .map { parseMarker(it.removePrefix(aliasPrefix)) }.toSet()
        }
        override fun create(marker: UUID) {
            check(space.current())
            space.commitAuthorizedWrite {
                val name = alias(marker)
                check(!keyStore().containsAlias(name))
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").apply {
                    init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build())
                }.generateKey()
            }
        }
        override fun sign(marker: UUID, transcript: ByteArray): ByteArray {
            check(space.current())
            val key = keyStore().getKey(alias(marker), null) as? SecretKey ?: error("Calendar witness unavailable")
            return Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(transcript)
        }
        override fun delete(marker: UUID) {
            check(space.current())
            space.commitAuthorizedWrite { keyStore().deleteEntry(alias(marker)) }
        }
    }
    private val disk = object : NovaCalendarDurableConsent.Disk {
        override fun read(): NovaCalendarDurableConsent.Record? {
            check(space.current())
            val fields = prefs.all
            if (fields.isEmpty()) return null
            require(fields.keys == setOf("marker", "revision", "scope", "allow", "proof"))
            val encoded = fields["proof"] as String
            require(encoded.length == 44)
            val proof = Base64.getDecoder().decode(encoded)
            try {
                require(proof.size == 32 && Base64.getEncoder().encodeToString(proof) == encoded)
                return NovaCalendarDurableConsent.Record(parseMarker(fields["marker"] as String),
                    fields["revision"] as Long, fields["scope"] as String, fields["allow"] as Boolean, proof)
            } finally { proof.fill(0) }
        }
        override fun write(record: NovaCalendarDurableConsent.Record): Boolean {
            check(space.current())
            val proof = record.proof()
            try {
                return prefs.edit().putString("marker", record.marker().toString())
                    .putLong("revision", record.revision()).putString("scope", record.scopeSha())
                    .putBoolean("allow", record.allow()).putString("proof", Base64.getEncoder().encodeToString(proof))
                    .commit() && space.current()
            } finally { proof.fill(0) }
        }
    }
    private val witness = NovaCalendarDurableConsent(keys, disk) { space.current() }
    fun status(scope: String?): NovaCalendarDurableConsent.Status = witness.status(scope)
    fun decide(scope: String?, allow: Boolean, explicit: Boolean, reviewCurrent: () -> Boolean): Boolean =
        witness.decide(scope, allow, explicit) { reviewCurrent() }

    companion object {
        internal const val NAMESPACE = "nova-calendar-local-consent-v1"
        internal const val PREFIX = "nova_c03_calendar_witness_v1_"
        internal fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }

        /** Actual Android application/profile/provider and signer identity, not a UI/account label. */
        fun resolveScope(space: SpaceContext): String? = runCatching {
            check(space.spaceId == "primary" && space.current())
            val context = space.baseContext
            val user = context.getSystemService(UserManager::class.java) ?: error("Profile unavailable")
            val serial = user.getSerialNumberForUser(Process.myUserHandle())
            require(serial >= 0)
            val manager = context.packageManager
            val provider = manager.resolveContentProvider(CalendarContract.AUTHORITY, PackageManager.ComponentInfoFlags.of(0))
                ?: error("Calendar provider unavailable")
            val pkg = provider.packageName
            require(pkg.isNotBlank() && provider.authority.split(';').contains(CalendarContract.AUTHORITY))
            val signers = manager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(
                PackageManager.GET_SIGNING_CERTIFICATES.toLong()
            )).signingInfo?.apkContentsSigners ?: error("Calendar signer unavailable")
            require(signers.isNotEmpty())
            val signerPins = signers.map { sha(it.toByteArray()) }.sorted().joinToString(",")
            sha("NovaOS:C03:CalendarLocalRead:v1|${context.packageName}|$serial|${CalendarContract.AUTHORITY}|$pkg|$signerPins".encodeToByteArray())
        }.getOrNull()
    }
}
