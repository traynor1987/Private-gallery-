package uk.co.traynor.privategallery.core.update

import java.io.InputStream
import java.io.OutputStream
import java.io.InterruptedIOException
import java.security.MessageDigest

/** Bounded byte transfer used by the existing Nova Store/update downloader. */
internal object VerifiedUpdateTransfer {
    fun copy(input: InputStream, output: OutputStream, expectedBytes: Long, maximum: Long,
             digest: MessageDigest, cancelled: () -> Boolean, progress: (Long,Long) -> Unit): Long =
        copy(input, output, expectedBytes, maximum, digest, cancelled, progress, 0, false)

    fun copy(input: InputStream, output: OutputStream, expectedBytes: Long, maximum: Long,
             digest: MessageDigest, cancelled: () -> Boolean, progress: (Long,Long) -> Unit,
             initialBytes: Long, resumeEligible: Boolean): Long {
        require(expectedBytes <= maximum && initialBytes >= 0 && initialBytes <= maximum &&
            (initialBytes == 0L || (expectedBytes > initialBytes && resumeEligible)))
        val buffer=ByteArray(64*1024)
        var bytes=initialBytes
        try {
            while(true) {
                if(cancelled())throw InterruptedIOException("Download cancelled")
                val count=input.read(buffer)
                if(cancelled())throw InterruptedIOException("Download cancelled")
                if(count<0)break
                if(count==0)continue
                bytes+=count
                check(bytes<=maximum) { "Update exceeds size limit" }
                digest.update(buffer,0,count);output.write(buffer,0,count);progress(bytes,expectedBytes)
            }
            if (resumeEligible && expectedBytes > bytes) throw java.io.EOFException("Incomplete download")
            check(bytes>0 && (expectedBytes<=0 || bytes==expectedBytes)) { "Incomplete download" }
            progress(bytes, if (expectedBytes > 0) expectedBytes else bytes)
            return bytes
        } finally {buffer.fill(0)}
    }
}
