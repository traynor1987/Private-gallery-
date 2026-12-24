package uk.co.traynor.privategallery.home2

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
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

/** Primary-only TaskLocal preference + separate AndroidKeyStore marker. No app-file rollback
 * authority if the keyring survives; no hardware/whole-device rollback claim. */
internal class AndroidTaskLocalDurableConsent(private val space: SpaceContext) {
    init { require(space.spaceId == "primary" && space.current()) }
    private val aliasPrefix = PREFIX + sha(space.storageScope().encodeToByteArray()) + "_"
    private val prefs = space.getSharedPreferences(NAMESPACE, Context.MODE_PRIVATE)
    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun alias(marker: UUID) = aliasPrefix + marker.toString()
    private fun parseMarker(value: String) = UUID.fromString(value).also { require(it.toString() == value) }
    private val keys = object : NovaTaskLocalDurableConsent.Keys {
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
            val key = keyStore().getKey(alias(marker), null) as? SecretKey ?: error("TaskLocal witness unavailable")
            return Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(transcript)
        }
        override fun delete(marker: UUID) {
            check(space.current())
            space.commitAuthorizedWrite { keyStore().deleteEntry(alias(marker)) }
        }
    }
    private val disk = object : NovaTaskLocalDurableConsent.Disk {
        override fun read(): NovaTaskLocalDurableConsent.Record? {
            check(space.current())
            val fields = prefs.all
            if (fields.isEmpty()) return null
            val common = setOf("marker", "revision", "scope", "ask", "proof")
            val duration = fields.keys == common + setOf("mode", "boot", "issued")
            require(fields.keys == common || duration)
            val encoded = fields["proof"] as String
            require(encoded.length == 44)
            val proof = Base64.getDecoder().decode(encoded)
            try {
                require(proof.size == 32 && Base64.getEncoder().encodeToString(proof) == encoded)
                val marker = parseMarker(fields["marker"] as String)
                val revision = fields["revision"] as Long
                val scope = fields["scope"] as String
                val allow = fields["ask"] as Boolean
                if (!duration) return NovaTaskLocalDurableConsent.Record(marker, revision, scope, allow, proof)
                val mode = NovaTaskLocalDurableConsent.Mode.valueOf(fields["mode"] as String)
                require(mode == NovaTaskLocalDurableConsent.Mode.HOUR || mode == NovaTaskLocalDurableConsent.Mode.ALWAYS)
                return NovaTaskLocalDurableConsent.Record(marker, revision, scope, allow, proof, mode,
                    fields["boot"] as Int, fields["issued"] as Long)
            } finally { proof.fill(0) }
        }
        override fun write(record: NovaTaskLocalDurableConsent.Record): Boolean {
            check(space.current())
            val proof = record.proof()
            try {
                val edit = prefs.edit().putString("marker", record.marker().toString())
                    .putLong("revision", record.revision()).putString("scope", record.scopeSha())
                    .putBoolean("ask", record.allow()).putString("proof", Base64.getEncoder().encodeToString(proof))
                if (record.mode() == NovaTaskLocalDurableConsent.Mode.HOUR || record.mode() == NovaTaskLocalDurableConsent.Mode.ALWAYS)
                    edit.putString("mode", record.mode().name).putInt("boot", record.bootCount()).putLong("issued", record.issuedElapsed())
                else edit.remove("mode").remove("boot").remove("issued")
                return edit.commit() && space.current()
            } finally { proof.fill(0) }
        }
    }
    private val witness = NovaTaskLocalDurableConsent(keys, disk) { space.current() }
    /** BOOT_COUNT is platform-controlled, elapsedRealtime survives process restart but not reboot.
     * If reading the platform clock is denied or inconsistent, the hour grant cannot be used. */
    private fun clock(): NovaTaskLocalDurableConsent.Clock? = runCatching {
        check(space.current())
        val boot = Settings.Global.getInt(space.baseContext.contentResolver, Settings.Global.BOOT_COUNT)
        val elapsed = SystemClock.elapsedRealtime()
        check(space.current() && Settings.Global.getInt(space.baseContext.contentResolver, Settings.Global.BOOT_COUNT) == boot)
        NovaTaskLocalDurableConsent.Clock(boot, elapsed)
    }.getOrNull()
    fun status(scope: String?): NovaTaskLocalDurableConsent.Status = witness.status(scope, clock())
    fun decide(scope: String?, allow: Boolean, explicit: Boolean, reviewCurrent: () -> Boolean): Boolean =
        witness.decide(scope, allow, explicit) { reviewCurrent() }
    fun grant(scope: String?, mode: NovaTaskLocalDurableConsent.Mode, explicit: Boolean, reviewCurrent: () -> Boolean): Boolean =
        witness.grant(scope, mode, if (mode == NovaTaskLocalDurableConsent.Mode.HOUR) clock() else null, explicit) { reviewCurrent() }
    fun clearDurationToAsk(scope: String?, explicit: Boolean, reviewCurrent: () -> Boolean): Boolean =
        witness.clearDurationToAsk(scope, explicit) { reviewCurrent() }

    companion object {
        internal const val NAMESPACE = "nova-task-exact-local-consent-v1"
        internal const val PREFIX = "nova_c03_task_local_witness_v1_"
        internal fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }

        /** Existing fixed built-in Tasks scope, bound to actual authenticated Primary storage. */
        fun resolveScope(space: SpaceContext): String? = runCatching {
            check(space.spaceId == "primary" && space.current())
            val root = sha(space.storageScope().encodeToByteArray())
            val application = space.baseContext.packageName
            require(application.isNotBlank())
            sha("NovaOS:C03:TaskExactLocalRead:v1|$application|$root|primary|nova-tasks|builtin-vault-profile|builtin-vault-account|nova-local|LOCAL_TASK_READ".encodeToByteArray())
        }.getOrNull()
    }
}
