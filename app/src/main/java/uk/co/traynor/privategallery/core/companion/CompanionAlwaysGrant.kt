package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Device-only reviewed package allow-list. No chat, private data or cloud consent.
 * No platform/portable backup. Missing, malformed or failed writes deny restoration.
 * All reads and writes are in the main application process; exact grant IDs bind live permits.
 */
internal object CompanionAlwaysGrant {
    data class Grant(val id: String, val apps: Set<String>, val paused: Boolean)
    private var loaded = false
    private var cached: Grant? = null

    private fun file(context: Context) = AtomicFile(File(context.applicationContext.noBackupFilesDir,
        "nova-companion-outside-always-v1.json"))

    @Synchronized fun current(context: Context): Grant? {
        if (!loaded) {
            loaded = true
            cached = runCatching {
                val bytes = file(context).openRead().use {
                    val buffer = ByteArray(8193)
                    var index = 0
                    while (index < buffer.size) {
                        val size = it.read(buffer, index, buffer.size - index)
                        if (size <= 0) break
                        index += size
                    }
                    require(index in 1..8192)
                    buffer.copyOf(index)
                }
                val json = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
                require(json.getInt("version") == 1 && json.keys().asSequence().toSet() ==
                    setOf("version", "id", "apps", "paused"))
                val id = json.getString("id")
                require(UUID.fromString(id).toString() == id)
                val entries = json.getJSONArray("apps")
                require(entries.length() in 1..CompanionOutsidePolicy.SUPPORTED.size)
                val apps = List(entries.length()) { entries.get(it) as String }.toSet()
                require(apps.size == entries.length() && CompanionOutsidePolicy.validApps(apps))
                Grant(id, apps, json.get("paused") as Boolean)
            }.getOrNull()
        }
        return cached
    }

    /** Only callers holding a current explicit review may create this grant. */
    @Synchronized fun create(context: Context, apps: Set<String>): Grant? {
        if (current(context) != null || !CompanionOutsidePolicy.validApps(apps)) return null
        val grant = Grant(UUID.randomUUID().toString(), apps.toSet(), false)
        return grant.takeIf { write(context, it) }
    }

    @Synchronized fun pause(context: Context, expected: Grant, paused: Boolean): Grant? {
        if (current(context) != expected) return null
        val next = expected.copy(paused = paused)
        return next.takeIf { write(context, it) }
    }

    @Synchronized fun revoke(context: Context): Boolean {
        loaded = true
        cached = null
        val target = file(context)
        // A tombstone overwrites any restorable grant before deletion. If storage
        // fails in this process, cached authority is still retired immediately.
        val tombstoned = commit(target, """{"version":1,"revoked":true}""")
        return runCatching {
            target.delete()
            tombstoned || !target.baseFile.exists()
        }.getOrDefault(false)
    }

    private fun write(context: Context, grant: Grant): Boolean {
        if (!commit(file(context), JSONObject().put("version", 1).put("id", grant.id)
                .put("apps", JSONArray(grant.apps.sorted())).put("paused", grant.paused).toString())) return false
        loaded = true
        cached = grant
        return true
    }

    private fun commit(target: AtomicFile, text: String): Boolean {
        val stream = runCatching { target.startWrite() }.getOrNull() ?: return false
        return try {
            stream.write(text.toByteArray())
            target.finishWrite(stream)
            true
        } catch (_: Exception) {
            target.failWrite(stream)
            false
        }
    }
}
