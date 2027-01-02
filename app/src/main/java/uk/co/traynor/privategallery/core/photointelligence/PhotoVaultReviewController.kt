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
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess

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
    private val indexMode:PhotoIndexMode=PhotoIndexMode.SESSION_ONLY,
    private val indexAccess:(()->EvidenceAccess?)?=null,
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
    @Volatile private var enrollment:PhotoIndexEnrollment?=null
    @Volatile private var reviewSource:PhotoVaultScanSource=source
    private val foreground={hiddenCurrent()&&source.isAuthorized()&&consent()}
    private val gate=PhotoReviewLifecyclePolicy {foreground()&&enrollment?.current()!=false}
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
            if(indexMode!=PhotoIndexMode.SESSION_ONLY){
                enrollment=PhotoIndexEnrollment.open(PhotoIndexEnrollment.scopedFactory(source.kind,checkNotNull(indexAccess)),indexMode,foreground)
                reviewSource=checkNotNull(enrollment).index.source
                check(reviewSource.kind==source.kind){"Index owner mismatch"}
                requireActive()
            }
            val owned=PhotoVaultReviewSession.open(context.applicationContext,{gate.active()},primaryCurrent,consent,checkNotNull(activeQuery))
            session=owned;activeQuery=null
            // Scope the raw candidate snapshot to scan work, not the idle review.
            // Only successfully scored rows may survive the terminal handoff.
            suspend fun scanToReview() {
                val scanSource=reviewSource
                val index=enrollment?.index
                val snapshot=scanSource.snapshot()
                val reviewedRows=LinkedHashMap<PhotoReviewPolicy.Item,PhotoVaultScanSource.Row>()
                // Reconstruct progress from authenticated persisted records
                // on each explicit enrollment, including after process death.
                // Keep it separate from scanned/reviewed counts.
                var checkpoint=index?.checkpoint(snapshot.rows)
                var checkpointAtEnd=false
                var scanned=0;var skipped=snapshot.unsupported;var stopped=false;var paused=false
                var stopReason=PhotoScanLimits.Stop.NONE
                fun publish(ended:Boolean){
                    requireActive()
                    val result=PhotoIntelligenceReviewState(owned.results(),emptySet(),scanned,skipped,ended,
                        ended&&!stopped&&!snapshot.truncated,true,stopped,paused,stopReason,
                        indexProgress=if(index!=null)owned.indexProgress() else null,
                        indexCheckpoint=checkpoint?.let{
                            PhotoIndexCheckpointPresentation(it.matchingRows,it.eligibleRows,it.storedRows,
                                snapshot.truncated,checkpointAtEnd)
                        })
                    if(!gate.publish{mutableState.value=State.Review(result)})error("Vault photo review ended")
                }
                publish(false)
                for(row in snapshot.rows){
                    currentCoroutineContext().ensureActive();requireActive()
                    stopReason=boundary.await{value->paused=value;publish(false)}
                    paused=false
                    if(stopReason!=PhotoScanLimits.Stop.NONE){stopped=true;break}
                    if(!boundary.beginAttempt()){stopped=true;stopReason=PhotoScanLimits.Stop.ATTEMPT_LIMIT;break}
                    val outcome=if(index==null)owned.scan(scanSource,row) else owned.scanIndexed(index,row)
                    when(outcome){
                        PhotoVaultReviewSession.ScanResult.RECORDED->{scanned++;reviewedRows[row.item]=row}
                        PhotoVaultReviewSession.ScanResult.SKIPPED->skipped++
                        PhotoVaultReviewSession.ScanResult.FULL->{stopped=true;break}
                    }
                    if((scanned+skipped)%8==0)publish(false)
                }
                // No further checkpoint pass on unsafe thermal conditions.
                // Per-row commits survive even if the review is cancelled
                // before this optional final authenticated observation.
                if(index!=null&&boundary.safeThermal()&&stopReason==PhotoScanLimits.Stop.NONE&&!gate.stopRequested()){
                    requireActive()
                    checkpoint=index.checkpoint(snapshot.rows)
                    checkpointAtEnd=true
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
        }catch(failure:Exception){
            val message=if(failure is PhotoModelUnavailable)checkNotNull(failure.message)
                else if(indexMode==PhotoIndexMode.SESSION_ONLY)"Vault photo review unavailable. Originals unchanged."
                else "Encrypted index unavailable. Originals unchanged. Close and choose session-only review or the correct index operation."
            if(!gate.publish{mutableState.value=State.Failed(message)})
                gate.close{mutableState.value=State.Closed}
        }finally{
            val owned=session;session=null;runCatching{owned?.close()};rows=emptyMap();activeQuery=null
            // Close the publication gate before dropping the enrolled scope;
            // removing it must never make a revoked controller live again.
            val enrolled=enrollment
            if(enrolled!=null){
                val failed=mutableState.value is State.Failed
                gate.close{if(!failed)mutableState.value=State.Closed}
                runCatching{enrolled.close()};enrollment=null;reviewSource=source
            }else if(!gate.active())gate.close{mutableState.value=State.Closed}
        }
    }
    fun authorityCurrent()=gate.active()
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
                result.set(checkNotNull(session).protectedPreview(reviewSource,row))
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
            check(reviewSource.isCurrent(checkNotNull(rows[item])))
        }
        requireActive();check(primaryCurrent())
        ordered
    }
    override fun close(){
        activeQuery=null
        if(gate.close{mutableState.value=State.Closed})worker.cancel()
    }
}

