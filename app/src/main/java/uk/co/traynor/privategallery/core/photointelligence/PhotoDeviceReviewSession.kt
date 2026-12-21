package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import java.io.IOException

/**
 * Foreground, generation-bound device photo scan and review scaffold. UI owns
 * explicit consent, calls scanning on its worker, and must close on navigation,
 * cancellation, lock or lifecycle loss. No persistent index or automatic move.
 */
internal class PhotoDeviceReviewSession private constructor(
    private val hiddenCurrent: () -> Boolean,
    private val primaryCurrent: () -> Boolean,
    private val consent: () -> Boolean,
    private val source: PhotoDeviceScanSource,
    private val inference: PhotoInferenceSession,
) : AutoCloseable {
    data class PageResult(val scanned: Int,val skipped: Int,val exhausted: Boolean,val reviewFull: Boolean)
    /** Not authorization or a receipt; host revalidates each row at dispatch. */
    data class StagedDeviceTransfer internal constructor(
        val destination: PhotoReviewPolicy.Destination,
        val items: List<PhotoDeviceScanSource.ImageRow>
    )
    private val review = PhotoReviewPolicy({active()},{primaryCurrent()})
    private val rows = LinkedHashMap<PhotoReviewPolicy.Item, PhotoDeviceScanSource.ImageRow>()
    private var closed=false
    private var boundQuery:String?=null
    private var activeStage:StagedDeviceTransfer?=null
    private val dispatched=mutableSetOf<PhotoReviewPolicy.Item>()
    private fun active() = !closed && hiddenCurrent() && consent()
    private fun requireActive() {
        if(!active()) { close(); error("Photo review ended") }
    }
    private fun requireWorker()=check(Looper.myLooper()!=Looper.getMainLooper()){"Photo scan must run off UI thread"}
    fun coverage():PhotoDeviceScanSource.Coverage {requireActive();return source.coverage()}
    fun volumes():List<PhotoDeviceScanSource.Volume>{requireWorker();requireActive();return source.volumes()}
    fun page(volume:PhotoDeviceScanSource.Volume, afterId:Long):List<PhotoDeviceScanSource.ImageRow>{
        requireWorker();requireActive();return source.page(volume,afterId)
    }
    @Synchronized fun scan(rowsPage:List<PhotoDeviceScanSource.ImageRow>, query:String):PageResult{
        requireWorker();requireActive();require(rowsPage.size<=64)
        require(query.isNotBlank() && query.length<=512)
        check(boundQuery==null || boundQuery==query){"Start a new review for a different search"}
        boundQuery=query
        var scanned=0;var skipped=0
        for(row in rowsPage){
            requireActive();source.coverage()
            if(rows.containsKey(row.item))continue
            if(!source.isCurrent(row)){skipped++;continue}
            val pixels=try{source.pixels(row)}catch(e:IOException){
                requireActive();source.coverage();skipped++;continue
            }catch(e:IllegalArgumentException){
                requireActive();source.coverage();skipped++;continue
            }
            pixels.use{
                requireActive()
                val scores=inference.evaluate(PhotoReviewPolicy.Source.DEVICE,it.semantic,it.sensitive,query)
                requireActive()
                if(!source.isCurrent(row)){skipped++;return@use}
                if(!review.record(row.item,scores.sensitiveScore(),scores.semanticScore()))
                    return PageResult(scanned,skipped,false,true)
                rows[row.item]=row;scanned++
            }
        }
        requireActive()
        return PageResult(scanned,skipped,rowsPage.size<64,false)
    }
    @Synchronized fun results():List<PhotoReviewPolicy.Match>{requireActive();return review.results()}
    @Synchronized fun select(item:PhotoReviewPolicy.Item,value:Boolean){requireActive();check(activeStage==null){"Photo review already staged"};review.select(item,value)}
    @Synchronized fun selectedCount():Int{requireActive();return review.selectedCount()}
    @Synchronized fun stage(destination:PhotoReviewPolicy.Destination):StagedDeviceTransfer {
        requireWorker();requireActive()
        check(activeStage==null){"Photo review already staged"}
        val plan=review.consume(destination)
        val chosen=plan.items().map { item ->
            val row=rows[item]?:error("Photo selection unavailable")
            check(source.isCurrent(row)){"Photo changed; rescan required"}
            row
        }
        requireActive()
        return StagedDeviceTransfer(destination,chosen).also { activeStage=it;dispatched.clear() }
    }
    /** Existing transfer path must call this immediately before a copy, then
     * independently revalidate before MediaStore's explicit deletion request. */
    @Synchronized fun verifiedTransferUri(staged:StagedDeviceTransfer,row:PhotoDeviceScanSource.ImageRow):Uri{
        requireWorker();requireActive()
        if(staged.destination==PhotoReviewPolicy.Destination.PRIMARY)check(primaryCurrent())
        check(staged === activeStage && row in staged.items && rows[row.item]==row && row.item !in dispatched)
        val uri=source.transferUri(row)
        dispatched.add(row.item)
        return uri
    }
    @Synchronized fun protectedPreview(item:PhotoReviewPolicy.Item):Bitmap{
        requireWorker();requireActive()
        val row=rows[item]?:error("Photo selection unavailable")
        return source.decodePreview(row)
    }
    /** Repeat exact staged URI and revision checks at copy/publish/delete admission. */
    @Synchronized fun transferCurrent(staged:StagedDeviceTransfer,row:PhotoDeviceScanSource.ImageRow,uri:Uri):Boolean{
        requireWorker();requireActive()
        if(staged.destination==PhotoReviewPolicy.Destination.PRIMARY&&!primaryCurrent())return false
        return staged===activeStage && row in staged.items && rows[row.item]==row &&
            row.item in dispatched && source.transferUri(row)==uri
    }
    @Synchronized override fun close(){
        if(closed)return
        closed=true;rows.clear();boundQuery=null;activeStage=null;dispatched.clear();review.close();inference.close()
    }
    companion object {
        fun open(context:Context,hiddenCurrent:()->Boolean,primaryCurrent:()->Boolean,consent:()->Boolean):PhotoDeviceReviewSession{
            check(Looper.myLooper()!=Looper.getMainLooper()){"Offline model loading must run off UI thread"}
            check(hiddenCurrent()&&consent()){"Photo scan authorization required"}
            val source=PhotoDeviceScanSource(context,hiddenCurrent,consent)
            source.coverage()
            val engine=AndroidPhotoOnnxEngine.open(context.assets)
            try {
                check(hiddenCurrent()&&consent()){"Photo scan authorization ended"}
                source.coverage()
                val inference=PhotoInferenceSession({hiddenCurrent()&&consent()},primaryCurrent,engine)
                return PhotoDeviceReviewSession(hiddenCurrent,primaryCurrent,consent,source,inference)
            }catch(t:Throwable){engine.close();throw t}
        }
    }
}
