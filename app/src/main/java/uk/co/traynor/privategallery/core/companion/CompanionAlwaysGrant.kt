package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Device-only reviewed package allow-list. No chat, private data or cloud consent.
 * A grant is restorable only when BOTH atomic records agree. An independent admission
 * record allows revocation even if updating just the main record fails. Failed
 * pause/resume first retires restoration authority, never restores stale permission.
 */
internal object CompanionAlwaysGrant {
    data class Grant(val id: String, val apps: Set<String>, val paused: Boolean, val signers: Map<String, String>) {
        override fun toString() = "CompanionAlwaysGrant(redacted)"
    }
    private val live = Store({ context -> context.applicationContext.noBackupFilesDir },
        signerIdentity = { context, apps -> signerSnapshot(context, apps) })
    val failure = live.failure
    fun current(context: Context): Grant? = live.current(context)
    fun create(context: Context, apps: Set<String>, reviewedSigners: Map<String, String>): Grant? = live.create(context, apps, reviewedSigners)
    fun pause(context: Context, expected: Grant, paused: Boolean): Grant? = live.pause(context, expected, paused)
    fun revoke(context: Context): Boolean = live.revoke(context)

    /** Pin the exact current APK signer set, not the signer history. A rotation,
     * replacement, unavailable package or unknown identity requires fresh review. */
    internal fun signerSnapshot(context: Context, apps: Set<String>): Map<String, String>? = runCatching {
        if (!CompanionOutsidePolicy.validApps(apps)) return null
        fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        apps.sorted().associateWith { app ->
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(app, PackageManager.GET_SIGNING_CERTIFICATES)
            require(info.applicationInfo?.enabled == true && context.packageManager.getLaunchIntentForPackage(app) != null)
            val current = info.signingInfo?.apkContentsSigners ?: error("Unverified APK signer")
            require(current.isNotEmpty() && info.firstInstallTime > 0L)
            // Updating an installed package keeps firstInstallTime; a fresh installation
            // requires new approval even when the same signer is reused.
            val exact = info.firstInstallTime.toString() + "|" +
                current.map { digest(it.toByteArray()) }.distinct().sorted().joinToString("|")
            digest(exact.encodeToByteArray())
        }
    }.getOrNull()

