package uk.co.traynor.privategallery.core.photointelligence

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object PhotoDeviceIndexQualification {
    // Immutable, independent of protected-vault model and witness readiness.
    // No supported durable permission-episode identity is qualified yet.
    fun ready():Boolean=false
}

/**
 * Hidden-authorized foreground Device Gallery photo source. No shared gallery
 * thumbnail cache, downloads or plaintext files. All supplied authorities must
 * be generation-bound; the caller controls lifecycle and user consent.
 */
internal class PhotoDeviceScanSource(
    context: Context,
    private val hiddenCurrent: () -> Boolean,
    private val scanConsented: () -> Boolean,
) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    enum class Coverage { FULL, SELECTED_ONLY }
    data class Volume(val name: String, val version: String, val generation: Long)
    data class ImageRow internal constructor(
        val volume: Volume, val id: Long, val generationAdded: Long,
        val generationModified: Long, val size: Long,
    ) {
        val item: PhotoReviewPolicy.Item get() = PhotoReviewPolicy.Item(
            PhotoReviewPolicy.Source.DEVICE, "${volume.name}:$id",
            "${volume.version}:$generationAdded:$generationModified:$size")
    }
    class StalePhotoException : IOException("Photo changed; rescan required")
    class Pixels(val semantic: IntArray, val sensitive: IntArray) : AutoCloseable {
        override fun close() { semantic.fill(0); sensitive.fill(0) }
    }
    private val projection = arrayOf(MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.GENERATION_ADDED, MediaStore.MediaColumns.GENERATION_MODIFIED,
        MediaStore.MediaColumns.SIZE)
    companion object {
        /** Permission flags only; no provider/media queries. */
        fun currentCoverage(context:Context):Coverage? {
            fun granted(name:String)=ContextCompat.checkSelfPermission(context,name)==PackageManager.PERMISSION_GRANTED
            return when {
                granted(Manifest.permission.READ_MEDIA_IMAGES) -> Coverage.FULL
                granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Coverage.SELECTED_ONLY
                else -> null
            }
        }
    }
    private fun requireAuthority(): Coverage {
        check(hiddenCurrent() && scanConsented()) { "Photo scan authorization ended" }
        return checkNotNull(currentCoverage(app)) { "Photo permission required" }
    }
    fun coverage(): Coverage = requireAuthority()
    fun volumes(): List<Volume> {
        requireAuthority()
        val result = MediaStore.getExternalVolumeNames(app).sorted().map { volume ->
            Volume(volume, MediaStore.getVersion(app,volume),MediaStore.getGeneration(app,volume))
        }
        requireAuthority()
        return result
    }
    private fun requireVolume(volume: Volume) {
        requireAuthority()
        check(volume.name in MediaStore.getExternalVolumeNames(app) &&
            MediaStore.getVersion(app,volume.name)==volume.version) { "Media library changed" }
    }
    private fun collection(volume: Volume): Uri = MediaStore.Images.Media.getContentUri(volume.name)
    private fun uri(row: ImageRow) = ContentUris.withAppendedId(collection(row.volume),row.id)

    /** Keyset paging. The bound generation excludes newly added rows; changed
     * rows are not silently treated as belonging to the original snapshot. */
    fun page(volume: Volume, afterId: Long): List<ImageRow> {
        requireVolume(volume)
        require(afterId>=0)
        val args=Bundle().apply{
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.MediaColumns._ID}>? AND ${MediaStore.MediaColumns.GENERATION_ADDED}<=?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(afterId.toString(),volume.generation.toString()))
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER,"${MediaStore.MediaColumns._ID} ASC")
            putInt(ContentResolver.QUERY_ARG_LIMIT,64)
        }
        val rows: List<ImageRow> = resolver.query(collection(volume),projection,args,null)?.use{c->
            buildList<ImageRow> {
                var last=afterId
                while(c.moveToNext()){
                    requireAuthority()
                    val id=c.getLong(0)
                    check(id>last){"Media query order changed"}
                    if(size==64)break
                    add(ImageRow(volume,id,c.getLong(1),c.getLong(2),c.getLong(3)))
                    last=id
                }
            }
        } ?: error("Photo library unavailable")
        requireVolume(volume)
        return rows
    }
    /** Used both before decoding and immediately before handing off an existing
     * encrypted-transfer operation. This check itself never authorizes a move. */
    fun isCurrent(row: ImageRow): Boolean {
        requireVolume(row.volume)
        if(row.id<=0 || row.generationAdded<=0 || row.generationModified<=0 ||
            row.generationAdded>row.volume.generation || row.generationModified>row.volume.generation ||
            row.size<=0)return false
        val same=resolver.query(uri(row),projection,null,null,null)?.use{c->
            c.moveToFirst() && c.getLong(0)==row.id && c.getLong(1)==row.generationAdded &&
                c.getLong(2)==row.generationModified && c.getLong(3)==row.size && !c.moveToNext()
        } ?: false
        requireVolume(row.volume)
        return same
    }
    /** Future Device-index byte identity prerequisite only. The immutable
     * qualification denial is checked before any source/permission/provider IO.
     * This is not durable permission epoch proof or enrollment. The caller must
     * own and close the original and may only decode its borrowed bytes.
     * Never fall back to metadata-only cache reuse. */
    internal fun captureIndexOriginal(row:ImageRow):PhotoDeviceIndexOriginal {
        check(PhotoIndexQualification.ready()){"Device index still awaiting qualification"}
        check(PhotoDeviceIndexQualification.ready()){"Device index enrollment unavailable"}
        check(Looper.myLooper()!=Looper.getMainLooper()){"Device original must be read off UI"}
        val permission=PhotoReviewPermissionScope<Coverage?> { currentCoverage(app) }
        val live={hiddenCurrent()&&scanConsented()&&permission.active()}
        check(live())
        val binding=PhotoDeviceIndexOriginal.Binding(row.volume.name,row.volume.version,
            row.id,row.generationAdded,row.generationModified,row.size)
        check(isCurrent(row)&&live())
        var original:PhotoDeviceIndexOriginal?=null
        try {
            checkNotNull(resolver.openInputStream(uri(row))).use { input->
                original=PhotoDeviceIndexOriginal.capture(binding,input,
                    {live()}, {live()&&isCurrent(row)&&live()})
            }
            check(live()&&isCurrent(row)&&live())
            return checkNotNull(original).also { original=null }
        }finally{original?.close()}
    }
    fun pixels(row: ImageRow): Pixels {
        if(!isCurrent(row))throw StalePhotoException()
        var original: Bitmap?=null
        var semantic: IntArray?=null
        var sensitive: IntArray?=null
        try {
            original=decodePreview(row)
            requireAuthority()
            semantic=scaledPixels(original,224,true)
            sensitive=scaledPixels(original,384,false)
            if(!isCurrent(row))throw StalePhotoException()
            val result=Pixels(semantic,sensitive)
            semantic=null;sensitive=null
            return result
        }finally {
            semantic?.fill(0);sensitive?.fill(0)
            original?.let { if(it.isMutable)it.eraseColor(Color.BLACK);it.recycle() }
        }
    }
    /** Private, memory-only preview. Ownership passes to caller, which must clear on disposal. */
    fun decodePreview(row:ImageRow):Bitmap {
        if(!isCurrent(row))throw StalePhotoException()
        var bitmap:Bitmap?=null
        try {
            bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri(row))){decoder,info,_->
                requireAuthority()
                val w=info.size.width;val h=info.size.height
                require(w>0 && h>0 && max(w,h).toLong()<=16L*min(w,h)){"Unsupported photo geometry"}
                val ratio=min(1.0,1024.0/max(w,h))
                decoder.setTargetSize(max(1,(w*ratio).roundToInt()),max(1,(h*ratio).roundToInt()))
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired=true
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
            requireAuthority()
            if(!isCurrent(row))throw StalePhotoException()
            return checkNotNull(bitmap).also { bitmap=null }
        } finally {
            bitmap?.let { if(it.isMutable)it.eraseColor(Color.BLACK);it.recycle() }
        }
    }
    private fun scaledPixels(source: Bitmap, side: Int, centerCrop: Boolean): IntArray {
        requireAuthority()
        val output=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(output);canvas.drawColor(Color.WHITE)
            val crop=min(source.width,source.height)
            val rect=if(centerCrop)Rect((source.width-crop)/2,(source.height-crop)/2,
                (source.width-crop)/2+crop,(source.height-crop)/2+crop)
            else Rect(0,0,source.width,source.height)
            canvas.drawBitmap(source,rect,Rect(0,0,side,side),Paint(Paint.FILTER_BITMAP_FLAG))
            return IntArray(side*side).also{output.getPixels(it,0,side,0,0,side,side)}
        }finally {output.eraseColor(Color.BLACK);output.recycle()}
    }
    fun transferUri(row:ImageRow):Uri {
        if(!isCurrent(row))throw StalePhotoException()
        // Caller must route to existing verified copy-before-delete pipeline.
        return uri(row)
    }
}
