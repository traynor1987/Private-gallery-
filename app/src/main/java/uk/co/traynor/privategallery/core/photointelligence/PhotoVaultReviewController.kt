package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Foreground session; stages only exact Primary review rows. Worker clears on revocation
 * and retains exact authenticated source rows only until closure. */
internal class PhotoVaultReviewController(
    context:Context,
    parentScope:CoroutineScope,
    private val source:PhotoVaultScanSource,
    private val hiddenCurrent:()->Boolean,
    private val primaryCurrent:()->Boolean,
    private val consent:()->Boolean,
    query:String,
):AutoCloseable {
    sealed interface State {
        data object Opening:State
        data object Closed:State
        data class Failed(val message:String):State
        data class Review(val presentation:PhotoIntelligenceReviewState):State
    }
    @Volatile private var activeQuery:String?=query
    @Volatile private var session:PhotoVaultReviewSession?=null
    @Volatile private var rows:Map<PhotoReviewPolicy.Item,PhotoVaultScanSource.Row> = emptyMap()
    private val gate=PhotoReviewLifecyclePolicy {hiddenCurrent()&&source.isAuthorized()&&consent()}
    private val boundary=PhotoScanBoundary(context,gate)
    private val mutableState=MutableStateFlow<State>(State.Opening)
    val state=mutableState.asStateFlow()
    private fun requireActive(){check(gate.active()){"Vault photo review ended"}}
    private val worker:Job=parentScope.launch(Dispatchers.IO){
        try{
            requireActive()
            if(!boundary.safeThermal()){
                gate.publish{mutableState.value=State.Failed("Photo review paused: device thermal status is too high or unavailable. Try again later.")}
                return@launch
            }
            val owned=PhotoVaultReviewSession.open(context.applicationContext,{gate.active()},primaryCurrent,consent,checkNotNull(activeQuery))
            session=owned;activeQuery=null
            // Scope the raw candidate snapshot to scan work, not the idle review.
            // Only successfully scored rows may survive the terminal handoff.
            suspend fun scanToReview() {
                val snapshot=source.snapshot()
                val reviewedRows=LinkedHashMap<PhotoReviewPolicy.Item,PhotoVaultScanSource.Row>()
                var scanned=0;var skipped=snapshot.unsupported;var stopped=false;var paused=false
                var stopReason=PhotoScanLimits.Stop.NONE
                fun publish(ended:Boolean){
                    requireActive()
                    val result=PhotoIntelligenceReviewState(owned.results(),emptySet(),scanned,skipped,ended,
                        ended&&!stopped&&!snapshot.truncated,true,stopped,paused,stopReason)
                    if(!gate.publish{mutableState.value=State.Review(result)})error("Vault photo review ended")
                }
                publish(false)
                for(row in snapshot.rows){
                    currentCoroutineContext().ensureActive();requireActive()
                    stopReason=boundary.await{value->paused=value;publish(false)}
                    paused=false
                    if(stopReason!=PhotoScanLimits.Stop.NONE){stopped=true;break}
                    if(!boundary.beginAttempt()){stopped=true;stopReason=PhotoScanLimits.Stop.ATTEMPT_LIMIT;break}
                    when(owned.scan(source,row)){
                        PhotoVaultReviewSession.ScanResult.RECORDED->{scanned++;reviewedRows[row.item]=row}
                        PhotoVaultReviewSession.ScanResult.SKIPPED->skipped++
                        PhotoVaultReviewSession.ScanResult.FULL->{stopped=true;break}
                    }
                    if((scanned+skipped)%8==0)publish(false)
                }
                owned.finishScan()
                rows=reviewedRows.toMap()
                gate.scanEnded();publish(true)
            }
            scanToReview()
            // Keep retired review state from surviving an authority change that
            // arrives without a Compose/lifecycle callback. No repository/model
            // calls here: only check the already bound live authority.
            while(!gate.retireIfRevoked { mutableState.value=State.Closed })delay(100L)
        }catch(cancelled:CancellationException){
            gate.close{mutableState.value=State.Closed};throw cancelled
        }catch(_:Exception){
            if(!gate.publish{mutableState.value=State.Failed("Vault photo review unavailable. Originals unchanged.")})
                gate.close{mutableState.value=State.Closed}
        }finally{
            val owned=session;session=null;runCatching{owned?.close()};rows=emptyMap();activeQuery=null
            if(!gate.active())gate.close{mutableState.value=State.Closed}
        }
    }
    fun stopScan(){gate.stopScan()}
    fun pauseScan(){gate.pauseScan()}
    fun resumeScan(){gate.resumeScan()}
    suspend fun protectedPreview(item:PhotoReviewPolicy.Item):Bitmap{
        val result=AtomicReference<Bitmap?>()
        try{
            withContext(Dispatchers.IO){
                requireActive()
                check((state.value as? State.Review)?.presentation?.scanEnded==true)
                val row=checkNotNull(rows[item])
                result.set(checkNotNull(session).protectedPreview(source,row))
                requireActive()
            }
            requireActive()
            return checkNotNull(result.getAndSet(null))
        }finally{result.getAndSet(null)?.let{if(it.isMutable)it.eraseColor(Color.BLACK);it.recycle()}}
    }
    /** Revalidate the complete selected set before dispatch. The transfer backend
     * independently checks the same content identity under its authenticated source lease. */
    suspend fun stagePrimaryMove(expected:Set<PhotoReviewPolicy.Item>):List<PhotoReviewPolicy.Item> = withContext(Dispatchers.IO){
        requireActive()
        check(source.kind==PhotoReviewPolicy.Source.PRIMARY&&primaryCurrent()&&consent())
        val presentation=checkNotNull((state.value as? State.Review)?.presentation)
        check(presentation.scanEnded&&gate.canSelect())
        check(expected.isNotEmpty()&&expected.size<=10_000)
        val reviewed=presentation.matches.mapTo(HashSet()){it.item()}
        check(expected.all{it in reviewed&&it.source()==PhotoReviewPolicy.Source.PRIMARY})
        val ordered=presentation.matches.map{it.item()}.filter{it in expected}
        check(ordered.size==expected.size)
        PhotoVaultRevision.primaryMove(ordered)
        for(item in ordered){
            requireActive()
            check(source.isCurrent(checkNotNull(rows[item])))
        }
        requireActive();check(primaryCurrent())
        ordered
    }
    override fun close(){
        activeQuery=null
        if(gate.close{mutableState.value=State.Closed})worker.cancel()
    }
}
