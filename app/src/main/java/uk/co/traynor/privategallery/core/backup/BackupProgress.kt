package uk.co.traynor.privategallery.core.backup

import java.io.FilterInputStream
import java.io.InputStream

/** Transient owner-authorized progress; no paths, keys, names or private payloads. */
internal enum class BackupWorkStage {
 PREPARING, ENCRYPTING, HASHING, WRITING, VERIFYING, RECORDING,
 READING_ARCHIVE, AUTHENTICATING_ARCHIVE, RESTORING_APPS, RESTORING_SETTINGS,
 RESTORING_LAUNCHER, RESTORING_DESKTOP, RESTORING_NOVA_MEMORY, RESTORING_MEDIA
}

internal data class BackupProgress(
 val stage: BackupWorkStage,
 val bytesDone: Long? = null,
 val totalBytes: Long? = null,
 val filesDone: Int? = null,
 val totalFiles: Int? = null,
) {
 init {
  require(bytesDone == null || bytesDone >= 0)
  require(totalBytes == null || (totalBytes > 0 && bytesDone != null && bytesDone <= totalBytes))
  require(filesDone == null || (filesDone >= 0 && totalFiles != null && filesDone <= totalFiles))
  require(totalFiles == null || filesDone != null)
 }
 /** Per-stage read/write progress, never archive integrity or overall completion. */
 val fraction: Float? get() = totalBytes?.let { total ->
  val done=checkNotNull(bytesDone)
  if(done==total)1f else minOf(done.toDouble().div(total).toFloat(),Math.nextDown(1f))
 }
}

/** Bound noisy read/write callbacks; send the exact final count at end of a stage. */
internal class BackupByteMeter(private val report: (Long) -> Unit) {
 private var count = 0L
 private var lastReported = 0L
 fun add(bytes: Int) {
  require(bytes >= 0)
  count = Math.addExact(count, bytes.toLong())
  if(count - lastReported >= 256 * 1024) flush()
 }
 fun flush() {
  if(count != lastReported) { lastReported = count; report(count) }
 }
}

/** Only successfully read bytes are counted; no pre-reading, buffering or plaintext storage. */
internal class BackupMeteredInput(private val source: InputStream, private val meter: BackupByteMeter): FilterInputStream(source) {
 override fun read(): Int = source.read().also { if(it >= 0) meter.add(1) }
 override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
  source.read(bytes, offset, length).also { if(it > 0) meter.add(it) }
}
