package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import java.io.IOException

/** Read-only vault intelligence worker foundation. The future Hidden UI must
 * own foreground scope, clear the session on lock/navigation/panic, and
 * present partial/unsupported counts. No transfer or selection API here. */
internal class PhotoVaultReviewSession private constructor(
    private val hiddenCurrent:()->Boolean,
    private val primaryCurrent:()->Boolean,
    private val consent:()->Boolean,
    inference:PhotoInferenceSession,
    query:String,
):AutoCloseable {
    enum class ScanResult { RECORDED,SKIPPED,FULL }
    private val scanLifetime=PhotoScanLifetime(inference,query)
    private var closed=false
    private var primarySeen=false
    private val review=PhotoReviewPolicy({active()},{primaryCurrent()})
    private fun active()=!closed&&hiddenCurrent()&&consent()&&(!primarySeen||primaryCurrent())
    private fun requireActive(){
        check(Looper.myLooper()!=Looper.getMainLooper()){"Vault scan must run off UI"}
        if(!active()){close();error("Vault review authority ended")}
    }
    @Synchronized fun scan(source:PhotoVaultScanSource,row:PhotoVaultScanSource.Row):ScanResult{
        requireActive();scanLifetime.requireScanning()
        check(source.isAuthorized()&&row.item.source()==source.kind)
        val pixels=try{source.pixels(row)}
        catch(_:IOException){requireActive();check(source.isAuthorized());return ScanResult.SKIPPED}
        catch(_:IllegalArgumentException){requireActive();check(source.isAuthorized());return ScanResult.SKIPPED}
        pixels.use{
            requireActive()
            val result=scanLifetime.evaluate(source.kind,it.semantic,it.sensitive)
            requireActive()
            if(!source.isCurrent(row))return ScanResult.SKIPPED
            if(!review.record(row.item,result.sensitiveScore(),result.semanticScore()))return ScanResult.FULL
            if(source.kind==PhotoReviewPolicy.Source.PRIMARY){primarySeen=true;requireActive()}
        }
        return ScanResult.RECORDED
    }
    @Synchronized fun finishScan(){requireActive();scanLifetime.finish();requireActive()}
    @Synchronized fun results():List<PhotoReviewPolicy.Match>{requireActive();return review.results()}
    @Synchronized fun protectedPreview(source:PhotoVaultScanSource,row:PhotoVaultScanSource.Row):Bitmap{
        requireActive();scanLifetime.requireReview()
        check(review.results().any{it.item()==row.item})
        val bitmap=source.protectedPreview(row)
        try{requireActive();check(source.isAuthorized());return bitmap}
        catch(failure:Throwable){if(bitmap.isMutable)bitmap.eraseColor(android.graphics.Color.BLACK);bitmap.recycle();throw failure}
    }
    @Synchronized override fun close(){
        if(closed)return
        closed=true;review.close();scanLifetime.close()
    }
    companion object {
        fun open(context:Context,hiddenCurrent:()->Boolean,primaryCurrent:()->Boolean,
                 consent:()->Boolean,query:String):PhotoVaultReviewSession{
            check(Looper.myLooper()!=Looper.getMainLooper()){"Vault model must open off UI"}
            require(hiddenCurrent()&&consent()&&query.isNotBlank()&&query.length<=512)
            val engine=AndroidPhotoOnnxEngine.open(context.assets)
            try{
                check(hiddenCurrent()&&consent())
                return PhotoVaultReviewSession(hiddenCurrent,primaryCurrent,consent,
                    PhotoInferenceSession({hiddenCurrent()&&consent()},primaryCurrent,engine),query)
            }catch(failure:Throwable){engine.close();throw failure}
        }
    }
}
