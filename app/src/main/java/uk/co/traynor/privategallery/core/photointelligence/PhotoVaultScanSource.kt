package uk.co.traynor.privategallery.core.photointelligence

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.os.Looper
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess
import uk.co.traynor.privategallery.core.vault.VaultItem
import uk.co.traynor.privategallery.core.vault.VaultItemState

/** Read-only bounded original-image adapter. No thumbnail creation, plaintext
 * file, shared cache, egress, model upload or transfer permission. A future
 * foreground host must bind each authority to its exact authentication epoch. */
internal class PhotoVaultScanSource private constructor(
    val kind:PhotoReviewPolicy.Source,
    private val current:()->Boolean,
    private val list:()->List<VaultItem>,
    private val withOriginal:(String,(VaultItem,InputStream)->Unit)->Unit,
) {
    data class Row internal constructor(val item:PhotoReviewPolicy.Item,val bytes:Long)
    data class Snapshot(val rows:List<Row>,val unsupported:Int,val truncated:Boolean)
    class StaleVaultPhoto:IOException("Vault photo changed; rescan required")
    fun isAuthorized():Boolean=current()
    private fun requireCurrent(){
        check(Looper.myLooper()!=Looper.getMainLooper()){"Photo scan must run off UI"}
        check(current()){"Vault review authority ended"}
    }
    private fun row(item:VaultItem):Row? {
        if(item.state!=VaultItemState.COMPLETE || !item.mimeType.startsWith("image/") ||
            item.plaintextSize !in 1..MAX_COMPRESSED_BYTES.toLong() || item.plaintextSha256.size!=32)return null
        val revision=PhotoVaultRevision.identity(item.plaintextSha256,item.plaintextSize)
        return Row(PhotoReviewPolicy.Item(kind,item.id,revision),item.plaintextSize)
    }
    /** Freeze the eligible item identities without retaining VaultItem metadata,
     * original filenames, byte arrays or thumbnails. Unsupported/limited count
     * must be included in the host's partial-review status. */
    fun snapshot():Snapshot {
        requireCurrent()
        val rows=ArrayList<Row>()
        var unsupported=0;var truncated=false
        for(item in list()){
            requireCurrent()
            if(item.state!=VaultItemState.COMPLETE || !item.mimeType.startsWith("image/"))continue
            val bound=row(item)
            if(bound==null){unsupported++;continue}
            if(rows.size==MAX_ROWS){truncated=true;continue}
            rows.add(bound)
        }
        requireCurrent()
        return Snapshot(rows.toList(),unsupported,truncated)
    }
    fun isCurrent(expected:Row):Boolean {
        requireCurrent()
        if(expected.item.source()!=kind)return false
        val found=list().singleOrNull{it.id==expected.item.id()}
        val same=found!=null&&row(found)==expected
        requireCurrent()
        return same
    }
    /** Exact current original authenticated by existing repository EOF checks.
     * Bounded compressed data lives only in caller-owned RAM and is wiped on
     * all exits. ImageDecoder handles EXIF; no shared/persisted thumbnails. */
    fun protectedPreview(expected:Row):Bitmap {
        requireCurrent()
        if(expected.item.source()!=kind)throw StaleVaultPhoto()
        var decoded:Bitmap?=null
        try {
            withOriginal(expected.item.id()){item,input->
                requireCurrent()
                if(row(item)!=expected)throw StaleVaultPhoto()
                val bytes=ByteArray(expected.bytes.toInt())
                try {
                    var offset=0
                    while(offset<bytes.size){
                        requireCurrent()
                        val n=input.read(bytes,offset,min(65536,bytes.size-offset))
                        if(n<=0)throw IOException("Vault image truncated")
                        offset+=n
                    }
                    // EOF is mandatory: existing repository stream validates the
                    // complete length and plaintext digest before it returns.
                    check(input.read()==-1){"Vault image size changed"}
                    requireCurrent()
                    decoded=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))){decoder,info,_->
                        requireCurrent()
                        val w=info.size.width;val h=info.size.height
                        require(w>0&&h>0&&max(w,h).toLong()<=16L*min(w,h)){"Unsupported photo geometry"}
                        val scale=min(1.0,1024.0/max(w,h))
                        decoder.setTargetSize(max(1,(w*scale).roundToInt()),max(1,(h*scale).roundToInt()))
                        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired=true
                        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                    }
                    requireCurrent()
                }finally{bytes.fill(0)}
            }
            requireCurrent()
            if(!isCurrent(expected))throw StaleVaultPhoto()
            return checkNotNull(decoded).also{decoded=null}
        }finally{decoded?.let { wipe(it) }}
    }
    /** Cache reuse never trusts catalogue metadata alone. Authenticate the
     * bounded original to EOF using its exact originating repository/key,
     * compare plaintext digest and size, then recheck current row identity.
     * No pixel decode, image-model call, persisted cache or owner egress. */
    fun verifyOriginal(expected:Row) {
        requireCurrent()
        if(expected.item.source()!=kind||!isCurrent(expected))throw StaleVaultPhoto()
        withOriginal(expected.item.id()){item,input->
            requireCurrent()
            if(row(item)!=expected)throw StaleVaultPhoto()
            PhotoOriginalIntegrity.verify(input,expected.bytes,item.plaintextSha256) { current() }
            requireCurrent()
        }
        requireCurrent()
        if(!isCurrent(expected))throw StaleVaultPhoto()
    }
    fun pixels(expected:Row):PhotoDeviceScanSource.Pixels {
        val original=protectedPreview(expected)
        var semantic:IntArray?=null;var sensitive:IntArray?=null
        try{
            semantic=scale(original,224,true)
            sensitive=scale(original,384,false)
            requireCurrent()
            if(!isCurrent(expected))throw StaleVaultPhoto()
            return PhotoDeviceScanSource.Pixels(checkNotNull(semantic),checkNotNull(sensitive)).also{
                semantic=null;sensitive=null
            }
        }finally{
            semantic?.fill(0);sensitive?.fill(0);wipe(original)
        }
    }
    private fun scale(source:Bitmap,side:Int,cropCenter:Boolean):IntArray {
        requireCurrent()
        val output=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
        try{
            val canvas=Canvas(output);canvas.drawColor(Color.WHITE)
            val crop=min(source.width,source.height)
            val src=if(cropCenter)Rect((source.width-crop)/2,(source.height-crop)/2,
                (source.width-crop)/2+crop,(source.height-crop)/2+crop)
                else Rect(0,0,source.width,source.height)
            canvas.drawBitmap(source,src,Rect(0,0,side,side),Paint(Paint.FILTER_BITMAP_FLAG))
            return IntArray(side*side).also{output.getPixels(it,0,side,0,0,side,side)}
        }finally{wipe(output)}
    }
    companion object {
        private const val MAX_ROWS=10_000
        internal const val MAX_COMPRESSED_BYTES=16*1024*1024
        private fun wipe(bitmap:Bitmap){if(bitmap.isMutable)bitmap.eraseColor(Color.BLACK);bitmap.recycle()}
        /** Indexed review source derives from the very same captured
         * EvidenceAccess as its encrypted catalogue, never a generic Context
         * or a second owner authority. Consent retirement ends this source. */
        internal fun indexed(access:EvidenceAccess,consentCurrent:()->Boolean):PhotoVaultScanSource {
            val kind=when(access.owner){
                EvidenceCatalog.Owner.PRIMARY->PhotoReviewPolicy.Source.PRIMARY
                EvidenceCatalog.Owner.HIDDEN->PhotoReviewPolicy.Source.HIDDEN
            }
            val current={access.current()&&consentCurrent()}
            return PhotoVaultScanSource(kind,current,{access.sources.list().map{it.item}},
                {id,consume->access.reader{!current()}.readVerified(id){original,input->consume(original.item,input)}})
        }
        /** Caller supplies exact authenticated Hidden operation/session epoch. */
        fun hidden(repository:HiddenRepository,hiddenCurrent:()->Boolean):PhotoVaultScanSource =
            PhotoVaultScanSource(PhotoReviewPolicy.Source.HIDDEN,hiddenCurrent,repository::items,
                {id,consume->repository.withPhotoReviewOriginal(id,MAX_COMPRESSED_BYTES,{!hiddenCurrent()},consume)})
        /** PrimaryCopyAccess already acquired through separate fresh Primary authority.
         * Hidden authentication alone cannot create or authorize that key. */
        fun primary(access:PrimaryCopyAccess,hiddenCurrent:()->Boolean,primaryCurrent:()->Boolean):PhotoVaultScanSource {
            val current={hiddenCurrent()&&primaryCurrent()&&access.isPhotoReviewAuthorized()}
            return PhotoVaultScanSource(PhotoReviewPolicy.Source.PRIMARY,current,access::items,
                {id,consume->access.withPhotoReviewOriginal(id,MAX_COMPRESSED_BYTES,{!current()},consume)})
        }
    }
}
