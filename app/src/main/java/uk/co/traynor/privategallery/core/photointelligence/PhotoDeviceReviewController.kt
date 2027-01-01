package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One authenticated Device Gallery scan/review worker owned by the foreground
 * Hidden route. No background service or retained ViewModel. Host must supply
 * thread-safe live generation checks and call close on navigation/lock.
 * The controller exposes no direct copy/delete operation.
 */
internal class PhotoDeviceReviewController(
    context:Context,
    parentScope:CoroutineScope,
    private val hiddenCurrent:()->Boolean,
    private val primaryCurrent:()->Boolean,
    private val scanConsented:()->Boolean,
    query:String,
) : AutoCloseable {
    sealed interface State {
        data object Opening:State
        data class Review(val presentation:PhotoIntelligenceReviewState):State
        data class Failed(val message:String):State
        data object Closed:State
    }
    private sealed interface Command {
        data class Selection(val items:List<PhotoReviewPolicy.Item>,val value:Boolean):Command
        data class Stage(val destination:PhotoReviewPolicy.Destination,
                         val expected:Set<PhotoReviewPolicy.Item>,
                         val result:CompletableDeferred<PhotoDeviceReviewSession.StagedDeviceTransfer>):Command
    }
    @Volatile private var activeQuery:String?=query
    private val app=context.applicationContext
    private val permissionScope=PhotoReviewPermissionScope<PhotoDeviceScanSource.Coverage?> { PhotoDeviceScanSource.currentCoverage(app) }
    private val lifecycle=PhotoReviewLifecyclePolicy { hiddenCurrent()&&scanConsented()&&permissionScope.active() }
    private val boundary=PhotoScanBoundary(app,lifecycle)
    private val commands=Channel<Command>(16)
    private val mutableState=MutableStateFlow<State>(State.Opening)
    val state:StateFlow<State> = mutableState.asStateFlow()
    @Volatile private var session:PhotoDeviceReviewSession?=null
    private val worker:Job=parentScope.launch(Dispatchers.IO){
        val selected=LinkedHashSet<PhotoReviewPolicy.Item>()
        var scanned=0;var skipped=0
        var exhausted=false;var stopped=false;var paused=false
        var stopReason=PhotoScanLimits.Stop.NONE
        try{
            requireActive()
            if(!boundary.safeThermal()){
                lifecycle.publish{mutableState.value=State.Failed("Photo review paused: device thermal status is too high or unavailable. Try again later.")}
                return@launch
            }
            val owned=PhotoDeviceReviewSession.open(app,{active()},primaryCurrent,scanConsented)
            session=owned
            fun publish(ended:Boolean) {
                requireActive()
                val full=lifecycle.observeCoverage(owned.coverage()==PhotoDeviceScanSource.Coverage.FULL)
                val snapshot=PhotoIntelligenceReviewState(owned.results(),selected.toSet(),scanned,skipped,
                    ended,exhausted,full,stopped,paused,stopReason)
                if(!lifecycle.publish { mutableState.value=State.Review(snapshot) }){
                    lifecycle.close { mutableState.value=State.Closed }
                    error("Photo review authorization ended")
                }
            }
            suspend fun allowNext():Boolean{
                stopReason=boundary.await{value->paused=value;publish(false)}
                paused=false
                if(stopReason!=PhotoScanLimits.Stop.NONE){stopped=true;return false}
                return true
            }
            publish(false)
            scan@ for(volume in owned.volumes()){
                var last=0L
                while(true){
                    if(!allowNext())break@scan
                    currentCoroutineContext().ensureActive();requireActive()
                    val page=owned.page(volume,last)
                    if(page.isEmpty())break
                    for(row in page){
                        if(!allowNext())break@scan
                        if(!boundary.beginAttempt()){stopped=true;stopReason=PhotoScanLimits.Stop.ATTEMPT_LIMIT;break@scan}
                        currentCoroutineContext().ensureActive();requireActive()
                        val result=owned.scan(listOf(row),checkNotNull(activeQuery))
                        scanned+=result.scanned;skipped+=result.skipped
                        if(result.reviewFull){stopped=true;break@scan}
                        if((scanned+skipped)%8==0)publish(false)
                    }
                    last=page.last().id
                    publish(false)
                    if(page.size<64)break
                }
            }
            exhausted=!stopped
            activeQuery=null
            owned.finishScan()
            lifecycle.scanEnded()
            publish(true)
            // Match Vault idle retirement without touching the media provider.
            // Closing the command channel wakes the worker even if the host
            // receives no lifecycle/permission callback and no command arrives.
            val idleRetirement=launch {
                awaitPhotoReviewRetirement(lifecycle){mutableState.value=State.Closed}
                commands.close()
            }
            try {
                for(command in commands){
                    try {
                        currentCoroutineContext().ensureActive();requireActive()
                        when(command){
                        is Command.Selection -> {
                            if(!lifecycle.canSelect())continue
                            val available=owned.results().mapTo(HashSet()){it.item()}
                            if(!available.containsAll(command.items))continue
                            for(item in command.items){
                                owned.select(item,command.value)
                                if(command.value)selected.add(item)else selected.remove(item)
                            }
                            publish(true)
                        }
                        is Command.Stage -> {
                            if(!command.result.isActive)continue
                            if(!lifecycle.canStage(command.expected,selected,command.destination,primaryCurrent())){
                                command.result.completeExceptionally(IllegalStateException("Photo selection changed or unavailable"))
                                continue
                            }
                            try{
                                val staged=owned.stage(command.destination)
                                check(lifecycle.sealTransfer()){"Photo review authorization ended"}
                                selected.clear();publish(true)
                                command.result.complete(staged)
                            }catch(failure:Exception){
                                // Stage may consume selections before source revalidation.
                                // Clear both policy/UI selections if still authorized.
                                selected.forEach { item -> if(active())runCatching{owned.select(item,false)} }
                                selected.clear()
                                command.result.completeExceptionally(IllegalStateException("Photo selection changed or unavailable"))
                                if(active())publish(true)
                            }
                        }
                        }
                    } finally {
                        if(command is Command.Stage && !command.result.isCompleted)command.result.cancel()
                    }
                }
            }finally{idleRetirement.cancel()}
        }catch(cancelled:CancellationException){
            lifecycle.close { mutableState.value=State.Closed }
            throw cancelled
        }catch(failure:Exception){
            val message=if(failure is PhotoModelUnavailable)checkNotNull(failure.message)
                else "Offline photo review unavailable. Originals unchanged."
            if(!lifecycle.publish { mutableState.value=State.Failed(message) })
                lifecycle.close { mutableState.value=State.Closed }
        }finally{
            val owned=session;session=null;runCatching{owned?.close()}
            commands.close()
            while(true){
                val queued=commands.tryReceive().getOrNull()?:break
                if(queued is Command.Stage)queued.result.cancel()
            }
            selected.clear();activeQuery=null
            if(!active())lifecycle.close { mutableState.value=State.Closed }
        }
    }
    private fun active()=lifecycle.active()
    private fun requireActive(){check(active()){"Photo review authorization ended"}}
    fun stopScan(){lifecycle.stopScan()}
    fun pauseScan(){lifecycle.pauseScan()}
    fun resumeScan(){lifecycle.resumeScan()}
    fun select(items:List<PhotoReviewPolicy.Item>,value:Boolean):Boolean{
        if(!lifecycle.canSelect() || (state.value as? State.Review)?.presentation?.scanEnded!=true)return false
        if(items.isEmpty()||items.size>10_000)return false
        return commands.trySend(Command.Selection(items.toList(),value)).isSuccess
    }
    suspend fun stage(destination:PhotoReviewPolicy.Destination,
                      expected:Set<PhotoReviewPolicy.Item>):PhotoDeviceReviewSession.StagedDeviceTransfer{
        requireActive()
        check((state.value as? State.Review)?.presentation?.scanEnded==true)
        val result=CompletableDeferred<PhotoDeviceReviewSession.StagedDeviceTransfer>()
        check(commands.trySend(Command.Stage(destination,expected.toSet(),result)).isSuccess){"Photo worker unavailable"}
        try{return result.await()}catch(cancelled:CancellationException){result.cancel();throw cancelled}
    }
    /** One-time URI resolution immediately before the existing copy pipeline.
     * This is not an authority or deletion receipt; host must still revalidate
     * exact source revision inside its copy and Android deletion request. */
    suspend fun verifiedTransferUri(staged:PhotoDeviceReviewSession.StagedDeviceTransfer,
                                    row:PhotoDeviceScanSource.ImageRow):Uri=withContext(Dispatchers.IO){
        requireActive();checkNotNull(session).verifiedTransferUri(staged,row)
    }
    suspend fun protectedPreview(item:PhotoReviewPolicy.Item):Bitmap {
        // Do not return a bitmap through a cancellable withContext boundary:
        // cancellation after decode would drop the result without wiping pixels.
        val result=java.util.concurrent.atomic.AtomicReference<Bitmap?>()
        try {
            withContext(Dispatchers.IO){
                requireActive()
                check((state.value as? State.Review)?.presentation?.scanEnded==true)
                result.set(checkNotNull(session).protectedPreview(item))
                requireActive()
            }
            requireActive()
            return checkNotNull(result.getAndSet(null))
        } finally {
            result.getAndSet(null)?.let { if(it.isMutable)it.eraseColor(android.graphics.Color.BLACK);it.recycle() }
        }
    }
    /** Called only on IO by the encryption pipeline. Never allows an expired review. */
    fun transferCurrent(staged:PhotoDeviceReviewSession.StagedDeviceTransfer,
                        row:PhotoDeviceScanSource.ImageRow,uri:Uri):Boolean =
        PhotoTransferRevisionGate.current({active()},{session?.transferCurrent(staged,row,uri)==true})
    override fun close(){
        activeQuery=null
        if(lifecycle.close { mutableState.value=State.Closed }){
            commands.close();worker.cancel()
        }
    }
}
