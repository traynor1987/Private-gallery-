package uk.co.traynor.privategallery.core.update

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import uk.co.traynor.privategallery.home2.NOVA_CERTIFICATE
import uk.co.traynor.privategallery.home2.NOVA_PACKAGE
import uk.co.traynor.privategallery.home2.signers

internal data class UpdateArchive(val name: String, val version: Long, val bytes: Long)

internal data class UpdateArchiveReview(
    val obsolete: List<UpdateArchive> = emptyList(),
    val recovery: UpdateArchive? = null,
)

internal fun reviewUpdateArchives(archives: List<UpdateArchive>, installedVersion: Long): UpdateArchiveReview {
    val older = archives.filter { it.version in 1 until installedVersion }
        .sortedWith(compareByDescending<UpdateArchive> { it.version }.thenBy { it.name })
    return UpdateArchiveReview(obsolete = older.drop(1), recovery = older.firstOrNull())
}

internal data class UpdateArchiveCleanup(val removedCount: Int, val reclaimedBytes: Long)

/** Only parses final APKs in NovaOS's private updater cache. */
internal class UpdateArchiveCache(private val context: Context) {
    private val root = File(context.cacheDir, "updates")
    private val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
    private val archiveName = Regex("nova-store-[a-zA-Z0-9-]+\\.apk")

    private fun archive(file: File): UpdateArchive? {
        if (file.parentFile != root || !archiveName.matches(file.name)) return null
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return null
        val bytes = file.length()
        if (bytes <= 0 || bytes > 256L * 1024 * 1024) return null
        val info = runCatching { context.packageManager.getPackageArchiveInfo(file.path, flags) }.getOrNull()
            ?: return null
        if (info.packageName != NOVA_PACKAGE || info.signers() != listOf(NOVA_CERTIFICATE)) return null
        return UpdateArchive(file.name, info.longVersionCode, bytes)
    }

    fun review(): UpdateArchiveReview {
        if (context.packageName != NOVA_PACKAGE || Files.isSymbolicLink(root.toPath())) return UpdateArchiveReview()
        val installed = context.packageManager.getPackageInfo(context.packageName, flags)
        if (installed.signers() != listOf(NOVA_CERTIFICATE)) return UpdateArchiveReview()
        return reviewUpdateArchives(root.listFiles().orEmpty().mapNotNull(::archive), installed.longVersionCode)
    }

    fun remove(requested: Set<UpdateArchive>): UpdateArchiveCleanup {
        val removed = review().obsolete.filter { entry ->
            entry in requested && File(root, entry.name).delete()
        }
        return UpdateArchiveCleanup(removed.size, removed.sumOf { it.bytes })
    }

    /** Null leaves the installation receipt available so cleanup can be retried. */
    fun removeCompletedDownload(name: String, version: Long): UpdateArchiveCleanup? {
        if (!archiveName.matches(name) || context.packageName != NOVA_PACKAGE ||
            Files.isSymbolicLink(root.toPath())) return null
        val installed = context.packageManager.getPackageInfo(context.packageName, flags)
        if (installed.longVersionCode != version || installed.signers() != listOf(NOVA_CERTIFICATE)) return null
        val file = File(root, name)
        if (Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return UpdateArchiveCleanup(0, 0)
        val entry = archive(file) ?: return null
        return if (entry.version == version && file.delete()) UpdateArchiveCleanup(1, entry.bytes) else null
    }
}
