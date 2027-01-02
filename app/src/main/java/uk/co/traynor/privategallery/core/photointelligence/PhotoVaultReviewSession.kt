package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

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
    /** Counts for this authorized review only, not a claim of library coverage. */
    data class IndexProgress(val reused:Int,val saved:Int,val sessionOnly:Int)
    private var reused=0
    private var saved=0
    private var sessionOnly=0
    @Synchronized fun indexProgress():IndexProgress {
        requireActive()
        return IndexProgress(reused,saved,sessionOnly)
    }
    private val scanLifetime=PhotoScanLifetime(inference,query)
    private var closed=false
    private var primarySeen=false
    private val indexedScopes=mutableSetOf<PhotoProtectedIndex>()
    private val indexedRegistrations=mutableMapOf<PhotoProtectedIndex,AutoCloseable>()
    private val indexedOrigins=mutableMapOf<PhotoReviewPolicy.Item,PhotoVaultScanSource>()
    private val indexedRetired=AtomicBoolean()
    private val review=PhotoReviewPolicy({active()},{primaryCurrent()})
    private fun active()=!closed&&!indexedRetired.get()&&hiddenCurrent()&&consent()&&
        (!primarySeen||primaryCurrent())&&indexedScopes.all{runCatching{it.source.isAuthorized()}.getOrDefault(false)}&&
        !indexedRetired.get()
    private fun registerIndex(index:PhotoProtectedIndex){
        if(indexedScopes.add(index)){
            indexedRegistrations[index]=index.onRetire{
                // Consent/access callbacks can run under a short authority gate.
                // Deny immediately; retire native resources on a separate worker.
                if(indexedRetired.compareAndSet(false,true))retirement.execute{close()}
            }
        }
        requireActive()
    }
    private fun requireActive(){
        check(Looper.myLooper()!=Looper.getMainLooper()){"Vault scan must run off UI"}
        if(!active()){close();error("Vault review authority ended")}
    }
    @Synchronized fun scan(source:PhotoVaultScanSource,row:PhotoVaultScanSource.Row):ScanResult{
        requireActive();scanLifetime.requireScanning()
        check(source.isAuthorized()&&row.item.source()==source.kind)
        indexedOrigins[row.item]?.let{check(it===source){"Indexed source authority changed"}}
        val pixels=try{source.pixels(row)}
        catch(_:IOException){requireActive();check(source.isAuthorized());return ScanResult.SKIPPED}
        catch(_:IllegalArgumentException){requireActive();check(source.isAuthorized());return ScanResult.SKIPPED}
        pixels.use{
            requireActive()
            val result=scanLifetime.evaluate(source.kind,it.semantic,it.sensitive)
            requireActive()
            if(!source.isCurrent(row))return ScanResult.SKIPPED
            if(!review.record(row.item,result.sensitiveScore(),result.semanticScore()))return ScanResult.FULL
            if(source.kind==PhotoReviewPolicy.Source.PRIMARY)primarySeen=true
            requireActive()
        }
        return ScanResult.RECORDED
    }
    /** Actual indexed-review candidate path. A caller must supply a fresh
     * explicitly opted-in exact owner scope with a qualified independent
     * keyring. No production callsite is admitted by this method itself.
     * Authentication/consent failures are not silently converted to misses. */
    @Synchronized fun scanIndexed(index:PhotoProtectedIndex,row:PhotoVaultScanSource.Row):ScanResult {
        requireActive();scanLifetime.requireScanning()
        val source=index.source
        check(source.isAuthorized()&&row.item.source()==source.kind)
        registerIndex(index)
        indexedOrigins[row.item]?.let{check(it===source){"Indexed source authority changed"}}
        if(!source.isCurrent(row))return ScanResult.SKIPPED
        val binding=index.binding(row)
        val cached=index.lookup(binding)
        if(cached!=null){
            cached.use{
                try{source.verifyOriginal(row)}
                catch(_:IOException){requireActive();check(source.isAuthorized());return ScanResult.SKIPPED}
                requireActive()
                return acceptIndexed(source,row,scanLifetime.evaluateCached(source.kind,it)).also { outcome ->
                    if(outcome==ScanResult.RECORDED)reused++
                }
            }
        }
        val pixels=try{source.pixels(row)}
        catch(_:IOException){requireActive();check(source.isAuthorized());return ScanResult.SKIPPED}
        catch(_:IllegalArgumentException){requireActive();check(source.isAuthorized());return ScanResult.SKIPPED}
        pixels.use{
            requireActive()
            var persisted=false
            val result=scanLifetime.evaluateAndCapture(source.kind,it.semantic,it.sensitive){image,sensitive->
                requireActive();check(source.isAuthorized())
                persisted=index.tryPut(binding,image,sensitive)
                requireActive()
            }
            return acceptIndexed(source,row,result).also { outcome ->
                if(outcome==ScanResult.RECORDED){
                    if(persisted)saved++ else sessionOnly++
                }
            }
        }
    }
    private fun acceptIndexed(source:PhotoVaultScanSource,row:PhotoVaultScanSource.Row,result:PhotoInferenceSession.Scores):ScanResult {
        requireActive();check(source.isAuthorized())
        if(!source.isCurrent(row))return ScanResult.SKIPPED
        if(!review.record(row.item,result.sensitiveScore(),result.semanticScore()))return ScanResult.FULL
        indexedOrigins[row.item]=source
        if(source.kind==PhotoReviewPolicy.Source.PRIMARY)primarySeen=true
        requireActive()
        return ScanResult.RECORDED
    }
    @Synchronized fun finishScan(){requireActive();scanLifetime.finish();requireActive()}
    @Synchronized fun results():List<PhotoReviewPolicy.Match>{
        requireActive()
        val result=review.results()
        requireActive()
        return result
    }
    @Synchronized fun protectedPreview(source:PhotoVaultScanSource,row:PhotoVaultScanSource.Row):Bitmap{
        requireActive();scanLifetime.requireReview()
        check(source.isAuthorized()&&row.item.source()==source.kind)
        indexedOrigins[row.item]?.let{check(it===source){"Indexed source authority changed"}}
        check(review.results().any{it.item()==row.item})
        requireActive()
        val bitmap=source.protectedPreview(row)
        try{requireActive();check(source.isAuthorized());return bitmap}
        catch(failure:Throwable){if(bitmap.isMutable)bitmap.eraseColor(android.graphics.Color.BLACK);bitmap.recycle();throw failure}
    }
    @Synchronized override fun close(){
        if(closed)return
        closed=true
        try{review.close();scanLifetime.close()}finally{
            indexedRegistrations.values.forEach{runCatching{it.close()}};indexedRegistrations.clear()
            indexedScopes.forEach{runCatching{it.close()}};indexedScopes.clear()
            indexedOrigins.clear()
        }
    }
    companion object {
        private val retirement=Executors.newSingleThreadExecutor{r->Thread(r,"photo-index-review-retirement").apply{isDaemon=true}}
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