    /** The production singleton uses the default successful-operation path. The
     * separate instance allows instrumentation to exercise real AtomicFile recovery
     * in an isolated directory and inject deterministic operation failure. */
    internal class Store(private val directory: (Context) -> File,
        private val allowWrite: (File) -> Boolean = { true },
        private val allowDelete: (File) -> Boolean = { true },
        private val signerIdentity: (Context, Set<String>) -> Map<String, String>? = CompanionAlwaysGrant::signerSnapshot) {
        private var loaded = false
        private var cached: Grant? = null
        private var unresolvedFailure = false
        private val mutableFailure = MutableStateFlow<String?>(null)
        val failure = mutableFailure.asStateFlow()
        private val TOMBSTONE = """{"version":1,"revoked":true}"""
        private val UNCERTAIN = "Could not confirm permanent revocation. Floating Companion is stopped now. Retry revocation or turn off Android overlay and usage access before restarting."
        private val RETIRED = "The change could not be saved. Always on has been retired; review your apps to enable it again."

        private fun file(context: Context) = AtomicFile(File(directory(context),
            "nova-companion-outside-always-v1.json"))
        private fun admission(context: Context) = AtomicFile(File(directory(context),
            "nova-companion-outside-always-admission-v1.json"))

        @Synchronized fun current(context: Context): Grant? {
            if (!loaded) {
                loaded = true
                cached = runCatching {
                    val bytes = read(file(context)) ?: return@runCatching null
                    val json = JSONObject(bytes)
                    require(json.getInt("version") == 2 && json.keys().asSequence().toSet() ==
                        setOf("version", "id", "apps", "paused", "signers"))
                    val id = json.getString("id")
                    require(UUID.fromString(id).toString() == id)
                    val entries = json.getJSONArray("apps")
                    require(entries.length() in 1..CompanionOutsidePolicy.SUPPORTED.size)
                    val apps = List(entries.length()) { entries.get(it) as String }.toSet()
                    require(apps.size == entries.length() && CompanionOutsidePolicy.validApps(apps))
                    val pins = json.getJSONObject("signers")
                    val signers = pins.keys().asSequence().associateWith { pins.get(it) as String }
                    require(validPins(apps, signers))
                    val grant = Grant(id, apps, json.get("paused") as Boolean, signers)
                    // Missing or old-format activation record is not a durable Always grant.
                    grant.takeIf { read(admission(context)) == admissionText(grant) }
                }.getOrNull()
            }
            val grant = cached ?: return null
            if (unresolvedFailure) return null
            if (signerIdentity(context, grant.apps) != grant.signers) {
                retireAfterFailure(context)
                if (!unresolvedFailure) mutableFailure.value =
                    "An approved app is unavailable, reinstalled, or its signing identity changed. Always on retired. Review the apps again."
                return null
            }
            return grant
        }

        /** Only callers holding a current explicit review may create this grant. */
        @Synchronized fun create(context: Context, apps: Set<String>,
            reviewedSigners: Map<String, String>? = signerIdentity(context, apps)): Grant? {
            if (current(context) != null || unresolvedFailure || !CompanionOutsidePolicy.validApps(apps) ||
                reviewedSigners == null || !validPins(apps, reviewedSigners) ||
                signerIdentity(context, apps) != reviewedSigners) return null
            val grant = Grant(UUID.randomUUID().toString(), apps.toSet(), false, reviewedSigners.toMap())
            cached = null
            if (restore(context, grant)) return grant
            retireAfterFailure(context)
            return null
        }

        @Synchronized fun pause(context: Context, expected: Grant, paused: Boolean): Grant? {
            if (current(context) != expected) return null
            if (expected.paused == paused) return expected
            // Retire both in-process and restorable authority BEFORE changing pause state.
            // A crash between writes cannot restart the old unpaused grant.
            cached = null
            if (!deny(admission(context))) {
                retireAfterFailure(context)
                return null
            }
            val next = expected.copy(paused = paused)
            if (restore(context, next)) return next
            retireAfterFailure(context)
            return null
        }

        @Synchronized fun revoke(context: Context): Boolean {
            loaded = true
            cached = null
            val retired = retireDurably(context)
            unresolvedFailure = !retired
            mutableFailure.value = if (retired) null else UNCERTAIN
            return retired
        }

        private fun retireAfterFailure(context: Context) {
            loaded = true
            cached = null
            unresolvedFailure = !retireDurably(context)
            mutableFailure.value = if (unresolvedFailure) UNCERTAIN else RETIRED
        }

        private fun retireDurably(context: Context): Boolean {
            // Try both even if one is sufficient. Either verified denial makes
            // restoration impossible, including after AtomicFile's legacy recovery.
            val admissionDenied = deny(admission(context))
            val grantDenied = deny(file(context))
            return admissionDenied || grantDenied
        }

        private fun validPins(apps: Set<String>, pins: Map<String, String>): Boolean =
            pins.keys == apps && pins.values.all { it.matches(Regex("[a-f0-9]{64}")) }

        private fun pins(grant: Grant) = JSONObject().apply {
            grant.signers.toSortedMap().forEach { (app, digest) -> put(app, digest) }
        }

        private fun grantText(grant: Grant): String =
            JSONObject().put("version", 2).put("id", grant.id)
                .put("apps", JSONArray(grant.apps.sorted())).put("paused", grant.paused)
                .put("signers", pins(grant)).toString()

        private fun admissionText(grant: Grant) =
            JSONObject().put("version", 2).put("id", grant.id).put("paused", grant.paused)
                .put("signers", pins(grant)).toString()

        private fun restore(context: Context, grant: Grant): Boolean {
            if (signerIdentity(context, grant.apps) != grant.signers ||
                !commitVerified(file(context), grantText(grant)) ||
                !commitVerified(admission(context), admissionText(grant)) ||
                signerIdentity(context, grant.apps) != grant.signers) return false
            loaded = true
            cached = grant
            unresolvedFailure = false
            mutableFailure.value = null
            return true
        }

        private fun read(target: AtomicFile): String? = runCatching {
            target.openRead().use {
                val buffer = ByteArray(8193)
                var index = 0
                while (index < buffer.size) {
                    val size = it.read(buffer, index, buffer.size - index)
                    if (size <= 0) break
                    index += size
                }
                require(index in 1..8192)
                buffer.copyOf(index).decodeToString(throwOnInvalidSequence = true)
            }
        }.getOrNull()

        private fun absent(target: AtomicFile): Boolean = runCatching {
            val base = target.baseFile
            val entries = base.parentFile?.list() ?: return@runCatching false
            entries.none { it == base.name || it == base.name + ".new" || it == base.name + ".bak" }
        }.getOrDefault(false)

        private fun deny(target: AtomicFile): Boolean {
            if (absent(target)) return true
            // Keep a verified tombstone; do not delete a successful revocation.
            if (commitVerified(target, TOMBSTONE)) return true
            // AtomicFile.delete() removes base, staging and legacy backup. A base-only
            // check is insufficient because openRead can restore the legacy backup.
            return runCatching { if (!allowDelete(target.baseFile)) return@runCatching false; target.delete(); absent(target) }.getOrDefault(false)
        }

        private fun commitVerified(target: AtomicFile, text: String): Boolean {
            if (!allowWrite(target.baseFile)) return false
            val stream = runCatching { target.startWrite() }.getOrNull() ?: return false
            try {
                stream.write(text.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
                target.finishWrite(stream)
            } catch (_: Exception) {
                runCatching { target.failWrite(stream) }
                return false
            }
            // finishWrite() does not throw for all Android rename/sync failures.
            // openRead() resolves legacy .bak and catches stale-primary outcomes.
            return read(target) == text
        }
    }
}
