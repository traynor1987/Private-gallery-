package uk.co.traynor.privategallery.core.vpn

import java.io.File
import java.io.ByteArrayInputStream
import com.wireguard.config.Config

/** UI-safe metadata; deliberately excludes the encrypted profile configuration. */
data class VpnProfileSummary(
    val id: String,
    val displayName: String,
    val protocol: VpnProtocol,
    val active: Boolean,
)

/** Compact UI state that keeps profile selection separate from tunnel lifecycle. */
data class VpnProfilePresentation(
    val selectedProfileName: String,
    val connectionLabel: String,
) {
    companion object {
        fun from(profiles: List<VpnProfileSummary>, connection: VpnConnectionState): VpnProfilePresentation =
            VpnProfilePresentation(
                selectedProfileName = profiles.singleOrNull { it.active }?.displayName ?: "No WireGuard profile selected",
                connectionLabel = connection.name.lowercase().replaceFirstChar { it.titlecase() },
            )
    }
}

/** Private profile metadata/configuration repository. Callers must never log returned configs. */
class VpnProfileRepository(root: File, private val key: ByteArray) {
    private val store = EncryptedVpnProfileStore(root)
    private companion object { val transactionLock = Any() }

    fun snapshot(): VpnProfileSnapshot = synchronized(transactionLock) { store.load(key) }

    fun summaries(): List<VpnProfileSummary> {
        val current = snapshot()
        return current.profiles.map { profile ->
            VpnProfileSummary(profile.id, profile.displayName, profile.protocol, profile.id == current.activeProfileId)
        }
    }

    fun import(displayName: String, configuration: String): VpnProfileImportResult = synchronized(transactionLock) {
        val result = VpnProfileParser.import(displayName, configuration)
        if (result is VpnProfileImportResult.Accepted) {
            val current = snapshot()
            store.save(current.copy(profiles = current.profiles + result.profile), key)
        }
        result
    }

    /** Validate the actual full-tunnel runtime policy before one encrypted atomic commit.
     * A rejected/expired purchase or failed write must leave the previous selection intact. */
    fun importAndSelectValidated(displayName: String, configuration: String, packageName: String,
        stillAuthorized: () -> Boolean = { true }): VpnProfileImportResult = synchronized(transactionLock) {
        if (!stillAuthorized()) return@synchronized VpnProfileImportResult.Rejected("Import authorisation expired")
        if (configuration.length > 32768) return@synchronized VpnProfileImportResult.Rejected("Profile is too large")
        val parsed = VpnProfileParser.import(displayName.take(128), configuration)
        if (parsed !is VpnProfileImportResult.Accepted) return@synchronized parsed
        val valid = runCatching { WireGuardProfilePolicy.prepare(Config.parse(ByteArrayInputStream(configuration.toByteArray(Charsets.UTF_8))), packageName) }.isSuccess
        if (!valid) return@synchronized VpnProfileImportResult.Rejected("Profile does not meet full-tunnel requirements")
        val current = snapshot()
        if (current.profiles.size >= 100) return@synchronized VpnProfileImportResult.Rejected("Profile storage is full")
        if (!stillAuthorized()) return@synchronized VpnProfileImportResult.Rejected("Import authorisation expired")
        val existing = current.profiles.firstOrNull { it.privateConfiguration == parsed.profile.privateConfiguration }
        val profile = existing ?: parsed.profile
        store.save(VpnProfileSnapshot(if (existing == null) current.profiles + profile else current.profiles, profile.id), key, stillAuthorized)
        VpnProfileImportResult.Accepted(profile)
    }

    fun select(profileId: String?) = synchronized(transactionLock) {
        val current = snapshot()
        require(profileId == null || current.profiles.any { it.id == profileId }) { "Unknown VPN profile" }
        store.save(current.copy(activeProfileId = profileId), key)
    }

    fun remove(profileId: String) = synchronized(transactionLock) {
        val current = snapshot()
        require(current.activeProfileId != profileId) { "Select another profile before removing the active profile" }
        val profiles = current.profiles.filterNot { it.id == profileId }
        store.save(VpnProfileSnapshot(profiles, current.activeProfileId), key)
    }

    /** Atomic active-profile switch used before removing a formerly active profile. */
    fun replaceActiveWith(profileId: String) = select(profileId)
}
